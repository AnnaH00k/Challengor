@file:OptIn(ExperimentalCoroutinesApi::class)

package tech.hookin.challengor.ui.screens.stats

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.RangePreset
import tech.hookin.challengor.domain.StatsPeriod
import tech.hookin.challengor.model.TimeEntry
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

/** Period selection and the billable filter of the time statistics, seen through the ViewModel's state. */
class TimeStatsViewModelTest {
    private val hour = 3_600_000L
    private val clock = FakeClock(LocalDate(2026, 11, 1))
    private val app = testContainer(clock = clock)
    private val anna = assertNotNull(app.auth.register("Anna", "anna@example.com", "secret1"))
    private val bob = assertNotNull(app.auth.register("Bob", "bob@example.com", "secret1"))
    private val project = assertNotNull(app.challenges.createProject(anna.id, "Client"))
    private val participation = assertNotNull(app.store.current.activeParticipation(project.id, anna.id))
    private val design = assertNotNull(app.challenges.taskForDescription(participation.id, "Design"))

    // Thursday, 3 December 2026; the week runs from Monday 30 November.
    private val today = LocalDate(2026, 12, 3)
    private val monday = LocalDate(2026, 11, 30)

    private lateinit var viewModel: TimeStatsViewModel
    private lateinit var collecting: Job
    /**
     * The state once it meets [condition]. The ViewModel works updates out on a background dispatcher,
     * so a change shows up shortly after the action, not within it.
     */
    private fun awaitState(condition: (TimeStatsUiState) -> Boolean): TimeStatsUiState = runBlocking {
        withTimeoutOrNull(5_000) { viewModel.uiState.first(condition) }
    } ?: fail("The state never got there; last: ${viewModel.uiState.value}")

    private fun awaitRange(range: DateWindow) = awaitState { it.stats.range == range }

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        clock.date = today
        clock.advanceMillis(12 * hour)
        viewModel = TimeStatsViewModel(app, anna.id, challengeId = null)
        // The state is only kept up to date while someone watches it, like the screen does.
        collecting = CoroutineScope(Dispatchers.Main).launch { viewModel.uiState.collect {} }
    }

    @AfterTest
    fun tearDown() {
        collecting.cancel()
        Dispatchers.resetMain()
    }

    private fun track(date: LocalDate, hours: Long, userId: String = anna.id): TimeEntry {
        val start = date.toEpochDays() * 86_400_000L + 9 * hour
        return if (userId == anna.id) {
            assertNotNull(app.challenges.addManualEntry(anna.id, participation.id, design, date, start, hours * hour))
        } else {
            assertNotNull(app.challenges.addManualEntry(userId, null, null, date, start, hours * hour, description = "Own"))
        }
    }

    /** 1 h in last month, 2 h on Monday, 3 h today; Bob's hour never counts for Anna. */
    private fun trackSomeTime(): List<TimeEntry> = listOf(
        track(LocalDate(2026, 11, 20), 1),
        track(monday, 2),
        track(today, 3),
    ).also { track(today, 1, userId = bob.id) }

    @Test
    fun opensOnTheCurrentWeekAndOnlyCountsItsDays() {
        trackSomeTime()

        val state = awaitState { it.stats.total == 5 * hour }
        assertTrue(state.isAllChallenges)
        assertEquals(StatsPeriod.WEEK, state.stats.period)
        assertEquals(DateWindow(monday, LocalDate(2026, 12, 6)), state.stats.range)
        assertEquals(listOf(project.id), state.stats.groups.map { it.id }, "Bob's time isn't Anna's")
    }

    @Test
    fun switchingThePeriodChangesRangeAndTotal() {
        trackSomeTime()

        viewModel.setPeriod(StatsPeriod.DAY)
        assertEquals(3 * hour, awaitRange(DateWindow(today, today)).stats.total)

        viewModel.setPeriod(StatsPeriod.MONTH)
        val december = awaitRange(DateWindow(LocalDate(2026, 12, 1), LocalDate(2026, 12, 31)))
        assertEquals(3 * hour, december.stats.total, "Monday was still November")

        viewModel.setPeriod(StatsPeriod.YEAR)
        assertEquals(6 * hour, awaitState { it.stats.period == StatsPeriod.YEAR }.stats.total)
    }

    @Test
    fun shiftingMovesByWholePeriodsAndTodayComesBack() {
        trackSomeTime()

        viewModel.shift(-1)
        assertEquals(0L, awaitRange(DateWindow(LocalDate(2026, 11, 23), LocalDate(2026, 11, 29))).stats.total)

        viewModel.shift(-1)
        val weekOfThe20th = awaitRange(DateWindow(LocalDate(2026, 11, 16), LocalDate(2026, 11, 22)))
        assertEquals(1 * hour, weekOfThe20th.stats.total)

        viewModel.goToToday()
        assertEquals(5 * hour, awaitRange(DateWindow(monday, LocalDate(2026, 12, 6))).stats.total)
    }

    @Test
    fun aCustomRangeShiftsByItsOwnLengthAndKeepsItWhenGoingToToday() {
        trackSomeTime()
        viewModel.setCustomRange(DateWindow(LocalDate(2026, 11, 19), LocalDate(2026, 11, 21)))
        val custom = awaitRange(DateWindow(LocalDate(2026, 11, 19), LocalDate(2026, 11, 21)))
        assertNull(custom.stats.period)
        assertEquals(1 * hour, custom.stats.total)

        viewModel.shift(1)
        assertEquals(0L, awaitRange(DateWindow(LocalDate(2026, 11, 22), LocalDate(2026, 11, 24))).stats.total)

        viewModel.goToToday()
        assertEquals(3 * hour, awaitRange(DateWindow(LocalDate(2026, 12, 1), today)).stats.total)
    }

    @Test
    fun aPeriodPickedAfterACustomRangeStartsFromTheRange() {
        viewModel.setCustomRange(DateWindow(LocalDate(2026, 11, 10), LocalDate(2026, 11, 12)))
        viewModel.setPeriod(StatsPeriod.WEEK)
        awaitRange(DateWindow(LocalDate(2026, 11, 9), LocalDate(2026, 11, 15)))

        // A range that contains today opens today's period instead.
        viewModel.setCustomRange(DateWindow(LocalDate(2026, 11, 20), LocalDate(2026, 12, 10)))
        viewModel.setPeriod(StatsPeriod.DAY)
        assertEquals(StatsPeriod.DAY, awaitRange(DateWindow(today, today)).stats.period)
    }

    @Test
    fun allTimeStartsOnTheFirstTrackedDay() {
        trackSomeTime()

        viewModel.applyPreset(RangePreset.ALL_TIME)

        assertEquals(6 * hour, awaitRange(DateWindow(LocalDate(2026, 11, 20), today)).stats.total)
    }

    @Test
    fun withoutBillingThereAreNoEarnings() {
        trackSomeTime()

        val state = awaitState { it.stats.total == 5 * hour }
        assertFalse(state.hasBilling)
        assertNull(state.earnedCents)
        assertTrue(state.earnedByGroup.isEmpty())
        assertTrue(state.billableEntryIds.isEmpty())
    }

    @Test
    fun theBillableFilterChangesTotalsAndEarnings() {
        app.challenges.setRate(anna.id, project.id, 6000, from = null)
        val (_, mondayEntry, todayEntry) = trackSomeTime()
        assertTrue(app.challenges.setEntryBillable(anna.id, mondayEntry.id, false))
        // Time without a project is never billed.
        app.challenges.addManualEntry(anna.id, null, null, today, today.toEpochDays() * 86_400_000L, hour, description = "Emails")

        val all = awaitState { it.stats.total == 6 * hour && it.earnedCents == 3 * 6000L }
        assertTrue(all.hasBilling)
        assertEquals(mapOf(project.id to 3 * 6000L), all.earnedByGroup)
        assertEquals(setOf(todayEntry.id), all.billableEntryIds)

        viewModel.setBillableFilter(BillableFilter.BILLABLE)
        val billable = awaitState { it.billableFilter == BillableFilter.BILLABLE }
        assertEquals(3 * hour, billable.stats.total)
        assertEquals(3 * 6000L, billable.earnedCents)

        viewModel.setBillableFilter(BillableFilter.NOT_BILLABLE)
        val notBillable = awaitState { it.billableFilter == BillableFilter.NOT_BILLABLE }
        assertEquals(3 * hour, notBillable.stats.total, "Monday's 2 h and the hour of e-mails")
        assertNull(notBillable.earnedCents)
        assertTrue(notBillable.hasBilling, "the filter stays on offer while it hides all billable time")
    }

    @Test
    fun billingAnEntryFromTheStatsUpdatesTheEarnings() {
        app.challenges.setRate(anna.id, project.id, 6000, from = null)
        val (_, mondayEntry, _) = trackSomeTime()
        awaitState { it.earnedCents == 5 * 6000L }

        viewModel.setEntryBillable(mondayEntry.id, false)
        val off = awaitState { it.earnedCents == 3 * 6000L }
        assertFalse(mondayEntry.id in off.billableEntryIds)

        viewModel.setEntryBillable(mondayEntry.id, true)
        awaitState { it.earnedCents == 5 * 6000L }
    }

    @Test
    fun deletingAnEntryFromTheStatsRemovesItsTime() {
        val (_, mondayEntry, todayEntry) = trackSomeTime()
        assertTrue(mondayEntry.id in awaitState { it.stats.total == 5 * hour }.deletableEntryIds)

        viewModel.deleteEntry(mondayEntry.id)

        val after = awaitState { it.stats.total == 3 * hour }
        assertEquals(listOf(todayEntry.id), after.stats.entries.map { it.id })
    }
}
