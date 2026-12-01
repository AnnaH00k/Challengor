package tech.hookin.challengor.data.billing

import android.app.Activity
import com.android.billingclient.api.AcknowledgePurchaseParams
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ConsumeParams
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import tech.hookin.challengor.data.appContext
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import com.android.billingclient.api.BillingClient as PlayBillingClient

/** The activity Google Play's purchase sheet opens over; [tech.hookin.challengor.MainActivity] sets it when it comes to the front. */
object BillingActivity {
    @Volatile
    var current: WeakReference<Activity>? = null
}

actual fun provideBillingClient(): BillingClient = GooglePlayBilling()

/**
 * [BillingClient] on the Google Play Billing Library, with no third-party service in between.
 * Subscriptions are acknowledged and tips consumed right after the purchase (and again on every status
 * check, for purchases that were interrupted); Play refunds anything not acknowledged within three days.
 */
private class GooglePlayBilling : BillingClient {
    override val store: BillingStore get() = BillingStore.GOOGLE_PLAY
    override val isConfigured: Boolean get() = true

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val connecting = Mutex()
    private var listener: ((CustomerStatus) -> Unit)? = null

    /** The purchase sheet that is open, waiting for [onPurchasesUpdated]. */
    @Volatile
    private var waitingPurchase: CompletableDeferred<PurchaseResult>? = null

    /** Tips bought since the app started. Play forgets consumed purchases, so the status can't list them. */
    private val boughtThisSession: MutableSet<String> = ConcurrentHashMap.newKeySet()

    private val client: PlayBillingClient = PlayBillingClient.newBuilder(appContext())
        .setListener { result, purchases -> onPurchasesUpdated(result, purchases) }
        .enablePendingPurchases(PendingPurchasesParams.newBuilder().enableOneTimeProducts().build())
        .enableAutoServiceReconnection()
        .build()

    override fun setCustomerListener(listener: (CustomerStatus) -> Unit) {
        this.listener = listener
    }

    override suspend fun customerStatus(): CustomerStatus = status()

    override suspend fun prices(): List<ProductPrice> {
        connect()
        val details = productDetails(PlayBillingClient.ProductType.SUBS, SupportProduct.entries.filter { it.isSubscription }) +
            productDetails(PlayBillingClient.ProductType.INAPP, SupportProduct.tips)
        return details.mapNotNull { detail ->
            val product = SupportProduct.forStoreId(detail.productId) ?: return@mapNotNull null
            detail.formattedPrice()?.let { ProductPrice(product, it) }
        }.distinctBy { it.product }
    }

    override suspend fun purchase(product: SupportProduct): PurchaseResult {
        val details = try {
            connect()
            productDetails(product.playType, listOf(product)).firstOrNull()
        } catch (e: BillingException) {
            return PurchaseResult.Failed(e.message ?: "The store couldn't be reached.")
        } ?: return PurchaseResult.Failed("This item isn't available in the store yet.")

        val activity = BillingActivity.current?.get()
            ?: return PurchaseResult.Failed("The store couldn't be opened. Please try again.")
        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .apply { details.basePlan()?.let { setOfferToken(it.offerToken) } }
            .build()
        val flowParams = BillingFlowParams.newBuilder().setProductDetailsParamsList(listOf(productParams)).build()

        val result = CompletableDeferred<PurchaseResult>()
        waitingPurchase = result
        val launched = withContext(Dispatchers.Main) { client.launchBillingFlow(activity, flowParams) }
        if (launched.responseCode != PlayBillingClient.BillingResponseCode.OK) {
            waitingPurchase = null
            return launched.toPurchaseResult()
        }
        return result.await()
    }

    /** Play has no separate restore: it always reports what this Google account owns. */
    override suspend fun restore(): CustomerStatus = status()

    /** Play's answer to the purchase sheet, and to purchases finishing later (pending payments). */
    private fun onPurchasesUpdated(result: BillingResult, purchases: List<Purchase>?) {
        scope.launch {
            val waiting = waitingPurchase
            waitingPurchase = null
            val bought = purchases.orEmpty()
            val outcome = if (result.responseCode == PlayBillingClient.BillingResponseCode.OK) {
                bought.forEach { settle(it) }
                when {
                    bought.any { it.purchaseState == Purchase.PurchaseState.PURCHASED } ->
                        PurchaseResult.Purchased(runCatching { status() }.getOrElse { sessionStatus() })
                    bought.any { it.purchaseState == Purchase.PurchaseState.PENDING } -> PurchaseResult.Pending
                    else -> PurchaseResult.Cancelled
                }
            } else {
                result.toPurchaseResult()
            }
            when {
                waiting != null -> waiting.complete(outcome)
                outcome is PurchaseResult.Purchased -> listener?.invoke(outcome.customer)
            }
        }
    }

    private suspend fun status(): CustomerStatus {
        connect()
        val subscriptions = purchases(PlayBillingClient.ProductType.SUBS)
        val oneTime = purchases(PlayBillingClient.ProductType.INAPP)
        (subscriptions + oneTime).forEach { settle(it) }
        val adFree = subscriptions.any { purchase ->
            purchase.purchaseState == Purchase.PurchaseState.PURCHASED &&
                purchase.products.any { SupportProduct.forStoreId(it) == SupportProduct.AD_FREE_MONTHLY }
        }
        val owned = (subscriptions + oneTime)
            .filter { it.purchaseState == Purchase.PurchaseState.PURCHASED }
            .flatMap { it.products }
        return CustomerStatus(
            activeEntitlements = if (adFree) setOf(AD_FREE_ENTITLEMENT) else emptySet(),
            purchasedProductIds = owned.toSet() + boughtThisSession,
            // Play doesn't tell the app when the period ends. Ads need a connection anyway, so the cached
            // ad-free state only has to bridge short offline stretches until the next check.
            adFreeExpiresAtMillis = if (adFree) System.currentTimeMillis() + DAY_MILLIS else null,
        )
    }

    private fun sessionStatus() = CustomerStatus(purchasedProductIds = boughtThisSession.toSet())

    /** Acknowledges a subscription, consumes a tip (so it can be bought again). */
    private suspend fun settle(purchase: Purchase) {
        if (purchase.purchaseState != Purchase.PurchaseState.PURCHASED) return
        val isTip = purchase.products.any { SupportProduct.forStoreId(it)?.kind == SupportProduct.Kind.TIP }
        if (isTip) {
            suspendCancellableCoroutine { continuation ->
                val params = ConsumeParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
                client.consumeAsync(params) { _, _ -> if (continuation.isActive) continuation.resume(Unit) }
            }
        } else if (!purchase.isAcknowledged) {
            suspendCancellableCoroutine { continuation ->
                val params = AcknowledgePurchaseParams.newBuilder().setPurchaseToken(purchase.purchaseToken).build()
                client.acknowledgePurchase(params) { if (continuation.isActive) continuation.resume(Unit) }
            }
        }
        boughtThisSession += purchase.products
    }

    /** Connects once; the client reconnects by itself after that ([PlayBillingClient.Builder.enableAutoServiceReconnection]). */
    private suspend fun connect() {
        if (client.isReady) return
        connecting.withLock {
            if (client.isReady) return
            val result = suspendCancellableCoroutine { continuation ->
                client.startConnection(object : BillingClientStateListener {
                    override fun onBillingSetupFinished(result: BillingResult) {
                        if (continuation.isActive) continuation.resume(result)
                    }

                    override fun onBillingServiceDisconnected() = Unit
                })
            }
            if (result.responseCode != PlayBillingClient.BillingResponseCode.OK) throw BillingException(result.readable())
        }
    }

    private suspend fun productDetails(type: String, products: List<SupportProduct>): List<ProductDetails> {
        if (products.isEmpty()) return emptyList()
        val params = QueryProductDetailsParams.newBuilder().setProductList(
            products.map { QueryProductDetailsParams.Product.newBuilder().setProductId(it.id).setProductType(type).build() },
        ).build()
        return suspendCancellableCoroutine { continuation ->
            client.queryProductDetailsAsync(params) { result, details ->
                if (!continuation.isActive) return@queryProductDetailsAsync
                if (result.responseCode == PlayBillingClient.BillingResponseCode.OK) {
                    continuation.resume(details.productDetailsList)
                } else {
                    continuation.resumeWithException(BillingException(result.readable()))
                }
            }
        }
    }

    private suspend fun purchases(type: String): List<Purchase> =
        suspendCancellableCoroutine { continuation ->
            client.queryPurchasesAsync(QueryPurchasesParams.newBuilder().setProductType(type).build()) { result, list ->
                if (!continuation.isActive) return@queryPurchasesAsync
                if (result.responseCode == PlayBillingClient.BillingResponseCode.OK) {
                    continuation.resume(list)
                } else {
                    continuation.resumeWithException(BillingException(result.readable()))
                }
            }
        }

    private companion object {
        const val DAY_MILLIS = 24L * 60 * 60 * 1000
    }
}

private val SupportProduct.isSubscription: Boolean get() = kind == SupportProduct.Kind.SUBSCRIPTION

private val SupportProduct.playType: String
    get() = if (isSubscription) PlayBillingClient.ProductType.SUBS else PlayBillingClient.ProductType.INAPP

/** The subscription's base plan (the offer without an offer id), not an introductory offer. */
private fun ProductDetails.basePlan(): ProductDetails.SubscriptionOfferDetails? =
    subscriptionOfferDetails?.let { offers -> offers.firstOrNull { it.offerId == null } ?: offers.firstOrNull() }

private fun ProductDetails.formattedPrice(): String? =
    oneTimePurchaseOfferDetails?.formattedPrice
        ?: basePlan()?.pricingPhases?.pricingPhaseList?.lastOrNull()?.formattedPrice

private fun BillingResult.toPurchaseResult(): PurchaseResult = when (responseCode) {
    PlayBillingClient.BillingResponseCode.USER_CANCELED -> PurchaseResult.Cancelled
    else -> PurchaseResult.Failed(readable())
}

private fun BillingResult.readable(): String = when (responseCode) {
    PlayBillingClient.BillingResponseCode.NETWORK_ERROR,
    PlayBillingClient.BillingResponseCode.SERVICE_UNAVAILABLE,
    PlayBillingClient.BillingResponseCode.SERVICE_DISCONNECTED,
    -> "No connection to the store. Please try again when you're online."
    PlayBillingClient.BillingResponseCode.BILLING_UNAVAILABLE ->
        "Purchases aren't available on this device. Is a Google account signed in to the Play Store?"
    PlayBillingClient.BillingResponseCode.ITEM_UNAVAILABLE -> "This item isn't available in the store yet."
    PlayBillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> "You already have this. Try \"Restore purchases\"."
    PlayBillingClient.BillingResponseCode.FEATURE_NOT_SUPPORTED -> "Purchases aren't allowed on this device."
    else -> "The store had a problem. Please try again later."
}
