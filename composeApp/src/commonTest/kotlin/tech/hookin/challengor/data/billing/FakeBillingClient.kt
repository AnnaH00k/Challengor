package tech.hookin.challengor.data.billing

/** A store in memory. [online] `false` makes every store call fail like a missing connection. */
class FakeBillingClient(
    var customer: CustomerStatus = CustomerStatus(),
    var online: Boolean = true,
    override val store: BillingStore = BillingStore.GOOGLE_PLAY,
) : BillingClient {
    override val isConfigured: Boolean get() = true

    /** What [restore] finds, e.g. a subscription bought on another device. */
    var restorable: CustomerStatus? = null

    /** What the next [purchase] returns instead of succeeding. */
    var nextPurchaseResult: PurchaseResult? = null

    private var listener: ((CustomerStatus) -> Unit)? = null

    override fun setCustomerListener(listener: (CustomerStatus) -> Unit) {
        this.listener = listener
    }

    /** Like the store pushing new info, e.g. a renewal or an expiry. */
    fun push(status: CustomerStatus) {
        customer = status
        listener?.invoke(status)
    }

    override suspend fun customerStatus(): CustomerStatus = checkOnline().let { customer }

    override suspend fun prices(): List<ProductPrice> {
        checkOnline()
        return SupportProduct.entries.map { ProductPrice(it, it.fallbackPrice) }
    }

    override suspend fun purchase(product: SupportProduct): PurchaseResult {
        nextPurchaseResult?.let { nextPurchaseResult = null; return it }
        if (!online) return PurchaseResult.Failed("offline")
        customer = when (product.kind) {
            SupportProduct.Kind.SUBSCRIPTION -> customer.copy(
                activeEntitlements = customer.activeEntitlements + AD_FREE_ENTITLEMENT,
                purchasedProductIds = customer.purchasedProductIds + product.id,
            )
            SupportProduct.Kind.TIP -> customer.copy(purchasedProductIds = customer.purchasedProductIds + product.id)
        }
        return PurchaseResult.Purchased(customer)
    }

    override suspend fun restore(): CustomerStatus {
        checkOnline()
        restorable?.let { customer = it }
        return customer
    }

    private fun checkOnline() {
        if (!online) throw BillingException("offline")
    }
}

fun adFreeCustomer(expiresAtMillis: Long? = null) = CustomerStatus(
    activeEntitlements = setOf(AD_FREE_ENTITLEMENT),
    purchasedProductIds = setOf("${SupportProduct.AD_FREE_MONTHLY.id}:monthly"),
    adFreeExpiresAtMillis = expiresAtMillis,
)
