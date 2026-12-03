package tech.hookin.challengor.domain

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.model.HourlyRate
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.TimeEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EarningsTest {
    private val hour = 3_600_000L
    private val raiseDay = LocalDate(2026, 11, 15)

    private val rates = listOf(HourlyRate(null, 1700), HourlyRate(raiseDay, 1900))

    private fun participation(billable: Boolean = true, rates: List<HourlyRate> = this.rates) = Participation(
        id = "p1", challengeId = "c1", userId = "u1",
        startDate = LocalDate(2026, 1, 1), endDate = LocalDate(2026, 12, 31),
        joinedAt = 0, updatedAt = 0, billable = billable, rates = rates,
    )

    private fun entry(date: LocalDate, millis: Long = hour, billable: Boolean? = null) =
        TimeEntry("e", "p1", "t1", date, startedAt = 0, durationMillis = millis, updatedAt = 0, billable = billable)

    @Test
    fun aRaiseOnlyCountsFromItsDayOn() {
        assertEquals(1700, Earnings.rateOn(rates, LocalDate(2026, 11, 14)))
        assertEquals(1900, Earnings.rateOn(rates, raiseDay))
        assertEquals(1900, Earnings.rateOn(rates, LocalDate(2027, 3, 1)))
        val month = (1..30).map { entry(LocalDate(2026, 11, it)) }
        // 14 days at 17 €, 16 days at 19 €.
        assertEquals(14 * 1700L + 16 * 1900L, month.sumOf { Earnings.earnedCents(it, participation()) })
    }

    @Test
    fun noRateBeforeTheFirstOneStarts() {
        val later = listOf(HourlyRate(raiseDay, 1900))
        assertNull(Earnings.rateOn(later, LocalDate(2026, 11, 1)))
        assertEquals(0, Earnings.earnedCents(entry(LocalDate(2026, 11, 1)), participation(rates = later)))
    }

    @Test
    fun entriesFollowTheirChallengeUnlessSwitched() {
        val day = LocalDate(2026, 11, 20)
        assertTrue(Earnings.isBillable(entry(day), participation()))
        assertFalse(Earnings.isBillable(entry(day, billable = false), participation()))
        assertFalse(Earnings.isBillable(entry(day), participation(billable = false)))
        assertTrue(Earnings.isBillable(entry(day, billable = true), participation(billable = false)))
        assertFalse(Earnings.isBillable(entry(day, billable = true), null))
        assertEquals(0, Earnings.earnedCents(entry(day, billable = false), participation()))
    }

    @Test
    fun roundsToTheNearestCent() {
        // 20 minutes at 17 € = 5,666… €
        assertEquals(567, Earnings.cents(20 * 60_000L, 1700))
        assertEquals(850, Earnings.cents(hour / 2, 1700))
    }

    @Test
    fun savingRates() {
        val raised = Earnings.withRate(listOf(HourlyRate(null, 1700)), 1900, raiseDay)
        assertEquals(rates, raised)
        // Same start day replaces, all-time replaces the whole history.
        assertEquals(listOf(HourlyRate(null, 1700), HourlyRate(raiseDay, 2000)), Earnings.withRate(raised, 2000, raiseDay))
        assertEquals(listOf(HourlyRate(null, 2000)), Earnings.withRate(raised, 2000, raiseDay, replaceAll = true))
        assertEquals(listOf(HourlyRate(null, 1700)), Earnings.withoutRate(raised, raiseDay))
    }
}
