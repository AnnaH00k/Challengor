package tech.hookin.challengor.ui.screens.calendar

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.ui.screens.today.todayUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CalendarStateTest {
    private val clock = FakeClock(LocalDate(2026, 11, 30)) // a Monday
    private val app = testContainer(clock = clock)
    private val anna = assertNotNull(app.auth.register("Anna", "anna@example.com", "secret1"))

    init {
        assertNotNull(
            app.challenges.create(
                ChallengeDraft(
                    title = "Run",
                    topicsInput = "Sport",
                    timing = Timing.Relative(10),
                    tasks = mapOf(null to listOf(TaskDraft("Run 5 km"), TaskDraft("Stretch"))),
                ),
                anna.id,
            ),
        )
        assertNotNull(
            app.challenges.create(
                ChallengeDraft(title = "Read", topicsInput = "Books", timing = Timing.Relative(3), tasks = mapOf(null to listOf(TaskDraft("Read 20 pages")))),
                anna.id,
            ),
        )
        clock.advanceDays(2)
    }

    /** (participation, task, done) of what Today lists on [date]. */
    private fun todayTasks(date: LocalDate) =
        app.store.current.todayUiState(anna.id, clock.today(), date).let { state ->
            state.active.flatMap { list ->
                list.tasks.map { Triple(list.participation.id, it.task.id, it.isComplete) }
            }
        }.toSet()

    private fun calendarTasks(date: LocalDate) =
        app.store.current.calendarTasksOn(anna.id, date, clock.today())
            .map { Triple(it.participation.id, it.dayTask.task.id, it.isComplete) }.toSet()

    @Test
    fun dayTasksAreTheSameAsToday() {
        val week = visibleDays(CalendarMode.WEEK, clock.today())
        for (date in week + clock.today().plus(20, DateTimeUnit.DAY) + clock.today().minus(5, DateTimeUnit.DAY)) {
            assertEquals(todayTasks(date), calendarTasks(date), "tasks on $date")
        }
        val titles = { date: LocalDate -> app.store.current.calendarTasksOn(anna.id, date, clock.today()).map { it.title }.toSet() }
        assertEquals(setOf("Run 5 km", "Stretch", "Read 20 pages"), titles(clock.today()))
        assertEquals(setOf("Run 5 km", "Stretch"), titles(clock.today().plus(3, DateTimeUnit.DAY)), "Read ended after 3 days")
    }

    @Test
    fun eachDayCountsItsDoneTasks() {
        val today = clock.today()
        val run = app.store.current.calendarTasksOn(anna.id, today, today).first { it.title == "Run 5 km" }
        assertTrue(app.challenges.setTaskDone(run.participation.id, run.dayTask.task.id, today, true))

        val state = app.store.current.calendarUiState(anna.id, today, CalendarMode.WEEK, today, TimeZone.UTC)
        assertEquals(TaskCount(done = 1, total = 3), state.taskCountOn(today))
        assertEquals("1/3", state.taskCountOn(today).label)
        assertEquals(TaskCount(done = 0, total = 2), state.taskCountOn(today.plus(3, DateTimeUnit.DAY)))
        // Before anything started there is nothing to count, so no badge.
        assertTrue(state.taskCountOn(LocalDate(2026, 11, 29)).isEmpty, "the Sunday before the week")

        // The month view counts the same way, for every one of its 42 days.
        val month = app.store.current.calendarUiState(anna.id, today, CalendarMode.MONTH, today, TimeZone.UTC)
        assertEquals(42, month.days.size)
        assertEquals(TaskCount(done = 1, total = 3), month.taskCountOn(today))
        assertEquals(state.taskCountOn(today.plus(3, DateTimeUnit.DAY)), month.taskCountOn(today.plus(3, DateTimeUnit.DAY)))

        // Ticking off the rest makes the badge "all done".
        app.store.current.calendarTasksOn(anna.id, today, today).filter { !it.isComplete }.forEach {
            assertTrue(app.challenges.setTaskDone(it.participation.id, it.dayTask.task.id, today, true))
        }
        val done = app.store.current.calendarUiState(anna.id, today, CalendarMode.DAY, today, TimeZone.UTC).taskCountOn(today)
        assertTrue(done.allDone)
        assertEquals("3/3", done.label)
    }

    @Test
    fun onlyTodayAndEarlierDaysCanBeTickedOff() {
        val state = app.store.current
        assertTrue(state.calendarTasksOn(anna.id, clock.today(), clock.today()).all { it.editable })
        assertTrue(state.calendarTasksOn(anna.id, clock.today().minus(1, DateTimeUnit.DAY), clock.today()).all { it.editable })
        assertTrue(state.calendarTasksOn(anna.id, clock.today().plus(1, DateTimeUnit.DAY), clock.today()).none { it.editable })
    }

    @Test
    fun weekAndMonthGridsStartOnMonday() {
        val week = visibleDays(CalendarMode.WEEK, LocalDate(2026, 12, 3))
        assertEquals(LocalDate(2026, 11, 30), week.first())
        assertEquals(7, week.size)
        val month = visibleDays(CalendarMode.MONTH, LocalDate(2026, 12, 17))
        assertEquals(42, month.size)
        assertEquals(LocalDate(2026, 11, 30), month.first())
        assertEquals(LocalDate(2027, 1, 1), shiftAnchor(CalendarMode.MONTH, LocalDate(2026, 12, 31), 1))
    }

    @Test
    fun uiStateHasEventsAndLinkableTasks() {
        val state = app.store.current.calendarUiState(anna.id, clock.today(), CalendarMode.WEEK, clock.today(), TimeZone.UTC)
        assertEquals("November 2026", state.copy(mode = CalendarMode.MONTH, anchor = LocalDate(2026, 11, 5)).title)
        assertEquals("Nov – Dec 2026", state.title)
        assertEquals(setOf("Run 5 km", "Stretch", "Read 20 pages"), state.linkable.map { it.title }.toSet())
        assertEquals(setOf("Run", "Read"), state.linkable.map { it.group }.toSet())
    }
}
