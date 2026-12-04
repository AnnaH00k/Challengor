package tech.hookin.challengor.ui.components

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.billing.FakeBillingClient
import tech.hookin.challengor.data.billing.SupportProduct
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdFreeTest {
    @AfterTest
    fun reset() {
        AdsConfig.setAdFree(false)
        AdsConfig.mode = AdMode.PLACEHOLDER
    }

    @Test
    fun adFreeTurnsAdsOffAndOpensAdGates() {
        AdsConfig.mode = AdMode.PLACEHOLDER
        assertEquals(platformHasVideoAds, rewardedAdsAvailable, "the web has no video ads")
        assertEquals(AdMode.PLACEHOLDER, AdsConfig.activeMode)

        AdsConfig.setAdFree(true)

        assertEquals(AdMode.OFF, AdsConfig.activeMode, "no ad slots")
        assertFalse(rewardedAdsAvailable, "ad gates run the action right away")
        assertEquals(AdMode.PLACEHOLDER, AdsConfig.mode, "the configured mode stays for when the subscription ends")

        AdsConfig.setAdFree(false)
        assertEquals(platformHasVideoAds, rewardedAdsAvailable, "the web has no video ads")
    }

    @Test
    fun subscribingSwitchesAdsOffThroughTheContainer() = runTest {
        val container = AppContainer(MapSettings(), FakeClock(), seedSamples = false, billing = FakeBillingClient())
        val job = backgroundScope.syncAdFree(container.entitlements.entitlements)
        assertFalse(AdsConfig.adFree)

        container.entitlements.purchase(SupportProduct.AD_FREE_MONTHLY)
        assertTrue(container.entitlements.entitlements.value.adFree, "purchase went through")
        // runCurrent, not advanceUntilIdle: that one doesn't run background-scope work.
        testScheduler.runCurrent()

        assertTrue(AdsConfig.adFree, "ads switched off")
        assertFalse(rewardedAdsAvailable)
        job.cancel()
    }
}
