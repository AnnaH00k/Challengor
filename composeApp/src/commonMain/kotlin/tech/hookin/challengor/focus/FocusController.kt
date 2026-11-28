package tech.hookin.challengor.focus

import androidx.compose.runtime.Composable

/**
 * What the device can do to keep the user focused while the focus screen is open.
 * Each platform does what it may: Android silences notifications and can pin the screen;
 * iOS only keeps the screen on, since apps can't switch on a Focus or lock the user in.
 */
interface FocusController {
    /** The app can switch on Do Not Disturb itself (after the user allowed it once). */
    val canSilence: Boolean

    /** Silencing is possible on this platform but needs the user's permission first. */
    val silenceNeedsAccess: Boolean

    /** Opens the system screen where the user allows the app to change Do Not Disturb. */
    fun requestSilenceAccess()

    /** The screen can be pinned, so other apps can't be opened until the user unpins it. */
    val canPin: Boolean

    /**
     * Starts focusing: keeps the screen on and hides the system bars; with [silence], turns on
     * Do Not Disturb (alarms still ring); with [pin], pins the screen (the system asks to confirm).
     * [title] and [endsAtMillis] (or `null` when over target) go into the ongoing notification.
     */
    fun enter(title: String, startedAtMillis: Long, silence: Boolean, pin: Boolean)

    /** Undoes everything [enter] did. Safe to call more than once. */
    fun exit()

    /** Shown on the focus screen when the platform can't silence the phone itself. */
    val manualHint: String?
}

@Composable
expect fun rememberFocusController(): FocusController

/** For platforms without anything to switch: keeps nothing on and says nothing. */
object NoFocusController : FocusController {
    override val canSilence = false
    override val silenceNeedsAccess = false
    override fun requestSilenceAccess() = Unit
    override val canPin = false
    override fun enter(title: String, startedAtMillis: Long, silence: Boolean, pin: Boolean) = Unit
    override fun exit() = Unit
    override val manualHint: String? = null
}
