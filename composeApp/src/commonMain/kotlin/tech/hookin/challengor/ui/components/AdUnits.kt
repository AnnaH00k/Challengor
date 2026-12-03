package tech.hookin.challengor.ui.components

/** The platforms with real AdMob ads. */
enum class AdPlatform { ANDROID, IOS }

/**
 * The AdMob ad units, one per kind of spot. The app IDs live in the platform shells
 * (Android manifest placeholder `admobAppId`, iOS `GADApplicationIdentifier` in Info.plist)
 * and are repeated in [AdUnits] for reference.
 *
 * @property android The unit number after `ca-app-pub-…/` on Android.
 * @property ios The same on iOS.
 */
enum class AdUnit(val android: String, val ios: String, val rewarded: Boolean = false) {
    /** Banner at the bottom of Explore. */
    EXPLORE_BANNER(android = "4665261948", ios = "5297872676"),

    /** 300 × 250 medium rectangle between the challenges in Explore. */
    EXPLORE_FEED(android = "9863803646", ios = "3873110369"),

    /** Inline banners on Today, My challenges, the challenge page (and its join page) and the time stats. */
    DASHBOARD_INLINE(android = "3565988604", ios = "4687498582"),

    /** Banners on the Tracker: under the week total and between the day groups. */
    TRACKER_BANNER(android = "4285734409", ios = "8684144410"),

    /** Banner on the Calendar, under the month grid or under the day/week grid. */
    CALENDAR_BANNER(android = "8579755523", ios = "1164747046"),

    /** Video before exporting, importing or saving a video to the gallery, and for earning a streak freeze. */
    EXPORT_IMPORT_VIDEO(android = "5260158313", ios = "2230670294", rewarded = true),

    /** Video that hides the ads on Today until midnight. */
    TODAY_AD_FREE(android = "9265358644", ios = "7283686422", rewarded = true),
    ;

    /**
     * The full ad unit ID. Debug builds always get Google's test units: clicking or even just
     * loading real ads while developing can get the AdMob account suspended.
     */
    fun id(platform: AdPlatform, debug: Boolean): String {
        if (debug) return AdUnits.testUnit(platform, rewarded)
        val unit = when (platform) {
            AdPlatform.ANDROID -> android
            AdPlatform.IOS -> ios
        }
        return "${AdUnits.PUBLISHER}/$unit"
    }
}

object AdUnits {
    const val PUBLISHER = "ca-app-pub-8710642569603774"
    const val ANDROID_APP_ID = "$PUBLISHER~6431136730"
    const val IOS_APP_ID = "$PUBLISHER~3912784605"

    /** Google's official test units, https://developers.google.com/admob/android/test-ads (and /ios/). */
    private const val GOOGLE_TEST = "ca-app-pub-3940256099942544"
    const val TEST_BANNER_ANDROID = "$GOOGLE_TEST/6300978111"
    const val TEST_REWARDED_ANDROID = "$GOOGLE_TEST/5224354917"
    const val TEST_BANNER_IOS = "$GOOGLE_TEST/2934735716"
    const val TEST_REWARDED_IOS = "$GOOGLE_TEST/1712485313"

    /** The fixed-size test banner unit serves any fixed size, the medium rectangle too. */
    fun testUnit(platform: AdPlatform, rewarded: Boolean): String = when (platform) {
        AdPlatform.ANDROID -> if (rewarded) TEST_REWARDED_ANDROID else TEST_BANNER_ANDROID
        AdPlatform.IOS -> if (rewarded) TEST_REWARDED_IOS else TEST_BANNER_IOS
    }

    fun forPlacement(placement: AdPlacement): AdUnit = when (placement) {
        AdPlacement.EXPLORE_BOTTOM -> AdUnit.EXPLORE_BANNER
        AdPlacement.EXPLORE_FEED -> AdUnit.EXPLORE_FEED
        AdPlacement.TRACKER -> AdUnit.TRACKER_BANNER
        AdPlacement.CALENDAR -> AdUnit.CALENDAR_BANNER
        AdPlacement.TODAY_FEED,
        AdPlacement.MY_CHALLENGES,
        AdPlacement.CHALLENGE_DETAIL,
        AdPlacement.CHALLENGE_JOIN,
        AdPlacement.TIME_STATS,
        -> AdUnit.DASHBOARD_INLINE
    }

    fun forRewarded(placement: RewardedPlacement): AdUnit = when (placement) {
        RewardedPlacement.FILE_EXPORT,
        RewardedPlacement.FILE_IMPORT,
        RewardedPlacement.STREAK_FREEZE,
        RewardedPlacement.SAVE_VIDEO,
        -> AdUnit.EXPORT_IMPORT_VIDEO
        RewardedPlacement.TODAY_AD_FREE -> AdUnit.TODAY_AD_FREE
    }
}
