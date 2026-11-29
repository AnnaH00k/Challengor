package tech.hookin.challengor.ui.screens.support

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.Entitlements
import tech.hookin.challengor.data.RestoreResult
import tech.hookin.challengor.data.billing.BillingStore
import tech.hookin.challengor.data.billing.ProductPrice
import tech.hookin.challengor.data.billing.PurchaseResult
import tech.hookin.challengor.data.billing.SupportProduct
import tech.hookin.challengor.ui.uiStateOf

/** Links shown on the support page. Fill in before publishing; empty ones are left out. */
object SupportLinks {
    /** Only used by the web build: store builds must take tips through in-app purchases. */
    const val WEB_DONATION_URL = ""

    /** Required by Apple and Google for subscriptions. The page is docs/privacy.html (GitHub Pages). */
    const val PRIVACY_POLICY_URL = "https://annah00k.github.io/Challengor/privacy.html"

    /** Apple's standard licence agreement, used unless the app gets its own terms. */
    const val APPLE_TERMS_URL = "https://www.apple.com/legal/internet-services/itunes/dev/stdeula/"
    const val GOOGLE_PLAY_TERMS_URL = "https://play.google.com/about/play-terms/"
}

sealed interface SupportMessage {
    data class ThankYouTip(val price: String) : SupportMessage
    data object Subscribed : SupportMessage
    data object Pending : SupportMessage
    data class Restored(val found: Boolean) : SupportMessage
    data class Error(val text: String) : SupportMessage
}

enum class PricesState { LOADING, LOADED, FAILED }

data class SupportUiState(
    /** Purchases work in this build. `false`: show "not available yet" (desktop, web, or no API key yet). */
    val available: Boolean,
    val store: BillingStore,
    val allowsExternalDonations: Boolean,
    val entitlements: Entitlements = Entitlements(),
    val prices: Map<SupportProduct, ProductPrice> = emptyMap(),
    val pricesState: PricesState = PricesState.LOADING,
    /** The product being bought right now; buttons are disabled meanwhile. */
    val buying: SupportProduct? = null,
    val restoring: Boolean = false,
    val message: SupportMessage? = null,
    val manageSubscriptionUrl: String? = null,
) {
    val busy: Boolean get() = buying != null || restoring
    val subscriptionPrice: ProductPrice? get() = prices[SupportProduct.AD_FREE_MONTHLY]
    val tipPrices: List<ProductPrice> get() = SupportProduct.tips.mapNotNull { prices[it] }
}

class SupportViewModel(container: AppContainer) : ViewModel() {
    private val repo = container.entitlements

    private val local = MutableStateFlow(
        SupportUiState(
            available = repo.isAvailable,
            store = repo.store,
            allowsExternalDonations = repo.allowsExternalDonations,
            pricesState = if (repo.isAvailable) PricesState.LOADING else PricesState.FAILED,
        ),
    )

    val uiState: StateFlow<SupportUiState> = uiStateOf(
        combine(local, repo.entitlements, repo.prices) { state, entitlements, prices ->
            state.copy(entitlements = entitlements, prices = prices, manageSubscriptionUrl = repo.manageSubscriptionUrl)
        },
        local.value.copy(entitlements = repo.entitlements.value, prices = repo.prices.value),
    )

    init {
        if (repo.isAvailable) {
            loadPrices()
            viewModelScope.launch { repo.refresh() }
        }
    }

    fun loadPrices() {
        local.update { it.copy(pricesState = PricesState.LOADING) }
        viewModelScope.launch {
            val ok = repo.loadPrices()
            local.update { it.copy(pricesState = if (ok) PricesState.LOADED else PricesState.FAILED) }
        }
    }

    fun buy(product: SupportProduct) {
        if (local.value.busy) return
        local.update { it.copy(buying = product, message = null) }
        viewModelScope.launch {
            val message = when (val result = repo.purchase(product)) {
                is PurchaseResult.Purchased -> when (product.kind) {
                    SupportProduct.Kind.TIP ->
                        SupportMessage.ThankYouTip(repo.prices.value[product]?.formattedPrice ?: product.fallbackPrice)
                    SupportProduct.Kind.SUBSCRIPTION -> SupportMessage.Subscribed
                }
                PurchaseResult.Cancelled -> null
                PurchaseResult.Pending -> SupportMessage.Pending
                PurchaseResult.NotConfigured -> SupportMessage.Error(NOT_AVAILABLE)
                is PurchaseResult.Failed -> SupportMessage.Error(result.message)
            }
            local.update { it.copy(buying = null, message = message) }
        }
    }

    fun restore() {
        if (local.value.busy) return
        local.update { it.copy(restoring = true, message = null) }
        viewModelScope.launch {
            val message = when (val result = repo.restore()) {
                is RestoreResult.Restored -> SupportMessage.Restored(found = result.entitlements.adFree || result.entitlements.supporter)
                RestoreResult.NotConfigured -> SupportMessage.Error(NOT_AVAILABLE)
                is RestoreResult.Failed -> SupportMessage.Error(result.message)
            }
            local.update { it.copy(restoring = false, message = message) }
        }
    }

    fun dismissMessage() = local.update { it.copy(message = null) }

    private companion object {
        const val NOT_AVAILABLE = "Purchases are not available yet."
    }
}
