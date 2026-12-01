package tech.hookin.challengor.data.billing

/** What an active ad-free subscription grants; the store clients report it while [SupportProduct.AD_FREE_MONTHLY] is active. */
const val AD_FREE_ENTITLEMENT = "ad_free"

/**
 * Everything that can be bought in the app. [id] is the product id in App Store Connect and Google Play. Tips unlock nothing: they only say thank you (the "Supporter" mark).
 * [fallbackPrice] is only for texts while the store's localized price isn't known; buttons always show
 * the store's price.
 */
enum class SupportProduct(val id: String, val kind: Kind, val fallbackPrice: String) {
    AD_FREE_MONTHLY("ad_free_monthly", Kind.SUBSCRIPTION, "€1.99"),
    TIP_SMALL("tip_small", Kind.TIP, "€1.99"),
    TIP_MEDIUM("tip_medium", Kind.TIP, "€4.99"),
    TIP_LARGE("tip_large", Kind.TIP, "€9.99"),
    ;

    enum class Kind { SUBSCRIPTION, TIP }

    companion object {
        val tips: List<SupportProduct> = entries.filter { it.kind == Kind.TIP }

        /** Finds the product for a store id. Google Play subscription ids carry the base plan: "ad_free_monthly:monthly". */
        fun forStoreId(storeId: String): SupportProduct? =
            entries.find { storeId == it.id || storeId.startsWith("${it.id}:") }
    }
}

/** The store that handles payments on this platform. */
enum class BillingStore { GOOGLE_PLAY, APP_STORE, NONE }

/** What the store knows about this user's purchases. */
data class CustomerStatus(
    val activeEntitlements: Set<String> = emptySet(),
    /** Every product ever bought, tips (consumables) included. */
    val purchasedProductIds: Set<String> = emptySet(),
    /** When the current ad-free period ends; `null` if unknown or not subscribed. */
    val adFreeExpiresAtMillis: Long? = null,
    /** The store's own page to manage the subscription, if it gave one. */
    val managementUrl: String? = null,
)

/** A product with the price the store shows this user, already formatted in their currency. */
data class ProductPrice(
    val product: SupportProduct,
    val formattedPrice: String,
)

sealed interface PurchaseResult {
    data class Purchased(val customer: CustomerStatus) : PurchaseResult

    /** The user closed the store's payment sheet. Not an error. */
    data object Cancelled : PurchaseResult

    /** Waiting for approval, e.g. Ask to Buy or a slow payment method. Arrives later through the listener. */
    data object Pending : PurchaseResult

    /** No store on this platform. */
    data object NotConfigured : PurchaseResult

    data class Failed(val message: String) : PurchaseResult
}

class BillingException(message: String) : Exception(message)

/**
 * Talks to the app store: Google Play Billing on Android, StoreKit 2 on iOS (from Swift, see `StoreKitBridge.kt`). An interface so tests can use a fake
 * and platforms without a store use [NoBilling]. Methods that read from the store throw [BillingException].
 */
interface BillingClient {
    val store: BillingStore

    /** `false` when purchases can't work in this build: no store on this platform. */
    val isConfigured: Boolean

    /** Only the web build may link to an external donation page; store builds must use in-app purchases. */
    val allowsExternalDonations: Boolean get() = false

    /** Called whenever the store reports new purchase information, e.g. a renewal or a pending purchase that went through. */
    fun setCustomerListener(listener: (CustomerStatus) -> Unit)

    suspend fun customerStatus(): CustomerStatus

    /** Localized prices of the products the store knows; missing ones aren't set up in the store yet. */
    suspend fun prices(): List<ProductPrice>

    suspend fun purchase(product: SupportProduct): PurchaseResult

    /** Asks the store for earlier purchases of this store account (Apple requires a button for it). */
    suspend fun restore(): CustomerStatus
}

/** Purchases aren't available: desktop, web, or an iOS start without the Swift store bridge. */
class NoBilling(
    override val store: BillingStore = BillingStore.NONE,
    override val allowsExternalDonations: Boolean = false,
) : BillingClient {
    override val isConfigured: Boolean get() = false
    override fun setCustomerListener(listener: (CustomerStatus) -> Unit) = Unit
    override suspend fun customerStatus(): CustomerStatus = throw notConfigured()
    override suspend fun prices(): List<ProductPrice> = throw notConfigured()
    override suspend fun purchase(product: SupportProduct): PurchaseResult = PurchaseResult.NotConfigured
    override suspend fun restore(): CustomerStatus = throw notConfigured()

    private fun notConfigured() = BillingException("Purchases are not available yet.")
}

/** The billing of this platform. Call once, from [tech.hookin.challengor.data.AppContainer.shared]. */
expect fun provideBillingClient(): BillingClient
