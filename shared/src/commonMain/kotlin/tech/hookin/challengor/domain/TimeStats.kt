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

/** One bar of the chart: a day or a month, split by group id. */
data class StatsBar(val range: DateWindow, val segments: Map<String, Long>) {
    val total: Long get() = segments.values.sum()
}

/** What one bar of the chart stands for. */
enum class StatsBucket { NONE, DAY, MONTH }

data class TimeStats(
    /** `null` for a custom range. */
    val period: StatsPeriod?,
    val range: DateWindow,
    val total: Long,
    /** Empty for a single day. */
    val bars: List<StatsBar>,
    /** Most time first. */
    val groups: List<StatsGroup>,
    /** The entries in the range, newest first. */
    val entries: List<TimeEntry>,
    val bucket: StatsBucket = StatsBucket.NONE,
)

/** Longest custom range still shown with a bar per day; longer ones get a bar per month. */
const val MAX_DAILY_BARS = 62

/** Quick choices for a custom statistics range. */
enum class RangePreset(val label: String) {
    TODAY("Today"),
    YESTERDAY("Yesterday"),
    THIS_WEEK("This week"),
    LAST_WEEK("Last week"),
    THIS_MONTH("This month"),
    LAST_MONTH("Last month"),
    LAST_30_DAYS("Last 30 days"),
    THIS_YEAR("This year"),
    ALL_TIME("All time"),
    ;

    /** [firstDay] is the earliest tracked day, for [ALL_TIME]; without one it is just today. */
    fun range(today: LocalDate, firstDay: LocalDate? = null): DateWindow = when (this) {
        TODAY -> DateWindow(today, today)
        YESTERDAY -> today.minus(1, DateTimeUnit.DAY).let { DateWindow(it, it) }
        THIS_WEEK -> StatsPeriod.WEEK.rangeContaining(today)
        LAST_WEEK -> StatsPeriod.WEEK.rangeContaining(today.minus(7, DateTimeUnit.DAY))
        THIS_MONTH -> StatsPeriod.MONTH.rangeContaining(today)
        LAST_MONTH -> StatsPeriod.MONTH.rangeContaining(today.minus(1, DateTimeUnit.MONTH))
        LAST_30_DAYS -> DateWindow(today.minus(29, DateTimeUnit.DAY), today)
        THIS_YEAR -> StatsPeriod.YEAR.rangeContaining(today)
        ALL_TIME -> DateWindow(minOf(firstDay ?: today, today), today)
    }
}

/** How [range] is split into bars: none for one day, days up to [MAX_DAILY_BARS], months beyond. */
fun bucketOf(range: DateWindow): StatsBucket {
    val days = range.dayCount
    return when {
        days <= 1 -> StatsBucket.NONE
        days <= MAX_DAILY_BARS -> StatsBucket.DAY
        else -> StatsBucket.MONTH
    }
}

/** The calendar months [range] touches, each cut to the range. */
private fun monthsIn(range: DateWindow): List<DateWindow> {
    val months = mutableListOf<DateWindow>()
    var first = LocalDate(range.start.year, range.start.month, 1)
    while (first <= range.end) {
        val month = monthWindow(first.year, first.month.ordinal + 1)
        months += DateWindow(maxOf(month.start, range.start), minOf(month.end, range.end))
        first = first.plus(1, DateTimeUnit.MONTH)
    }
    return months
}

object TimeStatsCalculator {
    /**
     * Sums up [entries] for the [period] around [anchor]. Entries count for the day they belong to
     * ([TimeEntry.date]), like in the challenge progress. [keyOf] says which challenge or task an
     * entry belongs to (`null` = leave it out); [colorOrder] lists group ids in a fixed order so
     * each one keeps its colour, and [colorIndex] pins colours outright (it wins over the order).
     */
    fun calculate(
        entries: List<TimeEntry>,
        period: StatsPeriod,
        anchor: LocalDate,
        keyOf: (TimeEntry) -> StatsKey?,
        colorOrder: List<String> = emptyList(),
        colorIndex: Map<String, Int> = emptyMap(),
    ): TimeStats {
        val range = period.rangeContaining(anchor)
        val bucket = when (period) {
            StatsPeriod.DAY -> StatsBucket.NONE
            StatsPeriod.WEEK, StatsPeriod.MONTH -> StatsBucket.DAY
            StatsPeriod.YEAR -> StatsBucket.MONTH
        }
        return calculate(entries, range, bucket, keyOf, colorOrder, colorIndex).copy(period = period)
    }

    /** Like [calculate] for any [range], e.g. one the user picked; the bars follow [bucketOf]. */
    fun calculateRange(
        entries: List<TimeEntry>,
        range: DateWindow,
        keyOf: (TimeEntry) -> StatsKey?,
        colorOrder: List<String> = emptyList(),
        colorIndex: Map<String, Int> = emptyMap(),
    ): TimeStats = calculate(entries, range, bucketOf(range), keyOf, colorOrder, colorIndex)

    private fun calculate(
        entries: List<TimeEntry>,
        range: DateWindow,
        bucket: StatsBucket,
        keyOf: (TimeEntry) -> StatsKey?,
        colorOrder: List<String>,
        colorIndex: Map<String, Int>,
    ): TimeStats {
        val keyed = entries
            .filter { !it.deleted && it.date in range }
            .mapNotNull { entry -> keyOf(entry)?.let { entry to it } }
        val total = keyed.sumOf { (entry, _) -> entry.durationMillis }

        val bucketRanges: List<DateWindow> = when (bucket) {
            StatsBucket.NONE -> emptyList()
            StatsBucket.DAY -> range.dates().map { DateWindow(it, it) }
            StatsBucket.MONTH -> monthsIn(range)
        }
        // Each entry goes to its bar once (the bars are in order and don't overlap), instead of every
        // bar looking through all entries: years of history make for many bars and many entries.
        val segments = List(bucketRanges.size) { LinkedHashMap<String, Long>() }
        for ((entry, key) in keyed) {
            val index = bucketRanges.binarySearch { b ->
                when {
                    entry.date < b.start -> 1
                    entry.date > b.end -> -1
                    else -> 0
                }
            }
            if (index >= 0) segments[index][key.id] = (segments[index][key.id] ?: 0L) + entry.durationMillis
        }
        val bars = bucketRanges.mapIndexed { i, b -> StatsBar(range = b, segments = segments[i]) }

        val titles = keyed.associate { (_, key) -> key.id to key.title }
        // Pinned colours first, then the fixed order, then whatever is left, each on a free index.
        val taken = colorIndex.values.toMutableSet()
        val colors = colorIndex.toMutableMap()
        var next = 0
        fun nextFree(): Int {
            while (next in taken) next++
            return next.also { taken += it }
        }
        (colorOrder + titles.keys).forEach { id -> if (id !in colors) colors[id] = nextFree() }

        val groups = keyed
            .groupBy({ it.second.id }, { it.first.durationMillis })
            .map { (id, list) ->
                val millis = list.sum()
                StatsGroup(
                    id = id,
                    title = titles.getValue(id),
                    millis = millis,
                    colorIndex = colors.getValue(id),
                    share = if (total == 0L) 0f else millis.toFloat() / total,
                )
            }
            .sortedByDescending { it.millis }

        return TimeStats(
            period = null,
            range = range,
            total = total,
            bars = bars,
            groups = groups,
            entries = keyed.map { it.first }.sortedByDescending { it.startedAt },
            bucket = bucket,
        )
    }
}
