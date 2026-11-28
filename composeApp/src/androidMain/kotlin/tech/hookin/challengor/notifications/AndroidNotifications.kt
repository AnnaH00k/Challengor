package tech.hookin.challengor.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import tech.hookin.challengor.MainActivity
import tech.hookin.challengor.R
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.AppJson
import tech.hookin.challengor.data.appContext

actual fun provideNotificationScheduler(): NotificationScheduler = AndroidNotificationScheduler(appContext())

/** Channels, building and showing notifications. */
internal object AndroidNotifications {
    const val CHANNEL_REMINDERS = "reminders"
    const val CHANNEL_COUNTDOWN = "countdown"
    const val CHANNEL_FOCUS = "focus"
    const val CHANNEL_WORKLAPSE = "worklapse"

    /** Extra on the [MainActivity] intent: open the Today tab. */
    const val EXTRA_OPEN_TODAY = "open_today"

    const val EXTRA_SLOT = "slot"
    const val EXTRA_ACTION = "action"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_REMINDERS, "Reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
                    description = "Good-morning overview and the reminders you set for your challenges"
                },
                NotificationChannel(CHANNEL_COUNTDOWN, "End of day countdown", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Counts down to midnight while tasks are still open"
                },
                NotificationChannel(CHANNEL_FOCUS, "Focus mode", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows the running focus timer"
                },
                NotificationChannel(CHANNEL_WORKLAPSE, "Work timelapse", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows that the camera is recording a work timelapse, with Pause and Stop"
                },
            ),
        )
    }

    fun notificationId(id: String): Int = id.hashCode()

    fun canPost(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                )

    fun openTodayIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_OPEN_TODAY, true)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    @SuppressLint("MissingPermission") // checked in canPost
    fun show(context: Context, notification: PlannedNotification, alert: Boolean) {
        if (!canPost(context)) return
        val countdown = notification.slot.kind == NotificationKind.COUNTDOWN
        val builder = NotificationCompat.Builder(context, if (countdown) CHANNEL_COUNTDOWN else CHANNEL_REMINDERS)
            .setSmallIcon(R.drawable.ic_stat_challengor)
            .setContentTitle(notification.title)
            .setContentText(notification.text)
            .setStyle(
                NotificationCompat.InboxStyle()
                    .setSummaryText(notification.text)
                    .also { style -> notification.lines.forEach { style.addLine(it) } },
            )
            .setContentIntent(openTodayIntent(context))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setOnlyAlertOnce(!alert)
            .setAutoCancel(!countdown)
        notification.countdownToMillis?.let { midnight ->
            builder
                .setOngoing(true)
                .setUsesChronometer(true)
                .setChronometerCountDown(true)
                .setWhen(midnight)
                .setShowWhen(true)
                .setTimeoutAfter((midnight - System.currentTimeMillis()).coerceAtLeast(1))
                .setRequestPromotedOngoing(true) // Android 16 "Live Update" chip, where allowed
        }
        notification.actions.forEachIndexed { index, action ->
            builder.addAction(0, action.label, actionIntent(context, notification.slot, action, index))
        }
        NotificationManagerCompat.from(context).notify(notificationId(notification.id), builder.build())
    }

    fun cancel(context: Context, id: String) {
        NotificationManagerCompat.from(context).cancel(notificationId(id))
    }

    private fun actionIntent(context: Context, slot: NotificationSlot, action: NotificationAction, index: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            notificationId(slot.id) + index + 1,
            Intent(context, NotificationActionReceiver::class.java)
                // Unique data, so the buttons of different notifications don't replace each other.
                .setData("challengor-action://${slot.id}/$index".toUri())
                .putExtra(EXTRA_SLOT, AppJson.encodeToString(NotificationSlot.serializer(), slot))
                .putExtra(EXTRA_ACTION, AppJson.encodeToString(NotificationAction.serializer(), action)),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun slotOf(intent: Intent): NotificationSlot? = intent.getStringExtra(EXTRA_SLOT)
        ?.let { runCatching { AppJson.decodeFromString(NotificationSlot.serializer(), it) }.getOrNull() }

    fun actionOf(intent: Intent): NotificationAction? = intent.getStringExtra(EXTRA_ACTION)
        ?.let { runCatching { AppJson.decodeFromString(NotificationAction.serializer(), it) }.getOrNull() }
}

/**
 * Schedules each planned notification as an inexact alarm (no exact-alarm permission needed) and
 * builds its content only when the alarm goes off. Remembers what it scheduled, so entries that
 * dropped out of the plan are cancelled.
 */
internal class AndroidNotificationScheduler(private val context: Context) : NotificationScheduler {
    override val daysAhead = 2

    private val index = context.getSharedPreferences("notification_index", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)

    @Synchronized
    override fun sync(plan: List<PlannedNotification>) {
        val now = System.currentTimeMillis()
        val (due, later) = plan.partition { it.fireAtMillis <= now }

        val scheduledBefore = index.getStringSet(KEY_SCHEDULED, emptySet()).orEmpty()
        val scheduledNow = later.map { it.id }.toSet()
        (scheduledBefore - scheduledNow).forEach { alarms.cancel(alarmIntent(it, slot = null)) }
        later.forEach { alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, it.fireAtMillis, alarmIntent(it.id, it.slot)) }

        // Only countdowns are planned while already due; keep the shown one current, remove finished ones.
        val shownBefore = index.getStringSet(KEY_SHOWN_COUNTDOWNS, emptySet()).orEmpty()
        val shownNow = due.map { it.id }.toSet()
        (shownBefore - shownNow).forEach { AndroidNotifications.cancel(context, it) }
        due.forEach { AndroidNotifications.show(context, it, alert = it.id !in shownBefore) }

        index.edit()
            .putStringSet(KEY_SCHEDULED, scheduledNow)
            .putStringSet(KEY_SHOWN_COUNTDOWNS, shownNow)
            .apply()
    }

    /** Equal for the same [id] whatever the extras, so it can also cancel. */
    private fun alarmIntent(id: String, slot: NotificationSlot?): PendingIntent = PendingIntent.getBroadcast(
        context,
        AndroidNotifications.notificationId(id),
        Intent(context, NotificationAlarmReceiver::class.java)
            .setData("challengor-alarm://$id".toUri())
            .apply { if (slot != null) putExtra(AndroidNotifications.EXTRA_SLOT, AppJson.encodeToString(NotificationSlot.serializer(), slot)) },
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private companion object {
        const val KEY_SCHEDULED = "scheduled"
        const val KEY_SHOWN_COUNTDOWNS = "shown_countdowns"
    }
}

/** A planned notification is due: shows it with what is open right now, then plans the next ones. */
class NotificationAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val center = AppContainer.shared.notifications
        AndroidNotifications.slotOf(intent)?.let(center::current)?.let { AndroidNotifications.show(context, it, alert = true) }
        center.syncNow()
    }
}

/** A button in a notification: does it, then updates or removes that notification. */
class NotificationActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val slot = AndroidNotifications.slotOf(intent) ?: return
        val action = AndroidNotifications.actionOf(intent) ?: return
        val center = AppContainer.shared.notifications
        center.handle(action)
        val updated = center.current(slot)
        if (updated == null) AndroidNotifications.cancel(context, slot.id) else AndroidNotifications.show(context, updated, alert = false)
        center.syncNow()
    }
}

/** Alarms are gone after a reboot and wrong after a time zone change: plan again. */
class NotificationRescheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        AppContainer.shared.notifications.syncNow()
    }
}
