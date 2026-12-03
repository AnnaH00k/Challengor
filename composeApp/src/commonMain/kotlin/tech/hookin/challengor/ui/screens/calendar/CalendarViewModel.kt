package tech.hookin.challengor.ui.screens.calendar

import tech.hookin.challengor.ui.screens.today.tracker.TrackerProject
import tech.hookin.challengor.ui.screens.today.tracker.projectTask
import tech.hookin.challengor.ui.screens.today.tracker.trackerProjectsOn
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import tech.hookin.challengor.data.DemoData
import tech.hookin.challengor.ui.navigation.DemoLaunch
import tech.hookin.challengor.ui.navigation.ScreenshotRoute
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.EventInput
import tech.hookin.challengor.data.entryBillable
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.timeEntryProblem
import tech.hookin.challengor.ui.screens.today.tracker.TrackerTask
import tech.hookin.challengor.ui.screens.today.tracker.trackerTasksOn
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.ui.WhileShown
import tech.hookin.challengor.ui.uiStateOf

class CalendarViewModel(
    private val container: AppContainer,
    private val userId: String,
) : ViewModel() {
    private data class View(val mode: CalendarMode, val anchor: LocalDate)

    // The debug screenshot shows a week with days of tracked time behind it (see DemoData.CALENDAR_DAYS_BACK).
    private val view = MutableStateFlow(
        View(
            CalendarMode.WEEK,
            container.clock.today().let { if (DemoLaunch.route == ScreenshotRoute.CALENDAR) it.minus(DemoData.CALENDAR_DAYS_BACK, DateTimeUnit.DAY) else it },
        ),
    )

    private fun build(state: LocalState, view: View) =
        state.calendarUiState(userId, container.clock.today(), view.mode, view.anchor, TimeZone.currentSystemDefault(), container.clock.nowMillis())

    val uiState = uiStateOf(
        combine(container.store.state, view, ::build),
        build(container.store.current, view.value),
        WhileShown,
    )

    fun nowMillis(): Long = container.clock.nowMillis()

    fun setMode(mode: CalendarMode) {
        view.value = view.value.copy(mode = mode)
    }

    /** One page forward ([steps] > 0) or back. */
    fun shift(steps: Int) {
        val current = view.value
        view.value = current.copy(anchor = shiftAnchor(current.mode, current.anchor, steps))
    }

    fun goToToday() {
        view.value = view.value.copy(anchor = container.clock.today())
    }

    /** Shows [date] in the day view, e.g. after tapping it in the month grid. */
    fun openDay(date: LocalDate) {
        view.value = View(CalendarMode.DAY, date)
    }

    fun create(input: EventInput): CalendarEvent? = container.calendar.create(userId, input)

    fun update(eventId: String, input: EventInput): CalendarEvent? = container.calendar.update(userId, eventId, input)

    fun delete(eventId: String) {
        container.calendar.delete(userId, eventId)
    }

    /** Moves the event's repeat starting at [from] to [to]; a repeating event moves as a whole. `false` if it can't. */
    fun move(eventId: String, from: LocalDateTime, to: LocalDateTime): Boolean =
        container.calendar.move(userId, eventId, from, to) != null

    /**
     * Gives the event's repeat starting at [from] the new times [start] to [end], e.g. after dragging an
     * edge; a repeating event changes as a whole. `false` if it can't.
     */
    fun reschedule(eventId: String, from: LocalDateTime, start: LocalDateTime, end: LocalDateTime): Boolean =
        container.calendar.reschedule(userId, eventId, from, start, end) != null

    /** Copies an event, once, to start at [start]; `false` if it can't. */
    fun duplicate(eventId: String, start: LocalDateTime): Boolean =
        container.calendar.duplicate(userId, eventId, start) != null

    /** Gives an event the colour [colorIndex] (`null` = the default); `false` if it can't. */
    fun setColor(eventId: String, colorIndex: Int?): Boolean =
        container.calendar.setColor(userId, eventId, colorIndex) != null

    /**
     * Moves tracked time to start at [startedAt] and count for [date], keeping its length and task.
     * Returns why it can't move there (it would end in the future, or the day can't be changed), or `null` once moved.
     */
    fun moveEntry(entry: TimeEntry, startedAt: Long, date: LocalDate): String? =
        retime(entry, startedAt, entry.durationMillis, date, refused = "Tracked time can only move to days that can still be changed")

    /**
     * Gives tracked time new times, from [startedAt] for [durationMillis], keeping its day and task, e.g.
     * after dragging an edge. Returns why it can't (it would end in the future, or its day can't be
     * changed any more), or `null` once changed.
     */
    fun resizeEntry(entry: TimeEntry, startedAt: Long, durationMillis: Long): String? =
        retime(entry, startedAt, durationMillis, entry.date, refused = "This tracked time can't be changed any more")

    /** Saves new times of tracked time, keeping its task; why it can't ([refused] if the store says no), or `null`. */
    private fun retime(entry: TimeEntry, startedAt: Long, durationMillis: Long, date: LocalDate, refused: String): String? {
        timeEntryProblem(startedAt, durationMillis, nowMillis())?.let { return it }
        val saved = container.challenges.updateTimeEntry(
            userId = userId,
            entryId = entry.id,
            startedAt = startedAt,
            durationMillis = durationMillis,
            date = date,
        )
        return if (saved == null) refused else null
    }

    /** Ticks a task off (or logs its full amount, for measurable ones), like the button in a notification. */
    fun setTaskDone(task: CalendarTask, done: Boolean) {
        val t = task.dayTask.task
        if (t.isMeasurable) {
            container.challenges.logAmount(task.participation.id, t.id, task.date, if (done) task.dayTask.dueAmount else 0)
        } else {
            container.challenges.setTaskDone(task.participation.id, t.id, task.date, done)
        }
    }

    /** The tasks a tracked entry of [date] can be assigned to, as in the tracker. */
    fun tasksOn(date: LocalDate): List<TrackerTask> =
        container.store.current.trackerTasksOn(userId, date, container.clock.today())

    /** The projects an entry of [date] can be put in by its description. */
    fun projectsOn(date: LocalDate): List<TrackerProject> =
        container.store.current.trackerProjectsOn(userId, date, container.clock.today())

    /** The project's task for [description], made if needed. */
    fun projectTask(project: TrackerProject, description: String): TrackerTask? = container.projectTask(project, description)

    /** Why these times can't be saved, or `null`. */
    fun problemWith(startedAt: Long, durationMillis: Long): String? =
        if (durationMillis == 0L) "The end must be after the start" else timeEntryProblem(startedAt, durationMillis, nowMillis())

    /** Saves a tracked entry changed in the calendar; `false` if it couldn't be saved. */
    fun updateEntry(entryId: String, task: TrackerTask?, description: String, date: LocalDate, startedAt: Long, durationMillis: Long): Boolean =
        container.challenges.updateTimeEntry(
            userId = userId,
            entryId = entryId,
            startedAt = startedAt,
            durationMillis = durationMillis,
            taskTemplateId = task?.taskId,
            participationId = task?.participationId,
            date = date,
            unassign = task == null,
            description = description,
        ) != null

    fun deleteEntry(entryId: String) {
        container.challenges.deleteTimeEntry(entryId)
    }

    /** Whether an entry is billed; `null` hides the switch (its project isn't billed). */
    fun entryBillable(entryId: String): Boolean? = container.store.current.entryBillable(entryId)

    fun setEntryBillable(entryId: String, billable: Boolean) {
        container.challenges.setEntryBillable(userId, entryId, billable)
    }

    fun stopTimer() {
        container.challenges.stopTimer(userId)
    }

    /** Starts tracking time for a linked task; `false` if that day can't be edited. */
    fun startTimer(link: TaskLink, date: LocalDate): Boolean =
        container.challenges.startTimer(link.participationId, link.taskTemplateId, date)
}
