package tech.hookin.challengor.ui.components

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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
        val inline = listOf(AdPlacement.TODAY_FEED, AdPlacement.MY_CHALLENGES, AdPlacement.CHALLENGE_DETAIL, AdPlacement.CHALLENGE_JOIN, AdPlacement.TIME_STATS)
        for (placement in inline) assertEquals(AdUnit.DASHBOARD_INLINE, AdUnits.forPlacement(placement))
        val video = listOf(
            RewardedPlacement.FILE_EXPORT,
            RewardedPlacement.FILE_IMPORT,
            RewardedPlacement.STREAK_FREEZE,
            RewardedPlacement.SAVE_VIDEO,
        )
        for (placement in video) assertEquals(AdUnit.EXPORT_IMPORT_VIDEO, AdUnits.forRewarded(placement))
    }

    @Test
    fun trackerAndCalendarHaveTheirOwnBanners() {
        assertEquals(AdUnit.TRACKER_BANNER, AdUnits.forPlacement(AdPlacement.TRACKER))
        assertEquals(AdUnit.CALENDAR_BANNER, AdUnits.forPlacement(AdPlacement.CALENDAR))
        assertEquals("ca-app-pub-8710642569603774/4285734409", AdUnit.TRACKER_BANNER.id(AdPlatform.ANDROID, debug = false))
        assertEquals("ca-app-pub-8710642569603774/8684144410", AdUnit.TRACKER_BANNER.id(AdPlatform.IOS, debug = false))
        assertEquals("ca-app-pub-8710642569603774/8579755523", AdUnit.CALENDAR_BANNER.id(AdPlatform.ANDROID, debug = false))
        assertEquals("ca-app-pub-8710642569603774/1164747046", AdUnit.CALENDAR_BANNER.id(AdPlatform.IOS, debug = false))
        assertFalse(AdUnit.TRACKER_BANNER.rewarded)
        assertFalse(AdUnit.CALENDAR_BANNER.rewarded)
    }

    @Test
    fun everyPlacementHasABannerUnitAndEveryRewardedOneAVideoUnit() {
        for (placement in AdPlacement.entries) {
            assertFalse(AdUnits.forPlacement(placement).rewarded, "$placement")
        }
        for (placement in RewardedPlacement.entries) {
            assertTrue(AdUnits.forRewarded(placement).rewarded, "$placement")
        }
        // Every unit is used by some spot, and no two units share a number.
        val used = AdPlacement.entries.map(AdUnits::forPlacement) + RewardedPlacement.entries.map(AdUnits::forRewarded)
        assertEquals(AdUnit.entries.toSet(), used.toSet())
        val numbers = AdUnit.entries.flatMap { listOf(it.android, it.ios) }
        assertEquals(numbers.size, numbers.toSet().size)
    }

    @Test
    fun appIdsAreUnchanged() {
        assertEquals("ca-app-pub-8710642569603774~6431136730", AdUnits.ANDROID_APP_ID)
        assertEquals("ca-app-pub-8710642569603774~3912784605", AdUnits.IOS_APP_ID)
    }

    @Test
    fun debugBuildsOnlyEverUseGoogleTestUnits() {
        for (unit in AdUnit.entries) {
            for (platform in listOf(AdPlatform.ANDROID, AdPlatform.IOS)) {
                val id = assertNotNull(unit.id(platform, debug = true))
                assertTrue(id.startsWith("ca-app-pub-3940256099942544/"), "$unit on $platform: $id")
            }
        }
        assertEquals(AdUnits.TEST_REWARDED_ANDROID, AdUnit.EXPORT_IMPORT_VIDEO.id(AdPlatform.ANDROID, debug = true))
        assertEquals(AdUnits.TEST_BANNER_IOS, AdUnit.EXPLORE_FEED.id(AdPlatform.IOS, debug = true))
        assertEquals(AdUnits.TEST_BANNER_ANDROID, AdUnit.TRACKER_BANNER.id(AdPlatform.ANDROID, debug = true))
        assertEquals(AdUnits.TEST_BANNER_IOS, AdUnit.CALENDAR_BANNER.id(AdPlatform.IOS, debug = true))
        assertEquals(AdUnits.TEST_REWARDED_IOS, AdUnit.TODAY_AD_FREE.id(AdPlatform.IOS, debug = true))
    }

    @Test
    fun theWebUsesItsOwnAdSenseSlotsAndNoVideos() {
        assertEquals("1367549722", AdUnit.EXPLORE_BANNER.id(AdPlatform.WEB, debug = false))
        assertEquals("1639012469", AdUnit.EXPLORE_FEED.id(AdPlatform.WEB, debug = true))
        assertEquals("8638313892", AdUnits.forPlacement(AdPlacement.CHALLENGE_JOIN).id(AdPlatform.WEB, debug = false))
        assertEquals("2760522446", AdUnits.forPlacement(AdPlacement.TRACKER).id(AdPlatform.WEB, debug = false))
        assertEquals("6508195763", AdUnits.forPlacement(AdPlacement.CALENDAR).id(AdPlatform.WEB, debug = false))
        for (placement in AdPlacement.entries) {
            assertNotNull(AdUnits.forPlacement(placement).id(AdPlatform.WEB, debug = false), "$placement")
        }
        for (placement in RewardedPlacement.entries) {
            assertNull(AdUnits.forRewarded(placement).id(AdPlatform.WEB, debug = false), "$placement")
        }
        val slots = AdUnit.entries.mapNotNull { it.web }
        assertEquals(slots.size, slots.toSet().size)
        assertEquals("ca-pub-8710642569603774", AdUnits.WEB_CLIENT)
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
        // The web has banners but no videos, so gates stay open there.
        assertEquals(default != AdMode.OFF && platformHasVideoAds, rewardedAdsAvailable)
    }
}
