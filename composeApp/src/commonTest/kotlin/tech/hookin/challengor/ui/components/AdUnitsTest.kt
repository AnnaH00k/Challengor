package tech.hookin.challengor.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AdUnitsTest {
    @Test
    fun releaseBuildsUseTheRealUnits() {
        assertEquals(
            "ca-app-pub-8710642569603774/4665261948",
            AdUnits.forPlacement(AdPlacement.EXPLORE_BOTTOM).id(AdPlatform.ANDROID, debug = false),
        )
        assertEquals(
            "ca-app-pub-8710642569603774/3873110369",
            AdUnits.forPlacement(AdPlacement.EXPLORE_FEED).id(AdPlatform.IOS, debug = false),
        )
        assertEquals(
            "ca-app-pub-8710642569603774/7283686422",
            AdUnits.forRewarded(RewardedPlacement.TODAY_AD_FREE).id(AdPlatform.IOS, debug = false),
        )
        val inline = listOf(AdPlacement.TODAY_FEED, AdPlacement.MY_CHALLENGES, AdPlacement.CHALLENGE_DETAIL, AdPlacement.TIME_STATS)
        for (placement in inline) assertEquals(AdUnit.DASHBOARD_INLINE, AdUnits.forPlacement(placement))
        val video = listOf(
            RewardedPlacement.FILE_EXPORT,
            RewardedPlacement.FILE_IMPORT,
            RewardedPlacement.JOIN_CHALLENGE,
            RewardedPlacement.STREAK_FREEZE,
            RewardedPlacement.SAVE_VIDEO,
        )
        for (placement in video) assertEquals(AdUnit.EXPORT_IMPORT_VIDEO, AdUnits.forRewarded(placement))
    }

    @Test
    fun debugBuildsOnlyEverUseGoogleTestUnits() {
        for (unit in AdUnit.entries) {
            for (platform in AdPlatform.entries) {
                val id = unit.id(platform, debug = true)
                assertTrue(id.startsWith("ca-app-pub-3940256099942544/"), "$unit on $platform: $id")
            }
        }
        assertEquals(AdUnits.TEST_REWARDED_ANDROID, AdUnit.EXPORT_IMPORT_VIDEO.id(AdPlatform.ANDROID, debug = true))
        assertEquals(AdUnits.TEST_BANNER_IOS, AdUnit.EXPLORE_FEED.id(AdPlatform.IOS, debug = true))
    }

    @Test
    fun theCentralSwitchTurnsAdsOffAndOn() {
        val default = AdsConfig.defaultMode
        try {
            AdsConfig.mode = AdMode.OFF
            assertEquals(AdMode.OFF, AdsConfig.modeFlow.value)
            assertFalse(rewardedAdsAvailable)
        } finally {
            AdsConfig.mode = default
        }
        assertEquals(default, AdsConfig.modeFlow.value)
        // The web has no ads at all (its default is OFF), so gates stay open there.
        assertEquals(default != AdMode.OFF, rewardedAdsAvailable)
    }
}
