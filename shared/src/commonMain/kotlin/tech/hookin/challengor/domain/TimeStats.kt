package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import tech.hookin.challengor.model.TimeEntry

/** How much time a statistics page covers. */
enum class StatsPeriod { DAY, WEEK, MONTH, YEAR }

/** The day, week (Monday to Sunday), calendar month or year that contains [anchor]. */
fun StatsPeriod.rangeContaining(anchor: LocalDate): DateWindow = when (this) {
    StatsPeriod.DAY -> DateWindow(anchor, anchor)
    StatsPeriod.WEEK -> {
        val monday = anchor.minus(anchor.dayOfWeek.ordinal - DayOfWeek.MONDAY.ordinal, DateTimeUnit.DAY)
        DateWindow(monday, monday.plus(6, DateTimeUnit.DAY))
    }
    StatsPeriod.MONTH -> monthWindow(anchor.year, anchor.month.ordinal + 1)
    StatsPeriod.YEAR -> DateWindow(LocalDate(anchor.year, 1, 1), LocalDate(anchor.year, 12, 31))
}

/** [anchor] moved by [steps] periods, e.g. one week back. Months keep the day where possible. */
fun StatsPeriod.shift(anchor: LocalDate, steps: Int): LocalDate = when (this) {
    StatsPeriod.DAY -> anchor.plus(steps, DateTimeUnit.DAY)
    StatsPeriod.WEEK -> anchor.plus(steps * 7, DateTimeUnit.DAY)
    StatsPeriod.MONTH -> anchor.plus(steps, DateTimeUnit.MONTH)
    StatsPeriod.YEAR -> anchor.plus(steps, DateTimeUnit.YEAR)
}

/** The next finer period, used when tapping a bar: a year's bar opens its month, a month's or week's bar its day. */
val StatsPeriod.finer: StatsPeriod?
    get() = when (this) {
        StatsPeriod.YEAR -> StatsPeriod.MONTH
        StatsPeriod.MONTH, StatsPeriod.WEEK -> StatsPeriod.DAY
        StatsPeriod.DAY -> null
    }

private fun monthWindow(year: Int, month: Int): DateWindow {
    val first = LocalDate(year, month, 1)
    return DateWindow(first, first.plus(1, DateTimeUnit.MONTH).minus(1, DateTimeUnit.DAY))
}

/** What a time entry counts towards in the statistics: a challenge or one of its tasks. */
data class StatsKey(val id: String, val title: String)

/** Time spent on one challenge or task in the period. [colorIndex] stays the same across periods. */
data class StatsGroup(val id: String, val title: String, val millis: Long, val colorIndex: Int, val share: Float)

/** One bar of the chart: a day (week/month view) or a month (year view), split by group id. */
data class StatsBar(val range: DateWindow, val segments: Map<String, Long>) {
    val total: Long get() = segments.values.sum()
}

data class TimeStats(
    val period: StatsPeriod,
    val range: DateWindow,
    val total: Long,
    /** Empty for [StatsPeriod.DAY]. */
    val bars: List<StatsBar>,
    /** Most time first. */
    val groups: List<StatsGroup>,
    /** The entries in the period, newest first. */
    val entries: List<TimeEntry>,
)

object TimeStatsCalculator {
    /**
     * Sums up [entries] for the [period] around [anchor]. Entries count for the day they belong to
     * ([TimeEntry.date]), like in the challenge progress. [keyOf] says which challenge or task an
     * entry belongs to (`null` = leave it out); [colorOrder] lists group ids in a fixed order so
     * each one keeps its colour.
     */
    fun calculate(
        entries: List<TimeEntry>,
        period: StatsPeriod,
        anchor: LocalDate,
        keyOf: (TimeEntry) -> StatsKey?,
        colorOrder: List<String> = emptyList(),
    ): TimeStats {
        val range = period.rangeContaining(anchor)
        val keyed = entries
            .filter { !it.deleted && it.date in range }
            .mapNotNull { entry -> keyOf(entry)?.let { entry to it } }
        val total = keyed.sumOf { (entry, _) -> entry.durationMillis }

        val bucketRanges: List<DateWindow> = when (period) {
            StatsPeriod.DAY -> emptyList()
            StatsPeriod.WEEK, StatsPeriod.MONTH -> range.dates().map { DateWindow(it, it) }
            StatsPeriod.YEAR -> (1..12).map { monthWindow(range.start.year, it) }
        }
        val bars = bucketRanges.map { bucket ->
            StatsBar(
                range = bucket,
                segments = keyed
                    .filter { (entry, _) -> entry.date in bucket }
                    .groupBy({ it.second.id }, { it.first.durationMillis })
                    .mapValues { (_, list) -> list.sum() },
            )
        }

        val titles = keyed.associate { (_, key) -> key.id to key.title }
        val groups = keyed
            .groupBy({ it.second.id }, { it.first.durationMillis })
            .map { (id, list) ->
                val millis = list.sum()
                val order = colorOrder.indexOf(id)
                StatsGroup(
                    id = id,
                    title = titles.getValue(id),
                    millis = millis,
                    colorIndex = if (order >= 0) order else colorOrder.size + titles.keys.indexOf(id),
                    share = if (total == 0L) 0f else millis.toFloat() / total,
                )
            }
            .sortedByDescending { it.millis }

        return TimeStats(
            period = period,
            range = range,
            total = total,
            bars = bars,
            groups = groups,
            entries = keyed.map { it.first }.sortedByDescending { it.startedAt },
        )
    }
}
