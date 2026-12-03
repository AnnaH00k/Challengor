package tech.hookin.challengor.ui.screens.overview

import tech.hookin.challengor.domain.StatsGroup
import tech.hookin.challengor.ui.screens.stats.TimeStatsUiState

/** The few numbers the dashboard's report card shows. */
data class ReportSummary(
    /** Tracked in the shown range (this week on the dashboard), the running timer included. */
    val totalMillis: Long,
    /** Earned with billable time in the range, in cents; `null` when none of it is billable. */
    val earnedCents: Long?,
    val includesRunningTimer: Boolean,
    /** The challenges with the most time, at most [REPORT_TOP_GROUPS]. */
    val topGroups: List<StatsGroup>,
) {
    val hasTime: Boolean get() = totalMillis > 0
}

/** How many challenges the report card names. */
const val REPORT_TOP_GROUPS = 3

/** Sums up time statistics for the dashboard's report card. */
fun reportSummary(state: TimeStatsUiState): ReportSummary = ReportSummary(
    totalMillis = state.stats.total.coerceAtLeast(0),
    earnedCents = state.earnedCents?.takeIf { state.hasBilling },
    includesRunningTimer = state.isRunning,
    topGroups = state.stats.groups.filter { it.millis > 0 }.take(REPORT_TOP_GROUPS),
)
