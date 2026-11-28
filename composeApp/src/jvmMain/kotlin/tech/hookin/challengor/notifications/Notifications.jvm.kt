package tech.hookin.challengor.notifications

import androidx.compose.runtime.Composable

actual fun provideNotificationScheduler(): NotificationScheduler = NoNotifications

private object Unsupported : NotificationPermission {
    override val supported = false
    override val granted = false
    override fun request(onResult: (Boolean) -> Unit) = onResult(false)
}

@Composable
actual fun rememberNotificationPermission(): NotificationPermission = Unsupported
