package tech.hookin.challengor.focus

import android.app.Activity
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.provider.Settings
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import tech.hookin.challengor.R
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.notifications.AndroidNotifications

@Composable
actual fun rememberFocusController(): FocusController {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    // Re-checked when the user comes back from the Do Not Disturb settings.
    var resumes by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) resumes++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    return remember(activity, resumes) { AndroidFocusController(context.applicationContext, activity) }
}

private class AndroidFocusController(private val context: Context, private val activity: Activity?) : FocusController {
    private val notifications = context.getSystemService(NotificationManager::class.java)

    override val canSilence: Boolean get() = notifications.isNotificationPolicyAccessGranted
    override val silenceNeedsAccess: Boolean get() = !canSilence

    override fun requestSilenceAccess() {
        val intent = Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)
        (activity ?: context).startActivity(if (activity == null) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) else intent)
    }

    override val canPin: Boolean get() = activity != null
    override val manualHint: String? = null

    override fun enter(title: String, startedAtMillis: Long, silence: Boolean, pin: Boolean) {
        activity?.window?.let { window ->
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        if (silence && canSilence) DoNotDisturb.turnOn(context)
        if (pin) runCatching { activity?.startLockTask() }
        FocusNotification.show(context, title, startedAtMillis)
    }

    override fun exit() {
        activity?.window?.let { window ->
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
        }
        // Throws if the screen wasn't pinned; nothing to undo then.
        runCatching { activity?.stopLockTask() }
        DoNotDisturb.restore(context)
        FocusNotification.cancel(context)
    }
}

/**
 * Turns Do Not Disturb on for focusing (alarms still ring) and back to what it was. The previous
 * setting is saved first, so it is restored even if the app is killed while focusing: then on the
 * next start (see `ChallengorApp`).
 */
internal object DoNotDisturb {
    private const val PREFS = "focus"
    private const val KEY_PREVIOUS = "previous_interruption_filter"

    fun turnOn(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.isNotificationPolicyAccessGranted) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // Keep the user's own setting from before the first focus, not our own.
        if (!prefs.contains(KEY_PREVIOUS)) prefs.edit().putInt(KEY_PREVIOUS, manager.currentInterruptionFilter).apply()
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
    }

    fun restore(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_PREVIOUS)) return
        val previous = prefs.getInt(KEY_PREVIOUS, NotificationManager.INTERRUPTION_FILTER_ALL)
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.isNotificationPolicyAccessGranted) {
            manager.setInterruptionFilter(
                if (previous == NotificationManager.INTERRUPTION_FILTER_UNKNOWN) NotificationManager.INTERRUPTION_FILTER_ALL else previous,
            )
        }
        prefs.edit().remove(KEY_PREVIOUS).apply()
    }
}

/** "Focusing on …" with a running clock and a Stop button, while the focus screen is open. */
private object FocusNotification {
    private const val ID = 7_301

    fun show(context: Context, title: String, startedAtMillis: Long) {
        if (!AndroidNotifications.canPost(context)) return
        val stop = PendingIntent.getBroadcast(
            context,
            ID,
            Intent(context, FocusStopReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, AndroidNotifications.CHANNEL_FOCUS)
            .setSmallIcon(R.drawable.ic_stat_challengor)
            .setContentTitle("Focusing")
            .setContentText(title)
            .setUsesChronometer(true)
            .setWhen(startedAtMillis)
            .setShowWhen(true)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(AndroidNotifications.openTodayIntent(context))
            .addAction(0, "Stop", stop)
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(ID, notification)
    }

    fun cancel(context: Context) = NotificationManagerCompat.from(context).cancel(ID)
}

/** The notification's Stop button: saves the time, ends the silence. The screen follows on return. */
class FocusStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = AppContainer.shared
        container.store.current.currentUserId?.let { container.challenges.stopTimer(it) }
        DoNotDisturb.restore(context)
        FocusNotification.cancel(context)
    }
}

/** Called at app start: undoes a focus that was cut short by the app being killed. */
fun restoreFocusLeftovers(context: Context) {
    DoNotDisturb.restore(context)
    FocusNotification.cancel(context)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
