package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import tech.hookin.challengor.data.billing.BillingStore
import tech.hookin.challengor.data.billing.CustomerStatus
import tech.hookin.challengor.data.billing.FakeBillingClient
import tech.hookin.challengor.data.billing.NoBilling
import tech.hookin.challengor.data.billing.PurchaseResult
import tech.hookin.challengor.data.billing.SupportProduct
import tech.hookin.challengor.data.billing.adFreeCustomer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EntitlementRepositoryTest {
    private val settings = MapSettings()
    private val clock = FakeClock()

    private fun repo(billing: tech.hookin.challengor.data.billing.BillingClient) =
        EntitlementRepository(billing, AppPreferences(settings), clock)

    @Test
    fun notConfiguredReportsUnavailableAndNeverThrows() = runTest {
        val repo = repo(NoBilling())
        assertFalse(repo.isAvailable)
        assertEquals(Entitlements(), repo.entitlements.value)
        assertFalse(repo.refresh())
        assertFalse(repo.loadPrices())
        assertEquals(PurchaseResult.NotConfigured, repo.purchase(SupportProduct.TIP_SMALL))
        assertEquals(RestoreResult.NotConfigured, repo.restore())
        assertNull(repo.manageSubscriptionUrl)
        assertFalse(repo.allowsExternalDonations)
        assertTrue(repo(NoBilling(allowsExternalDonations = true)).allowsExternalDonations, "web build")
    }

    @Test
    fun subscribingMakesAdFreeAndSupporter() = runTest {
        val repo = repo(FakeBillingClient())
        assertIs<PurchaseResult.Purchased>(repo.purchase(SupportProduct.AD_FREE_MONTHLY))
        assertEquals(Entitlements(adFree = true, supporter = true), repo.entitlements.value)
    }

    @Test
    fun tipMakesSupporterButNotAdFree() = runTest {
        val repo = repo(FakeBillingClient())
        repo.purchase(SupportProduct.TIP_MEDIUM)
        assertEquals(Entitlements(adFree = false, supporter = true), repo.entitlements.value)
    }

    @Test
    fun cancelledPurchaseChangesNothing() = runTest {
        val billing = FakeBillingClient().apply { nextPurchaseResult = PurchaseResult.Cancelled }
        val repo = repo(billing)
        assertEquals(PurchaseResult.Cancelled, repo.purchase(SupportProduct.AD_FREE_MONTHLY))
        assertEquals(Entitlements(), repo.entitlements.value)
    }

    @Test
    fun restoreUpdatesEntitlements() = runTest {
        val billing = FakeBillingClient().apply { restorable = adFreeCustomer() }
        val repo = repo(billing)
        assertFalse(repo.entitlements.value.adFree)

        val result = repo.restore()

        assertEquals(RestoreResult.Restored(Entitlements(adFree = true, supporter = true)), result)
        assertTrue(repo.entitlements.value.adFree)
    }

    @Test
    fun restoreOfflineFailsAndKeepsState() = runTest {
        val repo = repo(FakeBillingClient(online = false))
        assertIs<RestoreResult.Failed>(repo.restore())
        assertEquals(Entitlements(), repo.entitlements.value)
    }

    @Test
    fun cachedEntitlementUsedWhenOffline() = runTest {
        val online = FakeBillingClient(customer = adFreeCustomer(expiresAtMillis = clock.nowMillis() + 30L * DAY))
        assertTrue(repo(online).refresh())

        // Next start: no connection.
        val offline = repo(FakeBillingClient(online = false))
        assertTrue(offline.entitlements.value.adFree, "read from the cache before any store call")
        assertFalse(offline.refresh())
        assertTrue(offline.entitlements.value.adFree, "a failed refresh keeps the cached state")
    }

    @Test
    fun cachedAdFreeEndsAfterThePaidPeriodPlusGrace() = runTest {
        repo(FakeBillingClient(customer = adFreeCustomer(expiresAtMillis = clock.nowMillis() + DAY))).refresh()
        clock.advanceDays(1 + 3 + 1)

        val offline = repo(FakeBillingClient(online = false))
        assertFalse(offline.entitlements.value.adFree)
        assertTrue(offline.entitlements.value.supporter, "having supported stays")
    }

    @Test
    fun storeListenerUpdatesEntitlements() = runTest {
        val billing = FakeBillingClient(customer = adFreeCustomer())
        val repo = repo(billing)
        repo.start(this)
        testScheduler.advanceUntilIdle()
        assertTrue(repo.entitlements.value.adFree)

        billing.push(CustomerStatus(purchasedProductIds = billing.customer.purchasedProductIds))
        assertFalse(repo.entitlements.value.adFree, "subscription expired")
    }

    @Test
    fun manageSubscriptionLinksToTheStore() {
        assertEquals(
            "https://play.google.com/store/account/subscriptions?sku=ad_free_monthly&package=tech.hookin.challengor",
            repo(FakeBillingClient(store = BillingStore.GOOGLE_PLAY)).manageSubscriptionUrl,
        )
        assertEquals(
            "https://apps.apple.com/account/subscriptions",
            repo(FakeBillingClient(store = BillingStore.APP_STORE)).manageSubscriptionUrl,
        )
    }

    @Test
    fun playSubscriptionIdsWithBasePlanAreRecognised() {
        assertEquals(SupportProduct.AD_FREE_MONTHLY, SupportProduct.forStoreId("ad_free_monthly:monthly"))
        assertEquals(SupportProduct.TIP_LARGE, SupportProduct.forStoreId("tip_large"))
        assertNull(SupportProduct.forStoreId("tip_largest"))
    }

    private companion object {
        const val DAY = 24L * 60 * 60 * 1000
    }
}
