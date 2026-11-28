package tech.hookin.challengor.notifications

import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.AppJson

/**
 * What the end-of-day Live Activity shows. Plain types and parallel lists only, so Swift can read it
 * directly. The Live Activity shows one task at a time and switches between them itself.
 *
 * @property day The date it belongs to (`2026-11-28`); one Live Activity per day.
 * @property taskKeys One per open task (at most [MAX_LIVE_TASKS]); the other task lists run parallel to it.
 * @property taskProgress E.g. "12/30 min"; empty for checkbox tasks.
 * @property taskDonePayloads Handed back to [handleLiveActivityAction] to tick the task off; empty for timed tasks.
 * @property taskTimerPayloads Handed back to start or stop the task's timer; empty for untimed tasks.
 * @property taskRunningSinceMillis When the task's timer started, `0` if it isn't running.
 * @property moreTasks Open tasks beyond [taskKeys].
 */
class LiveCountdown(
    val day: String,
    val startAtMillis: Long,
    val endAtMillis: Long,
    val title: String,
    /** E.g. "3 tasks left before midnight."; the alert text when a scheduled activity starts. */
    val text: String,
    val taskKeys: List<String>,
    /** For the note and photo links. */
    val taskParticipations: List<String>,
    val taskTitles: List<String>,
    val taskChallenges: List<String>,
    val taskProgress: List<String>,
    val taskDonePayloads: List<String>,
    val taskTimerPayloads: List<String>,
    val taskRunningSinceMillis: List<Long>,
    /** Whether the note button shows, per task. */
    val taskNotesEnabled: List<Boolean>,
    /** Whether the camera button shows, per task. */
    val taskPhotosEnabled: List<Boolean>,
    val moreTasks: Int,
)

/** Keeps the Live Activity's data well under iOS's 4 KB limit. */
const val MAX_LIVE_TASKS = 8

/**
 * Implemented in Swift (`LiveActivities.swift`): ActivityKit has no Objective-C API Kotlin could call.
 * Calls may come from any thread.
 */
interface LiveActivityBridge {
    /**
     * Starts, schedules or updates the Live Activity for [countdown] and ends those of other days.
     * Returns `false` if there is none now and none could be started (turned off, app in the background
     * on iOS before 26): the countdown then comes as an ordinary notification.
     */
    fun show(countdown: LiveCountdown): Boolean

    /** Ends every countdown Live Activity, e.g. once everything is done. */
    fun endAll()
}

internal fun PlannedNotification.toLiveCountdown(): LiveCountdown {
    val shown = openTasks.take(MAX_LIVE_TASKS)
    fun NotificationAction?.payload() = this?.let { AppJson.encodeToString(NotificationAction.serializer(), it) } ?: ""
    return LiveCountdown(
        day = slot.date.toString(),
        startAtMillis = fireAtMillis,
        endAtMillis = countdownToMillis ?: fireAtMillis,
        title = title,
        text = text,
        taskKeys = shown.map { it.key },
        taskParticipations = shown.map { it.participationId },
        taskTitles = shown.map { it.title },
        taskChallenges = shown.map { it.challenge },
        taskProgress = shown.map { it.progress ?: "" },
        taskDonePayloads = shown.map { it.done.payload() },
        taskTimerPayloads = shown.map { it.timer.payload() },
        taskRunningSinceMillis = shown.map { it.runningSince ?: 0L },
        taskNotesEnabled = shown.map { it.notesEnabled },
        taskPhotosEnabled = shown.map { it.photosEnabled },
        moreTasks = openTasks.size - shown.size,
    )
}

/**
 * Runs a button tapped in the Live Activity. Called by the Swift App Intent, which iOS runs in the
 * app's process (starting it in the background if needed). Unknown payloads are ignored.
 */
fun handleLiveActivityAction(payload: String) {
    val action = runCatching { AppJson.decodeFromString(NotificationAction.serializer(), payload) }.getOrNull() ?: return
    val notifications = AppContainer.shared.notifications
    notifications.handle(action)
    notifications.syncNow()
}
