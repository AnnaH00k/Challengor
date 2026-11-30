package tech.hookin.challengor.ui.screens.calendar

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.EventInput
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.ui.WhileShown
import tech.hookin.challengor.ui.uiStateOf

class CalendarViewModel(
    private val container: AppContainer,
    private val userId: String,
) : ViewModel() {
    private data class View(val mode: CalendarMode, val anchor: LocalDate)

    private val view = MutableStateFlow(View(CalendarMode.WEEK, container.clock.today()))

    private fun build(state: LocalState, view: View) =
        state.calendarUiState(userId, container.clock.today(), view.mode, view.anchor, TimeZone.currentSystemDefault())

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

    /** Ticks a task off (or logs its full amount, for measurable ones), like the button in a notification. */
    fun setTaskDone(task: CalendarTask, done: Boolean) {
        val t = task.dayTask.task
        if (t.isMeasurable) {
            container.challenges.logAmount(task.participation.id, t.id, task.date, if (done) task.dayTask.dueAmount else 0)
        } else {
            container.challenges.setTaskDone(task.participation.id, t.id, task.date, done)
        }
    }

    /** Starts tracking time for a linked task; `false` if that day can't be edited. */
    fun startTimer(link: TaskLink, date: LocalDate): Boolean =
        container.challenges.startTimer(link.participationId, link.taskTemplateId, date)
}
