package tech.hookin.challengor.notifications

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatus
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusNotDetermined
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import tech.hookin.challengor.data.AppContainer

@Composable
actual fun rememberNotificationPermission(): NotificationPermission {
    var status by remember { mutableStateOf<UNAuthorizationStatus?>(null) }
    val center = UNUserNotificationCenter.currentNotificationCenter()
    LifecycleResumeEffect(Unit) {
        center.getNotificationSettingsWithCompletionHandler { settings ->
            dispatch_async(dispatch_get_main_queue()) { status = settings?.authorizationStatus }
        }
        onPauseOrDispose { }
    }
    return remember(status) {
        object : NotificationPermission {
            override val supported = true
            override val granted = status == UNAuthorizationStatusAuthorized ||
                status == UNAuthorizationStatusProvisional ||
                status == UNAuthorizationStatusEphemeral

            override fun request(onResult: (Boolean) -> Unit) {
                if (granted) return onResult(true)
                if (status == UNAuthorizationStatusNotDetermined || status == null) {
                    center.requestAuthorizationWithOptions(
                        UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge,
                    ) { ok, _ ->
                        dispatch_async(dispatch_get_main_queue()) {
                            status = if (ok) UNAuthorizationStatusAuthorized else status
                            if (ok) AppContainer.shared.notifications.syncNow()
                            onResult(ok)
                        }
                    }
                } else {
                    // Said no before: iOS doesn't ask twice, only the settings can change it.
                    NSURL.URLWithString(UIApplicationOpenSettingsURLString)?.let {
                        UIApplication.sharedApplication.openURL(it, options = emptyMap<Any?, Any>(), completionHandler = null)
                    }
                    onResult(false)
                }
            }
        }
    }
}
