package tech.hookin.challengor.ui.screens.calendar

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.ui.screens.today.todayUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
        assertNotNull(app.personalTasks.addTask(anna.id, "Read"))
        assertNotNull(app.personalTasks.addTask(anna.id, "Gym", Recurrence.Weekdays(setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY))))
        assertNotNull(app.personalTasks.addTask(anna.id, "Call mum", Recurrence.TimesPerWeek(1)))
        clock.advanceDays(2)
    }

    /** (participation, task, done) of what Today lists on [date]. */
    private fun todayTasks(date: LocalDate) =
        app.store.current.todayUiState(anna.id, clock.today(), date).let { state ->
            (state.active + listOfNotNull(state.personal)).flatMap { list ->
                list.tasks.map { Triple(list.participation.id, it.task.id, it.isComplete) }
            }
        }.toSet()

    private fun calendarTasks(date: LocalDate) =
        app.store.current.calendarTasksOn(anna.id, date, clock.today())
            .map { Triple(it.participation.id, it.dayTask.task.id, it.isComplete) }.toSet()

    @Test
    fun allDayStripListsTheSameTasksAsToday() {
        val week = visibleDays(CalendarMode.WEEK, clock.today())
        // Tick one off, so a times-per-week task drops out later in the week.
        val call = app.store.current.calendarTasksOn(anna.id, clock.today(), clock.today()).first { it.title == "Call mum" }
        assertTrue(app.challenges.setTaskDone(call.participation.id, call.dayTask.task.id, clock.today(), true))

        for (date in week + clock.today().plus(20, DateTimeUnit.DAY) + clock.today().minus(5, DateTimeUnit.DAY)) {
            assertEquals(todayTasks(date), calendarTasks(date), "tasks on $date")
        }
        val titles = { date: LocalDate -> app.store.current.calendarTasksOn(anna.id, date, clock.today()).map { it.title }.toSet() }
        assertEquals(setOf("Run 5 km", "Stretch", "Read", "Gym"), titles(LocalDate(2026, 12, 3)), "Call mum was done this week already")
        assertFalse("Gym" in titles(LocalDate(2026, 12, 2)), "Tue and Thu only")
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
        assertEquals(setOf("Run 5 km", "Stretch", "Read", "Gym", "Call mum"), state.linkable.map { it.title }.toSet())
        assertEquals("Everyday", state.linkable.first().group)
    }
}
