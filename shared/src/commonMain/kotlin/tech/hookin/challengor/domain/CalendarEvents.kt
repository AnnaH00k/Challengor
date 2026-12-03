@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.Recurrence
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

// Calendar events: when they happen, and how timed ones share a day column. All pure.

/** The repeat rules a calendar event can be given in the event sheet. */
val EVENT_REPEAT_KINDS: List<RepeatKind> = listOf(RepeatKind.DAILY, RepeatKind.WEEKDAYS, RepeatKind.EVERY_N_DAYS)

/** Longest an event may last, so a mistyped end date can't make every day busy. */
const val MAX_EVENT_DAYS = 366

/**
 * One time an event happens.
 *
 * @property firstDay The local day it starts on.
 * @property lastDay The last local day it covers (inclusive): an event ending at midnight doesn't cover the next day.
 */
data class EventOccurrence(
    val event: CalendarEvent,
    val start: Instant,
    val end: Instant,
    val firstDay: LocalDate,
    val lastDay: LocalDate,
) {
    val allDay: Boolean get() = event.allDay

    /** Stable per event and day, e.g. for list keys. */
    val key: String get() = "${event.id}@$firstDay"

    fun covers(date: LocalDate): Boolean = date in firstDay..lastDay
}

/** The zone an event's times are read in: UTC for all-day events (see [CalendarEvent]), else [timeZone]. */
fun CalendarEvent.zone(timeZone: TimeZone): TimeZone = if (allDay) TimeZone.UTC else timeZone

/** The local day an event (its first occurrence) starts on. */
fun CalendarEvent.startDate(timeZone: TimeZone): LocalDate = start.toLocalDateTime(zone(timeZone)).date

/** The last local day an event (its first occurrence) covers. */
fun CalendarEvent.lastDate(timeZone: TimeZone): LocalDate = lastDayOf(start, end, zone(timeZone))

private fun lastDayOf(start: Instant, end: Instant, zone: TimeZone): LocalDate {
    val first = start.toLocalDateTime(zone).date
    if (end <= start) return first
    val endLocal = end.toLocalDateTime(zone)
    // Ending exactly at midnight means it stopped the day before.
    val last = if (endLocal.time == LocalTime(0, 0)) endLocal.date.minus(1, DateTimeUnit.DAY) else endLocal.date
    return maxOf(first, last)
}

/**
 * Whether an event repeating with [recurrence] from [startDate] happens on [date] (on or after [startDate]).
 * The times-per-period rules, which events don't offer, are read as weekly on the start's weekday and
 * monthly on the start's day of month (months without that day are skipped).
 */
fun eventFallsOn(recurrence: Recurrence?, startDate: LocalDate, date: LocalDate): Boolean {
    if (date < startDate) return false
    return when (recurrence) {
        null -> date == startDate
        Recurrence.Daily -> true
        is Recurrence.Weekdays -> date.dayOfWeek in recurrence.days
        is Recurrence.EveryNDays -> recurrence.fallsOn(date)
        is Recurrence.TimesPerWeek -> date.dayOfWeek == startDate.dayOfWeek
        is Recurrence.TimesPerMonth -> date.day == startDate.day
    }
}

/**
 * Every occurrence of the non-deleted [events] that covers a day of [range], earliest first.
 * Repeating events keep their local wall-clock times, so across a daylight-saving change a 09:00
 * meeting stays at 09:00 and its length in hours may differ by the shift.
 */
fun occurrencesIn(events: List<CalendarEvent>, range: DateWindow, timeZone: TimeZone): List<EventOccurrence> =
    events.asSequence()
        .filter { !it.deleted }
        .flatMap { occurrencesOf(it, range, timeZone) }
        .sortedWith(compareBy<EventOccurrence> { !it.allDay }.thenBy { it.start }.thenBy { it.event.title.lowercase() })
        .toList()

private fun occurrencesOf(event: CalendarEvent, range: DateWindow, timeZone: TimeZone): Sequence<EventOccurrence> {
    val zone = event.zone(timeZone)
    val localStart = event.start.toLocalDateTime(zone)
    val localEnd = maxOf(event.end, event.start).toLocalDateTime(zone)
    val baseDate = localStart.date
    val spanDays = baseDate.daysUntil(localEnd.date).coerceIn(0, MAX_EVENT_DAYS)

    fun occurrenceOn(date: LocalDate): EventOccurrence {
        val start = LocalDateTime(date, localStart.time).toInstant(zone)
        val end = maxOf(start, LocalDateTime(date.plus(spanDays, DateTimeUnit.DAY), localEnd.time).toInstant(zone))
        return EventOccurrence(event, start, end, date, lastDayOf(start, end, zone))
    }

    if (event.recurrence == null) {
        val single = occurrenceOn(baseDate)
        return if (single.lastDay >= range.start && single.firstDay <= range.end) listOf(single).asSequence() else emptySequence()
    }
    // A repeat starting a few days before the range can still reach into it.
    val from = maxOf(baseDate, range.start.minus(spanDays, DateTimeUnit.DAY))
    if (from > range.end) return emptySequence()
    return DateWindow(from, range.end).dates().asSequence()
        .filter { eventFallsOn(event.recurrence, baseDate, it) }
        .map(::occurrenceOn)
        .filter { it.lastDay >= range.start }
}

/** The start of [date] and of the day after, for clipping timed events to one day column. */
fun dayBounds(date: LocalDate, timeZone: TimeZone): Pair<Instant, Instant> =
    date.atStartOfDayIn(timeZone) to date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone)

/** Where a timed block sits in its day column: [lane] of [lanes] side by side. */
data class LanePlacement(val lane: Int, val lanes: Int)

/**
 * Places overlapping time spans side by side, like a calendar's day view. Each span gets the first lane
 * free at its start; all spans of a group that overlap (directly or through others) share the lane count.
 * [spans] are (start, end) pairs in any unit; the result is in the same order.
 */
fun layoutLanes(spans: List<Pair<Long, Long>>): List<LanePlacement> {
    val order = spans.indices.sortedWith(compareBy<Int> { spans[it].first }.thenByDescending { spans[it].second })
    val lane = IntArray(spans.size)
    val lanes = IntArray(spans.size)
    var group = mutableListOf<Int>()
    var laneEnds = mutableListOf<Long>()
    var groupEnd = Long.MIN_VALUE

    fun closeGroup() {
        group.forEach { lanes[it] = laneEnds.size }
        group = mutableListOf()
        laneEnds = mutableListOf()
    }

    for (index in order) {
        val (start, rawEnd) = spans[index]
        // Zero-length spans still take a little room.
        val end = maxOf(rawEnd, start + 1)
        if (group.isNotEmpty() && start >= groupEnd) closeGroup()
        val free = laneEnds.indexOfFirst { it <= start }
        if (free >= 0) {
            lane[index] = free
            laneEnds[free] = end
        } else {
            lane[index] = laneEnds.size
            laneEnds += end
        }
        group += index
        groupEnd = if (group.size == 1) end else maxOf(groupEnd, end)
    }
    closeGroup()
    return spans.indices.map { LanePlacement(lane[it], lanes[it]) }
}
