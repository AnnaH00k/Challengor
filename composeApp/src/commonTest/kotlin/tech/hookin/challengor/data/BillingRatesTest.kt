package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.Earnings
import tech.hookin.challengor.domain.StatsPeriod
import tech.hookin.challengor.ui.screens.stats.BillableFilter
import tech.hookin.challengor.ui.screens.stats.StatsSelection
import tech.hookin.challengor.ui.screens.stats.timeStatsUiState
import tech.hookin.challengor.model.HourlyRate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Hourly rates of a project, raises and billing single entries. */
class BillingRatesTest {
    private val clock = FakeClock(LocalDate(2026, 1, 1))
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val bob = assertNotNull(container.auth.register("Bob", "bob@example.com", "secret1"))
    private val repo = container.challenges
    private val state get() = container.store.current

    private val project = assertNotNull(repo.createProject(anna.id, "Bäder Aachen"))
    private val participation get() = assertNotNull(state.activeParticipation(project.id, anna.id))
    private val raiseDay = LocalDate(2026, 3, 1)

    @Test
    fun aRaiseKeepsTheOldRateForEarlierTime() {
        assertTrue(repo.setRate(anna.id, project.id, 1700, from = null))
        assertTrue(participation.billable)
        repo.setRate(anna.id, project.id, 1900, from = raiseDay)
        assertEquals(listOf(HourlyRate(null, 1700), HourlyRate(raiseDay, 1900)), participation.rates)
        assertEquals(1700, Earnings.rateOn(participation.rates, LocalDate(2026, 2, 28)))
        assertEquals(1900, Earnings.rateOn(participation.rates, raiseDay))

        repo.removeRate(anna.id, project.id, raiseDay)
        assertEquals(listOf(HourlyRate(null, 1700)), participation.rates)

        repo.setRate(anna.id, project.id, 2000, from = raiseDay, replaceAll = true)
        assertEquals(listOf(HourlyRate(null, 2000)), participation.rates)
        assertFalse(repo.setRate(anna.id, project.id, -1, from = null))
    }

    @Test
    fun switchingBillingOffKeepsTheRates() {
        repo.setRate(anna.id, project.id, 1700, from = null)
        repo.setBillable(anna.id, project.id, false)
        assertFalse(participation.billable)
        assertEquals(listOf(HourlyRate(null, 1700)), participation.rates)
    }

    @Test
    fun reportsShowEarningsAtTheRateOfEachDay() {
        repo.setRate(anna.id, project.id, 1700, from = null)
        repo.setRate(anna.id, project.id, 1900, from = raiseDay)
        clock.date = LocalDate(2026, 3, 31)
        val pools = assertNotNull(repo.taskForDescription(participation.id, "Pools"))
        val hour = 3_600_000L
        // Two hours before the raise, one after, and one hour switched off.
        repo.addManualEntry(anna.id, participation.id, pools, LocalDate(2026, 2, 27), 0, 2 * hour)
        repo.addManualEntry(anna.id, participation.id, pools, LocalDate(2026, 3, 2), 0, hour)
        val free = assertNotNull(repo.addManualEntry(anna.id, participation.id, pools, LocalDate(2026, 3, 3), 0, hour))
        repo.setEntryBillable(anna.id, free.id, false)
        // Time without a project is never billed.
        repo.addManualEntry(anna.id, null, null, LocalDate(2026, 3, 4), 0, hour, description = "Emails")

        val range = StatsSelection.Custom(DateWindow(LocalDate(2026, 2, 1), LocalDate(2026, 3, 31)))
        fun report(filter: BillableFilter) =
            state.timeStatsUiState(anna.id, null, range, clock.today(), clock.nowMillis(), filter)

        val all = report(BillableFilter.ALL)
        assertTrue(all.hasBilling)
        assertEquals(5 * hour, all.stats.total)
        assertEquals(2 * 1700L + 1900L, all.earnedCents)
        assertEquals(2 * 1700L + 1900L, all.earnedByGroup[project.id])

        val billable = report(BillableFilter.BILLABLE)
        assertEquals(3 * hour, billable.stats.total)
        assertEquals(2 * 1700L + 1900L, billable.earnedCents)

        val notBillable = report(BillableFilter.NOT_BILLABLE)
        assertEquals(2 * hour, notBillable.stats.total)
        assertNull(notBillable.earnedCents)

        // Only March: just the hour after the raise.
        val march = state.timeStatsUiState(
            anna.id, project.id, StatsSelection.Period(StatsPeriod.MONTH, raiseDay), clock.today(), clock.nowMillis(), BillableFilter.BILLABLE,
        )
        assertEquals(1900L, march.earnedCents)
        assertEquals(1900L, march.earnedByGroup[pools])
    }

    @Test
    fun aSingleEntryCanBeSwitchedOff() {
        repo.setRate(anna.id, project.id, 1700, from = null)
        val taskId = assertNotNull(repo.taskForDescription(participation.id, "Pools"))
        val entry = assertNotNull(
            repo.addManualEntry(anna.id, participation.id, taskId, clock.today(), startedAt = 0, durationMillis = 3_600_000L),
        )
        assertEquals(1700, Earnings.earnedCents(entry, participation))

        assertTrue(repo.setEntryBillable(anna.id, entry.id, false))
        val off = state.timeEntries.single { it.id == entry.id }
        assertEquals(false, off.billable)
        assertEquals(0, Earnings.earnedCents(off, participation))

        // Back on, it follows the project again.
        repo.setEntryBillable(anna.id, entry.id, true)
        assertNull(state.timeEntries.single { it.id == entry.id }.billable)
        assertFalse(repo.setEntryBillable(bob.id, entry.id, false))
    }
}
