package tech.hookin.challengor.ui.navigation

/**
 * Screens a debug build can open right away, for store screenshots: the `screenshot_route` intent
 * extra on Android, the `-screenshot_route` launch argument on iOS. The demo user's data
 * (`DemoData`) decides which challenge, day or video each one shows.
 */
enum class ScreenshotRoute(val key: String) {
    /** The Today dashboard; the same as no route. */
    TODAY("today"),

    /** The challenge page with the journey's photos, collage video and diary. */
    CHALLENGE("challenge"),

    /** Focus mode with a running timer and the recording bubble. */
    FOCUS("focus"),

    /** The player of yesterday's work timelapse. */
    WORK_LAPSE("worklapse"),

    /** Today with the streak sheet and its freezes open. */
    STREAK("streak"),

    /** The share image of the journey. */
    SHARE("share"),

    /** The profile with its moments mosaic. */
    MOMENTS("moments"),

    /** Support Challengor: tips and going ad-free. */
    SUPPORT("support"),

    /** The calendar's week view: events, task badges and tracked time. */
    CALENDAR("calendar"),

    /** The Calendar tab in tracker mode, with a running timer and the week's total. */
    TRACKER("tracker"),

    /** The Explore hub on its Challenges tab. */
    EXPLORE("explore"),

    /** A new challenge's day plan with its repeating tasks, filled in from Charlotte's portfolio challenge. */
    CREATE("create"),

    /** The time statistics over a custom range (the last 30 days). */
    STATS("stats"),

    /** Today with every task done, as the day-complete celebration shows. */
    DONE("done"),
    ;

    companion object {
        fun parse(key: String?): ScreenshotRoute? = entries.find { it.key == key?.trim()?.lowercase() }
    }
}

/**
 * Launch options of debug builds for demos and store screenshots, set by the platform before the
 * first screen shows. Release builds never set them, so everything here stays `null` there.
 */
object DemoLaunch {
    /** The screen to open once the app has started. */
    var route: ScreenshotRoute? = null

    /** A JPEG shown in the recording bubble instead of the camera, for a faked recording. */
    var bubbleFrame: ByteArray? = null

    /** The challenge page opens scrolled to the journey, once. */
    var scrollToJourney: Boolean = false

    /** The support page opens scrolled to going ad-free and tips, once. */
    var scrollToOffers: Boolean = false

    /** A new challenge starts as a copy of this challenge's draft, scrolled to its tasks, once. */
    var createDraftFrom: String? = null

    /** The time statistics open on the last 30 days as a custom range, once. */
    var customStatsRange: Boolean = false
}
