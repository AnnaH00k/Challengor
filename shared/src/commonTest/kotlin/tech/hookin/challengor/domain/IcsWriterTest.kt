@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.domain

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.Recurrence
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

class IcsWriterTest {
    private val now = Instant.parse("2026-11-29T12:00:00Z")
    private val utc = TimeZone.UTC

    private fun event(
        start: Instant,
        end: Instant,
        allDay: Boolean = false,
        recurrence: Recurrence? = null,
        title: String = "Run",
        notes: String = "",
        reminder: Int? = null,
    ) = CalendarEvent(
        id = "abc-123",
        ownerId = "u1",
        title = title,
        notes = notes,
        start = start,
        end = end,
        allDay = allDay,
        recurrence = recurrence,
        reminderMinutes = reminder,
        updatedAt = 0,
    )

    private fun lines(ics: String) = ics.split("\r\n").filter { it.isNotEmpty() }

    @Test
    fun timedEventUsesUtcTimes() {
        val ics = IcsWriter.write(
            event(Instant.parse("2026-11-30T08:00:00Z"), Instant.parse("2026-11-30T09:30:00Z"), reminder = 15),
            utc,
            now,
        )
        assertTrue(ics.endsWith("\r\n"))
        assertFalse(ics.replace("\r\n", "").contains('\n'), "only CRLF line ends")
        val lines = lines(ics)
        assertEquals("BEGIN:VCALENDAR", lines.first())
        assertEquals("END:VCALENDAR", lines.last())
        assertTrue("VERSION:2.0" in lines)
        assertTrue("UID:abc-123@challengor" in lines)
        assertTrue("DTSTAMP:20261129T120000Z" in lines)
        assertTrue("DTSTART:20261130T080000Z" in lines)
        assertTrue("DTEND:20261130T093000Z" in lines)
        assertTrue("SUMMARY:Run" in lines)
        assertTrue("TRIGGER:-PT15M" in lines)
        assertFalse(lines.any { it.startsWith("RRULE") })
        assertEquals(lines.indexOf("BEGIN:VEVENT") + 1, lines.indexOf("UID:abc-123@challengor"))
    }

    @Test
    fun allDayEventUsesDatesWithTheDayAfterAsEnd() {
        val start = LocalDate(2026, 12, 24).atStartOfDayIn(TimeZone.UTC)
        val end = LocalDate(2026, 12, 27).atStartOfDayIn(TimeZone.UTC)
        val lines = lines(IcsWriter.write(event(start, end, allDay = true), utc, now))
        assertTrue("DTSTART;VALUE=DATE:20261224" in lines)
        assertTrue("DTEND;VALUE=DATE:20261227" in lines)
    }

    @Test
    fun repeatingEventsHaveAnRRuleAndLocalTimes() {
        val zone = runCatching { TimeZone.of("Europe/Berlin") }.getOrNull() ?: utc
        val start = LocalDateTime(2026, 11, 30, 7, 0).toInstant(zone)
        val end = LocalDateTime(2026, 11, 30, 7, 45).toInstant(zone)
        val weekly = Recurrence.Weekdays(setOf(DayOfWeek.FRIDAY, DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
        val lines = lines(IcsWriter.write(event(start, end, recurrence = weekly), zone, now))
        assertTrue("RRULE:FREQ=WEEKLY;BYDAY=MO,WE,FR" in lines)
        assertTrue("DTSTART;TZID=${zone.id}:20261130T070000" in lines)
        assertTrue("DTEND;TZID=${zone.id}:20261130T074500" in lines)

        assertEquals("FREQ=DAILY", Recurrence.Daily.toRRule())
        assertEquals("FREQ=DAILY;INTERVAL=3", Recurrence.EveryNDays(3, LocalDate(2026, 1, 1)).toRRule())
        assertEquals(null, (null as Recurrence?).toRRule())
    }

    @Test
    fun textIsEscaped() {
        assertEquals("a\\, b\\; c\\\\d\\ne", IcsWriter.escape("a, b; c\\d\ne"))
        assertEquals("one\\ntwo", IcsWriter.escape("one\r\ntwo"))
        val lines = lines(
            IcsWriter.write(
                event(now, now, title = "Lunch, then gym; maybe", notes = "Bring:\nshoes"),
                utc,
                now,
            ),
        )
        assertTrue("SUMMARY:Lunch\\, then gym\\; maybe" in lines)
        assertTrue("DESCRIPTION:Bring:\\nshoes" in lines)
    }

    @Test
    fun longLinesAreFoldedAt75Octets() {
        val title = "Ü".repeat(60) // 2 octets each
        val ics = IcsWriter.write(event(now, now, title = title), utc, now)
        val physical = ics.split("\r\n")
        assertTrue(physical.all { it.encodeToByteArray().size <= 75 })
        // Unfolding (removing CRLF + space) gives the original line back.
        val unfolded = ics.replace("\r\n ", "")
        assertTrue("SUMMARY:$title" in unfolded.split("\r\n"))
    }
}
