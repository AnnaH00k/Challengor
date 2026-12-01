package tech.hookin.challengor.data.billing

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A product as the App Store sells it to this user. [displayPrice] is formatted in their currency. */
class StoreKitProduct(val productId: String, val displayPrice: String)

/**
 * What StoreKit knows about this Apple ID's purchases.
 * [activeProductIds]: what the user has right now (the running subscription).
 * [purchasedProductIds]: everything ever bought and not refunded, tips included.
 * [adFreeExpiresAtMillis]: end of the current subscription period, `-1` when none is active.
 */
class StoreKitStatus(
    val activeProductIds: List<String>,
    val purchasedProductIds: List<String>,
    val adFreeExpiresAtMillis: Long,
)

/**
 * Implemented in Swift (`iosApp/iosApp/Store.swift`) with StoreKit 2, whose async API Kotlin can't call.
 * Registered with [setUpStore] at app start. Calls come from the main thread; each call answers exactly
 * once, on the main thread, through `onResult` or `onError` (a message for the user).
 */
interface StoreKitBridge {
    fun loadProducts(ids: List<String>, onResult: (List<StoreKitProduct>) -> Unit, onError: (String) -> Unit)

    fun currentStatus(onResult: (StoreKitStatus) -> Unit, onError: (String) -> Unit)

    /** Shows Apple's payment sheet. [onResult] gets [PURCHASED], [PENDING] or [CANCELLED]. */
    fun purchase(productId: String, onResult: (String) -> Unit, onError: (String) -> Unit)

    /** Syncs with the App Store (may ask the user to sign in), then reports the status. */
    fun restore(onResult: (StoreKitStatus) -> Unit, onError: (String) -> Unit)

    /** Called on every transaction outside [purchase]: renewals, Ask to Buy approvals, refunds, other devices. */
    fun setUpdateListener(onUpdate: (StoreKitStatus) -> Unit)

    companion object {
        const val PURCHASED = "purchased"
        const val PENDING = "pending"
        const val CANCELLED = "cancelled"
    }
}

private var iosStoreBridge: StoreKitBridge? = null

/** Called from `iOSApp.init`, before `setUpIosApp`, which builds the app container and with it the billing. */
fun setUpStore(storeBridge: StoreKitBridge) {
    iosStoreBridge = storeBridge
}

actual fun provideBillingClient(): BillingClient =
    iosStoreBridge?.let(::StoreKitBilling) ?: NoBilling(store = BillingStore.APP_STORE)

/** [BillingClient] on Apple's StoreKit 2, through the Swift [StoreKitBridge]. No third-party service involved. */
private class StoreKitBilling(private val bridge: StoreKitBridge) : BillingClient {
    override val store: BillingStore get() = BillingStore.APP_STORE
    override val isConfigured: Boolean get() = true

    override fun setCustomerListener(listener: (CustomerStatus) -> Unit) {
        bridge.setUpdateListener { listener(it.toCustomer()) }
    }

    override suspend fun customerStatus(): CustomerStatus =
        call<StoreKitStatus> { ok, error -> bridge.currentStatus(ok, error) }.toCustomer()

    override suspend fun prices(): List<ProductPrice> =
        call<List<StoreKitProduct>> { ok, error -> bridge.loadProducts(SupportProduct.entries.map { it.id }, ok, error) }
            .mapNotNull { product -> SupportProduct.forStoreId(product.productId)?.let { ProductPrice(it, product.displayPrice) } }
            .distinctBy { it.product }

    override suspend fun purchase(product: SupportProduct): PurchaseResult {
        val outcome = try {
            call<String> { ok, error -> bridge.purchase(product.id, ok, error) }
        } catch (e: BillingException) {
            return PurchaseResult.Failed(e.message ?: "The purchase didn't go through.")
        }
        return when (outcome) {
            StoreKitBridge.PURCHASED -> {
                // The purchase went through even if reading the status fails now; the listener catches up.
                val customer = runCatching { customerStatus() }.getOrNull() ?: CustomerStatus()
                PurchaseResult.Purchased(customer.copy(purchasedProductIds = customer.purchasedProductIds + product.id))
            }
            StoreKitBridge.PENDING -> PurchaseResult.Pending
            else -> PurchaseResult.Cancelled
        }
    }

    override suspend fun restore(): CustomerStatus =
        call<StoreKitStatus> { ok, error -> bridge.restore(ok, error) }.toCustomer()
}

/** Calls the Swift bridge on the main thread and waits for its one answer; errors become [BillingException]. */
private suspend fun <T> call(block: (onResult: (T) -> Unit, onError: (String) -> Unit) -> Unit): T =
    withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            block(
                { if (continuation.isActive) continuation.resume(it) },
                { if (continuation.isActive) continuation.resumeWithException(BillingException(it)) },
            )
        }
    }

private fun StoreKitStatus.toCustomer(): CustomerStatus {
    val adFree = activeProductIds.any { SupportProduct.forStoreId(it) == SupportProduct.AD_FREE_MONTHLY }
    return CustomerStatus(
        activeEntitlements = if (adFree) setOf(AD_FREE_ENTITLEMENT) else emptySet(),
        purchasedProductIds = purchasedProductIds.toSet() + activeProductIds,
        adFreeExpiresAtMillis = adFreeExpiresAtMillis.takeIf { adFree && it >= 0 },
    )
}
