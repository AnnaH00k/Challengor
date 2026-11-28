package tech.hookin.challengor.notifications

import kotlinx.serialization.Serializable

/**
 * Device-wide notification choices. Per-challenge reminders live on the participation
 * (see `ReminderSettings`).
 *
 * @property morningEnabled A "good morning" overview of the day's tasks, on by default.
 * @property morningMinute When the overview comes, in minutes after midnight.
 * @property countdownEnabled A notification counting down to midnight while tasks are still open.
 * @property countdownMinute When the countdown starts, in minutes after midnight; it always ends at midnight.
 */
@Serializable
data class NotificationSettings(
    val morningEnabled: Boolean = true,
    val morningMinute: Int = 8 * 60,
    val countdownEnabled: Boolean = true,
    val countdownMinute: Int = DEFAULT_COUNTDOWN_MINUTE,
) {
    fun normalized(): NotificationSettings = copy(
        morningMinute = morningMinute.coerceIn(0, 24 * 60 - 1),
        countdownMinute = countdownMinute.coerceIn(EARLIEST_COUNTDOWN_MINUTE, LATEST_COUNTDOWN_MINUTE),
    )

    companion object {
        const val DEFAULT_COUNTDOWN_MINUTE = 22 * 60

        /** Noon: a countdown over half a day would just be noise. */
        const val EARLIEST_COUNTDOWN_MINUTE = 12 * 60

        /** 23:45: a quarter of an hour is the shortest countdown worth showing. */
        const val LATEST_COUNTDOWN_MINUTE = 23 * 60 + 45
    }
}
