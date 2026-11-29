package tech.hookin.challengor.domain

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.model.TimeEntry

/** One day of the time tracker's list: its entries, newest first, and their total. */
data class TimeLogDay<T>(val date: LocalDate, val totalMillis: Long, val items: List<T>)

/**
 * Groups [items] by the day their entry counts for ([TimeEntry.date]), newest day first and,
 * within a day, the latest start first. Deleted entries are left out.
 */
fun <T> groupTimeLogByDay(items: List<T>, entryOf: (T) -> TimeEntry): List<TimeLogDay<T>> =
    items
        .filterNot { entryOf(it).deleted }
        .groupBy { entryOf(it).date }
        .toList()
        .sortedByDescending { (date, _) -> date }
        .map { (date, dayItems) ->
            TimeLogDay(
                date = date,
                totalMillis = dayItems.sumOf { entryOf(it).durationMillis },
                items = dayItems.sortedByDescending { entryOf(it).startedAt },
            )
        }

/** The time of [entries] that count for the week (Monday to Sunday) containing [anchor]. */
fun weekTotalMillis(entries: List<TimeEntry>, anchor: LocalDate): Long {
    val week = StatsPeriod.WEEK.rangeContaining(anchor)
    return entries.filter { !it.deleted && it.date in week }.sumOf { it.durationMillis }
}
