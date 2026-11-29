package tech.hookin.challengor.ui.screens.today.tracker

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.timeEntryProblem
import tech.hookin.challengor.ui.uiStateOf

/**
 * The Today tab's tracker mode, Clockify-style: one timer for any task of today (challenge or
 * everyday task), the week's total and the entries by day, which can be continued, edited or deleted.
 * The running time is ticked by the screen (see [now]), so the state only changes with the data.
 */
class TrackerViewModel(
    private val container: AppContainer,
    private val userId: String,
) : ViewModel() {
    private val dayLimit = MutableStateFlow(TRACKER_DAYS_PAGE)

    val uiState = uiStateOf(
        combine(container.store.state, dayLimit) { state, limit -> state.trackerUiState(userId, container.clock.today(), limit) },
        container.store.current.trackerUiState(userId, container.clock.today(), dayLimit.value),
    )

    fun now(): Long = container.clock.nowMillis()

    /** Starts the timer for [task] on today; stops any other running timer first. */
    fun start(task: TrackerTask): Boolean =
        container.challenges.startTimer(task.participationId, task.taskId, container.clock.today())

    /** Starts today's task titled [title], or a new everyday task with that title. */
    fun startByTitle(title: String): Boolean = container.startTrackingByTitle(userId, title) != null

    fun stop() {
        container.challenges.stopTimer(userId)
    }

    /** Starts the entry's task again, for today. */
    fun continueEntry(entry: TrackerEntry): Boolean = start(entry.task)

    fun deleteEntry(entryId: String) {
        container.challenges.deleteTimeEntry(entryId)
    }

    /** The tasks an entry of [date] can be assigned to. */
    fun tasksOn(date: LocalDate): List<TrackerTask> =
        container.store.current.trackerTasksOn(userId, date, container.clock.today())

    /** Why these times can't be saved, or `null`. */
    fun problemWith(startedAt: Long, durationMillis: Long): String? =
        if (durationMillis == 0L) "The end must be after the start" else timeEntryProblem(startedAt, durationMillis, now())

    /** Saves the changed entry; `false` if it couldn't be saved. */
    fun updateEntry(entryId: String, task: TrackerTask, date: LocalDate, startedAt: Long, durationMillis: Long): Boolean =
        container.challenges.updateTimeEntry(
            userId = userId,
            entryId = entryId,
            startedAt = startedAt,
            durationMillis = durationMillis,
            taskTemplateId = task.taskId,
            participationId = task.participationId,
            date = date,
        ) != null

    fun addManualEntry(task: TrackerTask, date: LocalDate, startedAt: Long, durationMillis: Long): Boolean =
        container.challenges.addManualEntry(userId, task.participationId, task.taskId, date, startedAt, durationMillis) != null

    fun showOlder() = dayLimit.update { it + TRACKER_DAYS_PAGE }
}
