package tech.hookin.challengor.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import tech.hookin.challengor.data.billing.AD_FREE_ENTITLEMENT
import tech.hookin.challengor.data.billing.BillingClient
import tech.hookin.challengor.data.billing.BillingStore
import tech.hookin.challengor.data.billing.CustomerStatus
import tech.hookin.challengor.data.billing.ProductPrice
import tech.hookin.challengor.data.billing.PurchaseResult
import tech.hookin.challengor.data.billing.SupportProduct

/**
 * What the user's purchases give them.
 * [adFree]: the monthly subscription is active, so no ads anywhere and ad gates open right away.
 * [supporter]: they left a tip or subscribed at some point. Only a thank-you mark, it unlocks nothing.
 */
@Serializable
data class Entitlements(
    val adFree: Boolean = false,
    val supporter: Boolean = false,
)

/** [Entitlements] as stored on the device, with the end of the paid ad-free period. */
@Serializable
data class CachedEntitlements(
    val entitlements: Entitlements = Entitlements(),
    val adFreeExpiresAtMillis: Long? = null,
)

sealed interface RestoreResult {
    data class Restored(val entitlements: Entitlements) : RestoreResult
    data object NotConfigured : RestoreResult
    data class Failed(val message: String) : RestoreResult
}

/**
 * The user's purchases, from the store (through [BillingClient]) and kept up to date by its listener.
 * The last known state is cached in [AppPreferences], so a subscriber who starts the app offline
 * doesn't see ads; the cached ad-free state stops counting [OFFLINE_GRACE_MILLIS] after the paid period ended.
 */
class EntitlementRepository(
    private val billing: BillingClient,
    private val preferences: AppPreferences,
    private val clock: AppClock,
) {
    private val _entitlements = MutableStateFlow(loadCached())
    val entitlements: StateFlow<Entitlements> = _entitlements.asStateFlow()

    private val _prices = MutableStateFlow<Map<SupportProduct, ProductPrice>>(emptyMap())

    /** Localized store prices, after [loadPrices]. */
    val prices: StateFlow<Map<SupportProduct, ProductPrice>> = _prices.asStateFlow()

    /** `false` when purchases can't work in this build; the support page says "not available yet" then. */
    val isAvailable: Boolean get() = billing.isConfigured

    val store: BillingStore get() = billing.store

    /** Only the web build may link to an external donation page. */
    val allowsExternalDonations: Boolean get() = billing.allowsExternalDonations

    private var managementUrl: String? = null

    /** Where the user manages or cancels the subscription: the store's account page. */
    val manageSubscriptionUrl: String?
        get() = managementUrl ?: when (billing.store) {
            BillingStore.GOOGLE_PLAY ->
                "https://play.google.com/store/account/subscriptions?sku=${SupportProduct.AD_FREE_MONTHLY.id}&package=$ANDROID_PACKAGE"
            BillingStore.APP_STORE -> "https://apps.apple.com/account/subscriptions"
            BillingStore.NONE -> null
        }

    /** Listens for store updates (renewals, pending purchases that went through) and reads the current state once. */
    fun start(scope: CoroutineScope) {
        if (!billing.isConfigured) return
        billing.setCustomerListener(::apply)
        scope.launch { refresh() }
    }

    /** Reads the purchase state from the store. Returns `false` when offline or not configured; the cache stays then. */
    suspend fun refresh(): Boolean {
        if (!billing.isConfigured) return false
        return storeCall { apply(billing.customerStatus()) } != null
    }

    /** Loads the localized prices. Returns `false` if the store couldn't be reached. */
    suspend fun loadPrices(): Boolean {
        if (!billing.isConfigured) return false
        val prices = storeCall { billing.prices() } ?: return false
        _prices.value = prices.associateBy { it.product }
        return true
    }

    suspend fun purchase(product: SupportProduct): PurchaseResult {
        if (!billing.isConfigured) return PurchaseResult.NotConfigured
        val result = try {
            billing.purchase(product)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PurchaseResult.Failed(e.message ?: "The purchase didn't go through.")
        }
        if (result is PurchaseResult.Purchased) {
            // A tip is a consumable; some stores report it late, but the thank-you shows right away.
            apply(result.customer, tipped = product.kind == SupportProduct.Kind.TIP)
        }
        return result
    }

    suspend fun restore(): RestoreResult {
        if (!billing.isConfigured) return RestoreResult.NotConfigured
        return try {
            RestoreResult.Restored(apply(billing.restore()))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RestoreResult.Failed(e.message ?: "Purchases couldn't be restored.")
        }
    }

    private fun apply(status: CustomerStatus): Entitlements = apply(status, tipped = false)

    private fun apply(status: CustomerStatus, tipped: Boolean): Entitlements {
        val adFree = AD_FREE_ENTITLEMENT in status.activeEntitlements
        val boughtTip = status.purchasedProductIds.any { id -> SupportProduct.forStoreId(id)?.kind == SupportProduct.Kind.TIP }
        val boughtAdFree = status.purchasedProductIds.any { SupportProduct.forStoreId(it) == SupportProduct.AD_FREE_MONTHLY }
        val entitlements = Entitlements(
            adFree = adFree,
            // Once a supporter, always a supporter on this device.
            supporter = _entitlements.value.supporter || tipped || boughtTip || adFree || boughtAdFree,
        )
        status.managementUrl?.let { managementUrl = it }
        preferences.cacheEntitlements(CachedEntitlements(entitlements, status.adFreeExpiresAtMillis.takeIf { adFree }))
        _entitlements.value = entitlements
        return entitlements
    }

    private fun loadCached(): Entitlements {
        val cached = preferences.cachedEntitlements() ?: return Entitlements()
        val expiresAt = cached.adFreeExpiresAtMillis
        val expired = expiresAt != null && clock.nowMillis() > expiresAt + OFFLINE_GRACE_MILLIS
        return if (expired) cached.entitlements.copy(adFree = false) else cached.entitlements
    }

    private inline fun <T> storeCall(block: () -> T): T? =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // BillingException: offline or the store had a problem.
            null
        }

    companion object {
        const val ANDROID_PACKAGE = "tech.hookin.challengor"

        /** How long a cached ad-free state still counts after the paid period, while the store can't be reached. */
        const val OFFLINE_GRACE_MILLIS = 3L * 24 * 60 * 60 * 1000
    }
}
