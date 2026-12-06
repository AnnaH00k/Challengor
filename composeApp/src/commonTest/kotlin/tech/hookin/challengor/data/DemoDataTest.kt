package tech.hookin.challengor.data

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.minus
import tech.hookin.challengor.domain.Earnings
import tech.hookin.challengor.ui.screens.today.todayUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime

class DemoDataTest {
    private val zone = TimeZone.UTC
    private val today = LocalDate(2026, 12, 4)

    @OptIn(ExperimentalTime::class)
    private val now = today.atStartOfDayIn(zone).toEpochMilliseconds() + 15 * 3_600_000L

    private fun build() = DemoData.build(today, zone, now)

    @Test
    fun firstTodayCardsHaveOnlyCheckboxTasks() {
        val state = build().state
        val open = state.todayUiState(DemoData.USER_ID, today, today).open
        assertTrue(open.size > 3)
        assertEquals(listOf("Morning routine", "Study before scrolling", "Evening wind-down"), open.take(3).map { it.challenge.title })
        for (card in open.take(3)) {
            assertTrue(card.tasks.isNotEmpty())
            assertTrue(card.tasks.all { !it.task.isMeasurable && !it.task.timed }, card.challenge.title)
            assertFalse(card.challenge.notesEnabled, card.challenge.title)
            assertFalse(card.challenge.photosEnabled, card.challenge.title)
        }
        // Timed challenges come after them.
        assertTrue(open.drop(3).any { card -> card.tasks.any { it.task.timed } })
    }

    @Test
    fun startupWorkIsBilledWithTheRaise() {
        val state = build().state
        val work = assertNotNull(state.participations.find { it.id == DemoData.WORK_RUN_ID })
        assertTrue(work.billable)
        assertEquals(2, work.rates.size)
        assertEquals(DemoData.STUDENT_RATE_CENTS, Earnings.rateOn(work.rates, LocalDate(2023, 3, 1)))
        val promotion = DemoData.promotionDay(today)
        assertEquals(LocalDate(2025, 6, 1), promotion)
        val entries = state.timeEntries.filter { it.participationId == work.id }
        val late = entries.first { it.date > promotion }
        assertEquals(DemoData.JUNIOR_RATE_CENTS, Earnings.rateOn(work.rates, late.date))
        assertEquals(Earnings.cents(late.durationMillis, 2_700), Earnings.earnedCents(late, work))
        // About 10 hours a week as a working student, about 20 after the promotion.
        val studentWeeks = entries.filter { it.date in LocalDate(2023, 3, 1)..LocalDate(2024, 2, 28) }.sumOf { it.durationMillis } / 3_600_000.0 / 52
        val juniorWeeks = entries.filter { it.date in LocalDate(2025, 9, 1)..LocalDate(2026, 8, 31) }.sumOf { it.durationMillis } / 3_600_000.0 / 52
        assertTrue(studentWeeks in 7.0..11.0, "student: $studentWeeks h/week")
        assertTrue(juniorWeeks in 15.0..21.0, "junior: $juniorWeeks h/week")
    }

    @Test
    fun historyGoesBackFourYears() {
        val state = build().state
        val charlotte = assertNotNull(state.accounts.find { it.id == DemoData.USER_ID })
        assertEquals("Charlotte", charlotte.name)
        assertEquals(LocalDate(2022, 10, 1), DemoData.historyStart(today))
        val first = state.timeEntries.filter { it.userId == DemoData.USER_ID }.minOf { it.date }
        assertTrue(first <= today.minus(DatePeriod(years = 4)), "first entry $first")
        assertTrue(first >= LocalDate(2022, 10, 1))
    }

    @Test
    fun theSameDayGivesTheSameData() {
        val a = build()
        val b = build()
        assertEquals(a.state, b.state)
        assertEquals(a.photos, b.photos)
    }

    @Test
    fun screenshotHelpersPointAtRealTasks() {
        val result = build()
        val state = result.state
        assertNotNull(state.challenge(DemoData.JOURNEY_CHALLENGE_ID))
        assertTrue(result.photos.count { it.participationId == DemoData.JOURNEY_RUN_ID } >= 2)
        assertTrue(state.tasksOf(DemoData.PORTFOLIO_ID).any { it.id == DemoData.PORTFOLIO_TASK_ID && it.timed })
        assertTrue(state.tasksOf(DemoData.WORK_ID).any { it.id == DemoData.WORK_TASK_ID })
        assertEquals(1, state.workTimelapses.size)
        val running = DemoData.withRunningWorkTimer(state, today, now, 26).runningTimers.single()
        assertEquals(DemoData.WORK_RUN_ID, running.participationId)
        assertTrue(DemoData.withoutRunningTimer(DemoData.withRunningPortfolioTimer(state, today, now, 14), now).runningTimers.none { it.userId == DemoData.USER_ID })
    }
}
