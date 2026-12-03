package tech.hookin.challengor.ui.screens.calendar

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import tech.hookin.challengor.data.CalendarRepository
import tech.hookin.challengor.data.EventInput
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.ui.screens.today.todayUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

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

        val state = app.store.current.calendarUiState(anna.id, today, CalendarMode.WEEK, today, TimeZone.UTC, clock.nowMillis())
        assertEquals(TaskCount(done = 1, total = 3), state.taskCountOn(today))
        assertEquals("1/3", state.taskCountOn(today).label)
        assertEquals(TaskCount(done = 0, total = 2), state.taskCountOn(today.plus(3, DateTimeUnit.DAY)))
        // Before anything started there is nothing to count, so no badge.
        assertTrue(state.taskCountOn(LocalDate(2026, 11, 29)).isEmpty, "the Sunday before the week")

        // The month view counts the same way, for every one of its 42 days.
        val month = app.store.current.calendarUiState(anna.id, today, CalendarMode.MONTH, today, TimeZone.UTC, clock.nowMillis())
        assertEquals(42, month.days.size)
        assertEquals(TaskCount(done = 1, total = 3), month.taskCountOn(today))
        assertEquals(state.taskCountOn(today.plus(3, DateTimeUnit.DAY)), month.taskCountOn(today.plus(3, DateTimeUnit.DAY)))

        // Ticking off the rest makes the badge "all done".
        app.store.current.calendarTasksOn(anna.id, today, today).filter { !it.isComplete }.forEach {
            assertTrue(app.challenges.setTaskDone(it.participation.id, it.dayTask.task.id, today, true))
        }
        val done = app.store.current.calendarUiState(anna.id, today, CalendarMode.DAY, today, TimeZone.UTC, clock.nowMillis()).taskCountOn(today)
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
        val state = app.store.current.calendarUiState(anna.id, clock.today(), CalendarMode.WEEK, clock.today(), TimeZone.UTC, clock.nowMillis())
        assertEquals("November 2026", state.copy(mode = CalendarMode.MONTH, anchor = LocalDate(2026, 11, 5)).title)
        assertEquals("Nov – Dec 2026", state.title)
        assertEquals(setOf("Run 5 km", "Stretch", "Read 20 pages"), state.linkable.map { it.title }.toSet())
        assertEquals(setOf("Run", "Read"), state.linkable.map { it.group }.toSet())
    }

    private val hour = 3_600_000L

    @Test
    fun trackedTimeShowsInTheCalendar() {
        val today = clock.today()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val midnight = today.toEpochDays() * 24 * hour
        clock.advanceMillis(20 * hour) // 20:00 UTC
        val run = app.store.current.calendarTasksOn(anna.id, today, today).first { it.title == "Run 5 km" }

        val morning = assertNotNull(
            app.challenges.addManualEntry(anna.id, run.participation.id, run.dayTask.task.id, today, midnight + 9 * hour, 90 * 60_000L),
        )
        // Late on the day before, past midnight, without a challenge.
        val overnight = assertNotNull(
            app.challenges.addManualEntry(anna.id, null, null, yesterday, midnight - hour / 2, hour, "Emails"),
        )
        val gone = assertNotNull(app.challenges.addManualEntry(anna.id, null, null, today, midnight + 12 * hour, hour, "Lunch"))
        assertTrue(app.challenges.deleteTimeEntry(gone.id))
        assertTrue(app.challenges.startTimer(run.participation.id, run.dayTask.task.id, today))
        clock.advanceMillis(hour / 2)

        val state = app.store.current.calendarUiState(anna.id, today, CalendarMode.WEEK, today, TimeZone.UTC, clock.nowMillis())
        val onToday = state.trackedOn(today)
        assertEquals(listOf(overnight.id, morning.id, "running"), onToday.map { it.entry.id })

        val block = onToday.first { it.entry.id == morning.id }
        assertEquals("Run 5 km", block.title)
        assertEquals("Run", block.challengeTitle)
        assertEquals(midnight + 9 * hour, block.startMillis)
        assertEquals(midnight + 10 * hour + hour / 2, block.endMillis(clock.nowMillis()))
        assertTrue(block.editable)

        val emails = state.trackedOn(yesterday).single()
        assertEquals("Emails", emails.title)
        assertEquals(null, emails.colorIndex, "time without a challenge has no challenge colour")

        val running = onToday.single { it.running }
        assertTrue(running.endMillis(clock.nowMillis() + hour) > running.startMillis + hour / 2, "the running timer grows")

        // Totals count by the day an entry belongs to, like the statistics.
        assertEquals(hour, state.trackedMillisOn(yesterday))
        assertEquals(90 * 60_000L + running.entry.durationMillis, state.trackedMillisOn(today))
    }

    @Test
    fun trackedTimeHasTheChallengeColour() {
        val today = clock.today()
        clock.advanceMillis(20 * hour)
        val run = app.store.current.calendarTasksOn(anna.id, today, today).first { it.title == "Run 5 km" }
        val midnight = today.toEpochDays() * 24 * hour
        assertNotNull(app.challenges.addManualEntry(anna.id, run.participation.id, run.dayTask.task.id, today, midnight + 9 * hour, hour))
        app.challenges.setColor(anna.id, run.challenge.id, 7)
        val state = app.store.current.calendarUiState(anna.id, today, CalendarMode.DAY, today, TimeZone.UTC, clock.nowMillis())
        assertEquals(7, state.trackedOn(today).single().colorIndex)
    }

    @Test
    fun anEventLinkedToATaskKnowsItsChallengeColour() {
        val today = clock.today()
        val run = app.store.current.calendarTasksOn(anna.id, today, today).first { it.title == "Run 5 km" }
        app.challenges.setColor(anna.id, run.challenge.id, 7)
        val custom = 0xFF112233.toInt()
        val calendar = CalendarRepository(app.store, clock) { TimeZone.UTC }
        val link = TaskLink(run.participation.id, run.dayTask.task.id)
        val linked = assertNotNull(calendar.create(anna.id, EventInput(title = "Run", date = today, startTime = LocalTime(9, 0), link = link)))
        val painted = assertNotNull(
            calendar.create(anna.id, EventInput(title = "Painted", date = today, startTime = LocalTime(11, 0), endTime = LocalTime(12, 0), link = link, colorIndex = custom)),
        )

        val state = app.store.current.calendarUiState(anna.id, today, CalendarMode.DAY, today, TimeZone.UTC, clock.nowMillis())
        assertEquals(7, state.colorOfLink(linked.link), "without its own colour it follows the task's challenge")
        assertEquals(null, state.colorOfLink(null))
        assertEquals(custom, assertNotNull(app.store.current.calendarEvents.find { it.id == painted.id }).colorIndex, "a freely picked colour is kept")
    }

    @Test
    fun typedInMinutesGetNoSlotButCount() {
        val today = clock.today()
        clock.advanceMillis(20 * hour)
        val run = app.store.current.calendarTasksOn(anna.id, today, today).first { it.title == "Run 5 km" }
        assertTrue(app.challenges.addManualMinutes(run.participation.id, run.dayTask.task.id, today, 30))
        val typed = app.store.current.timeEntries.single()
        assertTrue(typed.untimed)

        fun state() = app.store.current.calendarUiState(anna.id, today, CalendarMode.WEEK, today, TimeZone.UTC, clock.nowMillis())
        assertTrue(state().trackedOn(today).isEmpty(), "no time of day, so no block")
        assertEquals(30 * 60_000L, state().trackedMillisOn(today), "still counted for the day")

        // Only reassigning it keeps it without a time of day.
        val midnight = today.toEpochDays() * 24 * hour
        clock.advanceMillis(hour)
        val same = assertNotNull(
            app.challenges.updateTimeEntry(
                userId = anna.id, entryId = typed.id, startedAt = typed.startedAt, durationMillis = typed.durationMillis, description = "Intervals",
            ),
        )
        assertTrue(same.untimed)

        // Giving it a real start and end puts it into the calendar.
        val timed = assertNotNull(
            app.challenges.updateTimeEntry(userId = anna.id, entryId = typed.id, startedAt = midnight + 7 * hour, durationMillis = 30 * 60_000L),
        )
        assertTrue(timed.hasTimeOfDay)
        assertEquals(listOf(typed.id), state().trackedOn(today).map { it.entry.id })
    }

    @Test
    fun trackedTimeOfTheLinkedTaskCoversThePlannedEvent() {
        val today = clock.today()
        val midnight = today.toEpochDays() * 24 * hour
        val minute = 60_000L
        val tasks = app.store.current.calendarTasksOn(anna.id, today, today)
        val run = tasks.first { it.title == "Run 5 km" }
        val stretch = tasks.first { it.title == "Stretch" }
        // Running is planned 09:00–10:00.
        val calendar = CalendarRepository(app.store, clock) { TimeZone.UTC }
        assertNotNull(calendar.scheduleTask(anna.id, run.participation.id, run.dayTask.task.id, today, LocalTime(9, 0), 60.minutes))
        clock.advanceMillis(9 * hour + 30 * minute) // 09:30
        // 09:00–09:15 running, 09:15–09:30 stretching, and running again from 09:30 with the timer.
        assertNotNull(app.challenges.addManualEntry(anna.id, run.participation.id, run.dayTask.task.id, today, midnight + 9 * hour, 15 * minute))
        assertNotNull(app.challenges.addManualEntry(anna.id, stretch.participation.id, stretch.dayTask.task.id, today, midnight + 9 * hour + 15 * minute, 15 * minute))
        assertTrue(app.challenges.startTimer(run.participation.id, run.dayTask.task.id, today))
        clock.advanceMillis(15 * minute) // 09:45

        val state = app.store.current.calendarUiState(anna.id, today, CalendarMode.DAY, today, TimeZone.UTC, clock.nowMillis())
        val planned = state.occurrencesOn(today).single()

        val now = assertNotNull(state.coverageOf(planned, clock.nowMillis()))
        assertEquals(0.5, now.share, 1e-3, "stretching doesn't count, the running timer counts up to now")
        assertEquals(2, now.spans.size)
        val later = assertNotNull(state.coverageOf(planned, clock.nowMillis() + 15 * minute))
        assertEquals(0.75, later.share, 1e-3, "the timer keeps filling the event")
        assertFalse(later.hit, "not yet 80 %")
    }

    @Test
    fun eventsWithoutATaskHaveNoCoverage() {
        val today = clock.today()
        val calendar = CalendarRepository(app.store, clock) { TimeZone.UTC }
        assertNotNull(calendar.create(anna.id, EventInput(title = "Dentist", date = today)))
        val state = app.store.current.calendarUiState(anna.id, today, CalendarMode.DAY, today, TimeZone.UTC, clock.nowMillis())
        assertNull(state.coverageOf(state.occurrencesOn(today).single(), clock.nowMillis()))
    }
}
