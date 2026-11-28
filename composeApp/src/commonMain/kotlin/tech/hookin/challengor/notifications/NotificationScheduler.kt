package tech.hookin.challengor.notifications

import androidx.compose.runtime.Composable

/** Shows the planned notifications on one platform. */
interface NotificationScheduler {
    /** How many days ahead [NotificationCenter] plans; 0 where there are no notifications. */
    val daysAhead: Int

    /**
     * Makes the system's scheduled notifications match [plan]: adds new ones, replaces changed ones
     * and removes the ones no longer planned. Entries already due are shown right away.
     */
    fun sync(plan: List<PlannedNotification>)
}

/** For platforms without notifications (desktop, web) and for tests. */
object NoNotifications : NotificationScheduler {
    override val daysAhead = 0
    override fun sync(plan: List<PlannedNotification>) = Unit
}

expect fun provideNotificationScheduler(): NotificationScheduler

/** Whether the app may show notifications, and a way to ask. */
interface NotificationPermission {
    /** `false` where the platform has no notifications at all. */
    val supported: Boolean
    val granted: Boolean

    /** Shows the system prompt (or the settings, if the user said no before). */
    fun request(onResult: (granted: Boolean) -> Unit = {})
}

@Composable
expect fun rememberNotificationPermission(): NotificationPermission
