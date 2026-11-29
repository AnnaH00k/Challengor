@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.Recurrence
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** The RFC 5545 RRULE value for a rule, e.g. `FREQ=WEEKLY;BYDAY=MO,WE`, or `null` for a one-off event. */
fun Recurrence?.toRRule(): String? = when (this) {
    null -> null
    Recurrence.Daily -> "FREQ=DAILY"
    is Recurrence.Weekdays -> "FREQ=WEEKLY;BYDAY=" + DayOfWeek.entries.filter { it in days }.joinToString(",") { it.icsName }
    is Recurrence.EveryNDays -> if (n <= 1) "FREQ=DAILY" else "FREQ=DAILY;INTERVAL=$n"
    // Not offered for events; read like eventFallsOn does.
    is Recurrence.TimesPerWeek -> "FREQ=WEEKLY"
    is Recurrence.TimesPerMonth -> "FREQ=MONTHLY"
}

private val DayOfWeek.icsName: String get() = shortName.uppercase()

/**
 * Writes calendar events as an iCalendar file (RFC 5545) that any calendar app can import.
 *
 * - One-off timed events use UTC times (`20261129T080000Z`).
 * - Repeating timed events use local times with a `TZID`, so they keep their wall-clock time across
 *   daylight-saving changes, like in the app.
 * - All-day events use dates (`VALUE=DATE`), the end being the day after the last one.
 * Text is escaped and lines are folded at 75 octets with CRLF line ends.
 */
object IcsWriter {
    private const val CRLF = "\r\n"
    private const val MAX_LINE_OCTETS = 75

    fun write(events: List<CalendarEvent>, timeZone: TimeZone, now: Instant): String = buildString {
        line("BEGIN:VCALENDAR")
        line("VERSION:2.0")
        line("PRODID:-//Challengor//Calendar//EN")
        line("CALSCALE:GREGORIAN")
        line("METHOD:PUBLISH")
        events.filter { !it.deleted }.forEach { event(it, timeZone, now) }
        line("END:VCALENDAR")
    }

    fun write(event: CalendarEvent, timeZone: TimeZone, now: Instant): String = write(listOf(event), timeZone, now)

    private fun StringBuilder.event(event: CalendarEvent, timeZone: TimeZone, now: Instant) {
        line("BEGIN:VEVENT")
        line("UID:${escape(event.id)}@challengor")
        line("DTSTAMP:${utc(now)}")
        val rrule = event.recurrence.toRRule()
        when {
            event.allDay -> {
                val first = event.startDate(timeZone)
                val last = event.lastDate(timeZone)
                line("DTSTART;VALUE=DATE:${date(first)}")
                line("DTEND;VALUE=DATE:${date(last.plus(1, DateTimeUnit.DAY))}")
            }
            rrule != null -> {
                line("DTSTART;TZID=${timeZone.id}:${local(event.start.toLocalDateTime(timeZone))}")
                line("DTEND;TZID=${timeZone.id}:${local(maxOf(event.start, event.end).toLocalDateTime(timeZone))}")
            }
            else -> {
                line("DTSTART:${utc(event.start)}")
                line("DTEND:${utc(maxOf(event.start, event.end))}")
            }
        }
        rrule?.let { line("RRULE:$it") }
        line("SUMMARY:${escape(event.title)}")
        if (event.notes.isNotBlank()) line("DESCRIPTION:${escape(event.notes)}")
        event.reminderMinutes?.let { minutes ->
            line("BEGIN:VALARM")
            line("ACTION:DISPLAY")
            line("DESCRIPTION:${escape(event.title)}")
            line("TRIGGER:-PT${minutes.coerceAtLeast(0)}M")
            line("END:VALARM")
        }
        line("END:VEVENT")
    }

    /** Escapes a TEXT value: backslash, semicolon, comma and line breaks. */
    fun escape(text: String): String = buildString {
        var index = 0
        while (index < text.length) {
            when (val c = text[index]) {
                '\\' -> append("\\\\")
                ';' -> append("\\;")
                ',' -> append("\\,")
                '\r' -> {
                    append("\\n")
                    if (text.getOrNull(index + 1) == '\n') index++
                }
                '\n' -> append("\\n")
                else -> if (c >= ' ' || c == '\t') append(c)
            }
            index++
        }
    }

    /**
     * Splits a content line into lines of at most 75 octets (UTF-8), continuation lines starting with
     * a space, without cutting a character apart.
     */
    fun fold(line: String): String {
        val out = StringBuilder()
        var octets = 0
        var index = 0
        while (index < line.length) {
            val codePointLength = if (line[index].isHighSurrogate() && index + 1 < line.length) 2 else 1
            val piece = line.substring(index, index + codePointLength)
            val size = piece.encodeToByteArray().size
            if (octets + size > MAX_LINE_OCTETS) {
                out.append(CRLF).append(' ')
                octets = 1
            }
            out.append(piece)
            octets += size
            index += codePointLength
        }
        return out.toString()
    }

    private fun StringBuilder.line(content: String) {
        append(fold(content)).append(CRLF)
    }

    private fun two(value: Int) = value.toString().padStart(2, '0')

    private fun date(date: LocalDate) = "${date.year.toString().padStart(4, '0')}${two(date.month.ordinal + 1)}${two(date.day)}"

    private fun local(time: LocalDateTime) = "${date(time.date)}T${two(time.hour)}${two(time.minute)}${two(time.second)}"

    private fun utc(instant: Instant) = local(instant.toLocalDateTime(TimeZone.UTC)) + "Z"
}
