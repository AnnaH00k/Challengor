@file:OptIn(ExperimentalCoroutinesApi::class)

package tech.hookin.challengor.ui.screens.calendar

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.tasksOf
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.model.Timing
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Dropping tracked time somewhere else in the calendar. */
class CalendarViewModelTest {
    private val clock = FakeClock(LocalDate(2026, 12, 3))
    private val app = testContainer(clock = clock)
    private val anna = assertNotNull(app.auth.register("Anna", "anna@example.com", "secret1"))
    private val challenge = assertNotNull(
        app.challenges.create(
            ChallengeDraft(
                title = "Write",
                topicsInput = "writing",
                timing = Timing.Relative(10),
                tasks = mapOf(null to listOf(TaskDraft("Journal", measured = true, timed = true, target = "10"))),
            ),
            anna.id,
        ),
    )
    private val participation = assertNotNull(app.store.current.activeParticipation(challenge.id, anna.id))
    private val journal = app.store.current.tasksOf(challenge.id).single()

    private fun minutes(n: Long) = n * 60_000L
    private val dayStart = clock.today().toEpochDays() * 86_400_000L
    private lateinit var viewModel: CalendarViewModel

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        // It's 12:00.
        clock.advanceMillis(minutes(12 * 60))
        viewModel = CalendarViewModel(app, anna.id)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** 25 minutes tracked from 09:00 today. */
    private fun trackedThisMorning(): TimeEntry = assertNotNull(
        app.challenges.addManualEntry(anna.id, participation.id, journal.id, clock.today(), dayStart + minutes(9 * 60), minutes(25)),
    )

    private fun stored(entry: TimeEntry) = app.store.current.timeEntries.single { it.id == entry.id }

    @Test
    fun droppingTrackedTimeMovesItAndKeepsItsLength() {
        val entry = trackedThisMorning()

        assertNull(viewModel.moveEntry(entry, dayStart + minutes(10 * 60 + 30), clock.today()))

        val moved = stored(entry)
        assertEquals(dayStart + minutes(10 * 60 + 30), moved.startedAt)
        assertEquals(minutes(25), moved.durationMillis)
        assertEquals(journal.id, moved.taskTemplateId, "it still counts for its task")
    }

    @Test
    fun droppingTrackedTimeIntoTheFutureIsRefused() {
        val entry = trackedThisMorning()

        val problem = viewModel.moveEntry(entry, dayStart + minutes(15 * 60), clock.today())

        assertEquals("The end can't be in the future", problem)
        assertEquals(entry.startedAt, stored(entry).startedAt, "it stays where it was")
    }

    @Test
    fun resizingTrackedTimeChangesItsTimes() {
        val entry = trackedThisMorning()

        // The bottom edge dragged to 10:00, then the top edge to 08:30.
        assertNull(viewModel.resizeEntry(entry, entry.startedAt, minutes(60)))
        assertNull(viewModel.resizeEntry(stored(entry), dayStart + minutes(8 * 60 + 30), minutes(90)))

        val resized = stored(entry)
        assertEquals(dayStart + minutes(8 * 60 + 30), resized.startedAt)
        assertEquals(minutes(90), resized.durationMillis)
        assertEquals(journal.id, resized.taskTemplateId, "it still counts for its task")
    }

    @Test
    fun resizingTrackedTimeIntoTheFutureIsRefused() {
        val entry = trackedThisMorning()

        // Its end dragged to 13:00, an hour from now.
        val problem = viewModel.resizeEntry(entry, entry.startedAt, minutes(4 * 60))

        assertEquals("The end can't be in the future", problem)
        assertEquals(minutes(25), stored(entry).durationMillis, "it keeps its length")
    }

    @Test
    fun droppingTrackedTimeBeforeTheChallengeIsRefused() {
        val entry = trackedThisMorning()
        val dayBefore = clock.today().minus(1, DateTimeUnit.DAY)

        val problem = viewModel.moveEntry(entry, dayStart - minutes(15 * 60), dayBefore)

        assertNotNull(problem, "the challenge started today")
        assertEquals(entry.date, stored(entry).date)
    }
}
