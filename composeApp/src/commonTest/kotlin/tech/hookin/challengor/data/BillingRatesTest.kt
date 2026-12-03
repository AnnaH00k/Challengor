package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.Earnings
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
