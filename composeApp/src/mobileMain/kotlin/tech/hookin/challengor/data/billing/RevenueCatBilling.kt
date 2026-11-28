package tech.hookin.challengor.data.billing

import com.revenuecat.purchases.kmp.LogLevel
import com.revenuecat.purchases.kmp.Purchases
import com.revenuecat.purchases.kmp.PurchasesConfiguration
import com.revenuecat.purchases.kmp.PurchasesDelegate
import com.revenuecat.purchases.kmp.ktx.awaitCustomerInfo
import com.revenuecat.purchases.kmp.ktx.awaitGetProducts
import com.revenuecat.purchases.kmp.ktx.awaitPurchase
import com.revenuecat.purchases.kmp.ktx.awaitRestore
import com.revenuecat.purchases.kmp.models.CustomerInfo
import com.revenuecat.purchases.kmp.models.PurchasesError
import com.revenuecat.purchases.kmp.models.PurchasesErrorCode
import com.revenuecat.purchases.kmp.models.PurchasesException
import com.revenuecat.purchases.kmp.models.PurchasesTransactionException
import com.revenuecat.purchases.kmp.models.StoreProduct
import com.revenuecat.purchases.kmp.models.StoreTransaction
import kotlinx.coroutines.CancellationException

/** The RevenueCat public SDK key of this platform's app; empty when the build has none. */
internal expect val revenueCatApiKey: String

internal expect val platformStore: BillingStore

/** Configures RevenueCat once when this build has an API key; without one purchases show as "not available yet". */
actual fun provideBillingClient(): BillingClient {
    val apiKey = revenueCatApiKey.trim()
    if (apiKey.isEmpty()) return NoBilling(store = platformStore)
    return runCatching { RevenueCatBilling(apiKey, platformStore) }
        .getOrElse { NoBilling(store = platformStore) }
}

/** [BillingClient] backed by the RevenueCat SDK (Google Play Billing / StoreKit underneath). */
private class RevenueCatBilling(apiKey: String, override val store: BillingStore) : BillingClient {

    private val purchases: Purchases

    init {
        if (!Purchases.isConfigured) {
            Purchases.logLevel = LogLevel.WARN
            Purchases.configure(PurchasesConfiguration.Builder(apiKey).build())
        }
        purchases = Purchases.sharedInstance
    }

    override val isConfigured: Boolean get() = true

    override fun setCustomerListener(listener: (CustomerStatus) -> Unit) {
        purchases.delegate = object : PurchasesDelegate {
            override fun onCustomerInfoUpdated(customerInfo: CustomerInfo) = listener(customerInfo.toStatus())

            // Promoted in-app purchases from the App Store page: buy right away.
            override fun onPurchasePromoProduct(
                product: StoreProduct,
                startPurchase: (
                    onError: (error: PurchasesError, userCancelled: Boolean) -> Unit,
                    onSuccess: (storeTransaction: StoreTransaction, customerInfo: CustomerInfo) -> Unit,
                ) -> Unit,
            ) = startPurchase({ _, _ -> }, { _, info -> listener(info.toStatus()) })
        }
    }

    override suspend fun customerStatus(): CustomerStatus = storeCall { purchases.awaitCustomerInfo().toStatus() }

    override suspend fun prices(): List<ProductPrice> = storeCall {
        purchases.awaitGetProducts(SupportProduct.entries.map { it.id }).mapNotNull { product ->
            SupportProduct.forStoreId(product.id)?.let { ProductPrice(it, product.price.formatted) }
        }.distinctBy { it.product }
    }

    override suspend fun purchase(product: SupportProduct): PurchaseResult {
        val storeProduct = try {
            purchases.awaitGetProducts(listOf(product.id)).firstOrNull { SupportProduct.forStoreId(it.id) == product }
        } catch (e: PurchasesException) {
            return PurchaseResult.Failed(e.error.readable())
        } ?: return PurchaseResult.Failed("This item isn't available in the store yet.")

        return try {
            PurchaseResult.Purchased(purchases.awaitPurchase(storeProduct).customerInfo.toStatus())
        } catch (e: CancellationException) {
            throw e
        } catch (e: PurchasesTransactionException) {
            when {
                e.userCancelled || e.code == PurchasesErrorCode.PurchaseCancelledError -> PurchaseResult.Cancelled
                e.code == PurchasesErrorCode.PaymentPendingError -> PurchaseResult.Pending
                else -> PurchaseResult.Failed(e.error.readable())
            }
        }
    }

    override suspend fun restore(): CustomerStatus = storeCall { purchases.awaitRestore().toStatus() }

    private inline fun <T> storeCall(block: () -> T): T =
        try {
            block()
        } catch (e: PurchasesException) {
            throw BillingException(e.error.readable())
        }
}

private fun CustomerInfo.toStatus() = CustomerStatus(
    activeEntitlements = entitlements.active.keys,
    purchasedProductIds = allPurchasedProductIdentifiers + nonSubscriptionTransactions.map { it.productIdentifier },
    adFreeExpiresAtMillis = entitlements.active[AD_FREE_ENTITLEMENT]?.expirationDateMillis,
    managementUrl = managementUrlString,
)

private fun PurchasesError.readable(): String = when (code) {
    PurchasesErrorCode.NetworkError -> "No connection to the store. Please try again when you're online."
    PurchasesErrorCode.PurchaseNotAllowedError -> "Purchases aren't allowed on this device."
    PurchasesErrorCode.ProductNotAvailableForPurchaseError -> "This item isn't available in the store yet."
    PurchasesErrorCode.ProductAlreadyPurchasedError -> "You already have this. Try \"Restore purchases\"."
    PurchasesErrorCode.StoreProblemError -> "The store had a problem. Please try again later."
    else -> message
}
