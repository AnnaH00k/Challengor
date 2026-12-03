package tech.hookin.challengor.ui.screens.overview

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.StatsGroup
import tech.hookin.challengor.domain.StatsPeriod
import tech.hookin.challengor.domain.TimeStats
import tech.hookin.challengor.ui.screens.stats.TimeStatsUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReportSummaryTest {
    private val monday = LocalDate(2026, 11, 30)

    private fun group(id: String, millis: Long) = StatsGroup(id, "Challenge $id", millis, colorIndex = 0, share = 0f)

    private fun state(
        groups: List<StatsGroup> = emptyList(),
        hasBilling: Boolean = false,
        earnedCents: Long? = null,
        running: Boolean = false,
    ) = TimeStatsUiState(
        today = monday,
        challengeId = null,
        title = "All challenges",
        stats = TimeStats(
            period = StatsPeriod.WEEK,
            range = DateWindow(monday, LocalDate(2026, 12, 6)),
            total = groups.sumOf { it.millis },
            bars = emptyList(),
            groups = groups,
            entries = emptyList(),
        ),
        isRunning = running,
        hasBilling = hasBilling,
        earnedCents = earnedCents,
    )

    @Test
    fun emptyWeek() {
        val summary = reportSummary(state())
        assertEquals(0L, summary.totalMillis)
        assertFalse(summary.hasTime)
        assertNull(summary.earnedCents)
        assertTrue(summary.topGroups.isEmpty())
    }

    @Test
    fun weekHoursAndTopThreeChallenges() {
        val groups = listOf(group("a", 4_000_000), group("b", 3_000_000), group("c", 2_000_000), group("d", 1_000_000))
        val summary = reportSummary(state(groups, running = true))
        assertEquals(10_000_000L, summary.totalMillis)
        assertTrue(summary.hasTime)
        assertTrue(summary.includesRunningTimer)
        assertEquals(listOf("a", "b", "c"), summary.topGroups.map { it.id })
    }

    @Test
    fun earningsOnlyWhenBillable() {
        val groups = listOf(group("a", 3_600_000))
        assertEquals(4_500L, reportSummary(state(groups, hasBilling = true, earnedCents = 4_500)).earnedCents)
        assertNull(reportSummary(state(groups, hasBilling = true, earnedCents = null)).earnedCents)
        assertNull(reportSummary(state(groups, hasBilling = false, earnedCents = 4_500)).earnedCents)
    }
}
