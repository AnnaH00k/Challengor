package tech.hookin.challengor.focus

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import platform.UIKit.UIApplication

@Composable
actual fun rememberFocusController(): FocusController = remember { IosFocusController }

/**
 * iOS lets no app switch on a Focus or keep the user inside it (that takes Screen Time entitlements),
 * so focus mode keeps the screen awake and tells the user how to do the rest themselves.
 */
private object IosFocusController : FocusController {
    override val canSilence = false
    override val silenceNeedsAccess = false
    override fun requestSilenceAccess() = Unit
    override val canPin = false

    override val manualHint =
        "To silence notifications, turn on a Focus in Control Center. " +
            "To stay in the app, use Guided Access (Settings › Accessibility), then triple-click the side button."

    override fun enter(title: String, startedAtMillis: Long, silence: Boolean, pin: Boolean) {
        UIApplication.sharedApplication.idleTimerDisabled = true
    }

    override fun exit() {
        UIApplication.sharedApplication.idleTimerDisabled = false
    }
}
