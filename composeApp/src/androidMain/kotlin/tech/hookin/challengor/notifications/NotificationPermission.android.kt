package tech.hookin.challengor.notifications

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect

@Composable
actual fun rememberNotificationPermission(): NotificationPermission {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(AndroidNotifications.canPost(context)) }
    var pendingResult by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        pendingResult?.invoke(ok)
        pendingResult = null
    }
    // The user may change it in the system settings meanwhile.
    LifecycleResumeEffect(Unit) {
        granted = AndroidNotifications.canPost(context)
        onPauseOrDispose { }
    }
    return remember(granted) {
        object : NotificationPermission {
            override val supported = true
            override val granted = granted

            override fun request(onResult: (Boolean) -> Unit) {
                if (granted) return onResult(true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    if (!prefs.getBoolean(KEY_ASKED, false)) {
                        prefs.edit().putBoolean(KEY_ASKED, true).apply()
                        pendingResult = onResult
                        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        return
                    }
                }
                // Asked before (Android only asks twice) or turned off in the settings: open them instead.
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
                onResult(false)
            }
        }
    }
}

private const val PREFS = "notification_index"
private const val KEY_ASKED = "permission_asked"
