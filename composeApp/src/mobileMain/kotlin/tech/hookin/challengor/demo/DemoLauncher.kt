package tech.hookin.challengor.demo

import kotlinx.datetime.TimeZone
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.DemoData
import tech.hookin.challengor.data.provideWorkLapseStorage
import tech.hookin.challengor.model.CameraFacing
import tech.hookin.challengor.model.MILLIS_PER_MINUTE
import tech.hookin.challengor.ui.components.AdMode
import tech.hookin.challengor.ui.components.AdsConfig
import tech.hookin.challengor.ui.navigation.DemoLaunch
import tech.hookin.challengor.ui.navigation.ScreenshotRoute
import tech.hookin.challengor.worklapse.WorkLapseCapture

/**
 * Launch options of debug builds, for demos and store screenshots. Read by the platforms from
 * Android intent extras or iOS launch arguments of the same names; release builds never read them.
 *
 * @property seed `seed_demo`: replace all data with the demo user (see [DemoSeeder]).
 * @property adFree `demo_ad_free`: pretend the user has (`true`) or hasn't (`false`) gone ad-free.
 * @property placeholderAds `demo_ads=placeholder`: the app's own grey ad spaces instead of AdMob test ads.
 * @property route `screenshot_route`: the screen to open, see [ScreenshotRoute].
 */
data class DemoOptions(
    val seed: Boolean = false,
    val adFree: Boolean? = null,
    val placeholderAds: Boolean = false,
    val route: ScreenshotRoute? = null,
) {
    val any: Boolean get() = seed || adFree != null || placeholderAds || route != null

    /** Whether [DemoLauncher.prepare] has work to do before the first screen. */
    val needsPreparing: Boolean get() = seed || route != null
}

object DemoLauncher {
    /** Minutes the faked focus session has been going in the screenshot. */
    private const val FOCUS_MINUTES = 14

    /** Minutes the writing timer has been running in the tracker screenshot. */
    private const val TRACKER_MINUTES = 26

    /** Takes effect at once; call before the first screen is composed. */
    fun applyNow(options: DemoOptions) {
        val container = AppContainer.shared
        options.adFree?.let(container.entitlements::overrideForDemo)
        if (options.placeholderAds) AdsConfig.mode = AdMode.PLACEHOLDER
        DemoLaunch.route = options.route
        // Simulators can't be given the notification permission from outside: "Not now" for the hint.
        if (options.route != null) container.preferences.dismissNotificationPrompt()
    }

    /** The slow part: seeding and setting up the state a screenshot needs. Call off the main thread. */
    suspend fun prepare(options: DemoOptions) {
        val container = AppContainer.shared
        if (options.seed) DemoSeeder.seed()
        val today = container.clock.today()
        val now = container.clock.nowMillis()
        if (options.route == ScreenshotRoute.FOCUS) {
            // Today's writing timer running, filmed by a faked recording (there's no camera to show).
            container.store.update { DemoData.withRunningWritingTimer(it, today, now, FOCUS_MINUTES) }
            container.workLapseCapture.showDemoRecording(CameraFacing.FRONT, FOCUS_MINUTES * MILLIS_PER_MINUTE + 23_000)
            val storage = provideWorkLapseStorage()
            val frames = storage.frames(DemoData.WORK_LAPSE_ID)
            DemoLaunch.bubbleFrame = frames.getOrNull(frames.size * 2 / 3)?.let { storage.readFrame(DemoData.WORK_LAPSE_ID, it) }
        } else if (options.route != null) {
            // Left over from a focus screenshot before.
            if (container.workLapseCapture.state.value.id == WorkLapseCapture.DEMO_RECORDING_ID) container.workLapseRecorder.stop()
            container.store.update { s -> s.copy(runningTimers = s.runningTimers.filter { it.participationId != DemoData.WRITING_RUN_ID }) }
        }
        if (options.route != null && !options.seed) {
            // Today's ticks and time as seeded, also after the day-complete screenshot ticked off everything.
            val fresh = DemoData.build(today, TimeZone.currentSystemDefault(), now).state
            container.store.update { DemoData.withTodayAsSeeded(it, fresh, today) }
        }
        when (options.route) {
            // Today's writing session going on in the tracker, with the rest of the week behind it.
            ScreenshotRoute.TRACKER -> container.store.update { DemoData.withRunningWritingTimer(it, today, now, TRACKER_MINUTES) }
            ScreenshotRoute.DONE -> container.store.update { DemoData.withDayComplete(it, today, now) }
            else -> {}
        }
        if (options.route == ScreenshotRoute.WORK_LAPSE) {
            // The player opens with its video ready, with or without the watermark as the user's ads say.
            container.workLapses.exportVideo(DemoData.WORK_LAPSE_ID, watermark = !container.entitlements.entitlements.value.adFree)
        }
        // Screenshot scripts wait for this line (logcat on Android, the app's console on iOS).
        announceDemo(READY_LINE)
    }

    const val READY_LINE = "ChallengorDemo: ready"
}

/** Prints [line] where screenshot scripts can read it right away (logcat, or the app's stdout unbuffered). */
internal expect fun announceDemo(line: String)
