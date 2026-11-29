@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.domain

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.asTimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.Recurrence
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.hours
import kotlin.time.ExperimentalTime

class CalendarEventsTest {
    /** Not every platform ships the time zone database (JS needs an extra package); those skip the DST checks. */
    private val berlin: TimeZone? = runCatching { TimeZone.of("Europe/Berlin") }.getOrNull()
    private val utc = TimeZone.UTC

    private fun timed(
        start: LocalDateTime,
        end: LocalDateTime,
        zone: TimeZone,
        recurrence: Recurrence? = null,
        id: String = "e1",
    ) = CalendarEvent(
        id = id,
        ownerId = "u1",
        title = "Event $id",
        start = start.toInstant(zone),
        end = end.toInstant(zone),
        recurrence = recurrence,
        updatedAt = 0,
    )

    private fun allDay(first: LocalDate, last: LocalDate, recurrence: Recurrence? = null) = CalendarEvent(
        id = "a1",
        ownerId = "u1",
        title = "Trip",
        start = first.atStartOfDayIn(TimeZone.UTC),
        end = LocalDate.fromEpochDays(last.toEpochDays() + 1).atStartOfDayIn(TimeZone.UTC),
        allDay = true,
        recurrence = recurrence,
        updatedAt = 0,
    )

    private fun at(date: LocalDate, hour: Int, minute: Int = 0) = LocalDateTime(date.year, date.month, date.day, hour, minute)

    private fun window(from: LocalDate, to: LocalDate) = DateWindow(from, to)

    // 2026-11-30 is a Monday.
    private val monday = LocalDate(2026, 11, 30)

    @Test
    fun oneOffEventShowsOnlyOnItsDay() {
        val event = timed(at(monday, 9), at(monday, 10), utc)
        assertEquals(1, occurrencesIn(listOf(event), window(monday, LocalDate(2026, 12, 6)), utc).size)
        assertTrue(occurrencesIn(listOf(event), window(LocalDate(2026, 12, 1), LocalDate(2026, 12, 6)), utc).isEmpty())
    }

    @Test
    fun deletedEventsDontShow() {
        val event = timed(at(monday, 9), at(monday, 10), utc).copy(deleted = true)
        assertTrue(occurrencesIn(listOf(event), window(monday, monday), utc).isEmpty())
    }

    @Test
    fun dailyRepeatsEveryDayFromItsStartAcrossAMonth() {
        val event = timed(at(monday, 7), at(monday, 7, 30), utc, Recurrence.Daily)
        val result = occurrencesIn(listOf(event), window(LocalDate(2026, 11, 1), LocalDate(2026, 12, 31)), utc)
        assertEquals(32, result.size, "Nov 30 plus all of December")
        assertEquals(monday, result.first().firstDay)
        assertEquals(LocalDate(2026, 12, 31), result.last().firstDay)
        assertTrue(result.all { it.start.toLocalDateTime(utc).hour == 7 })
    }

    @Test
    fun weekdaysRepeatOnTheChosenDaysAcrossAWeekBoundary() {
        val event = timed(at(monday, 18), at(monday, 19), utc, Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)))
        val result = occurrencesIn(listOf(event), window(LocalDate(2026, 12, 2), LocalDate(2026, 12, 14)), utc)
        assertEquals(
            listOf(LocalDate(2026, 12, 3), LocalDate(2026, 12, 7), LocalDate(2026, 12, 10), LocalDate(2026, 12, 14)),
            result.map { it.firstDay },
        )
    }

    @Test
    fun everyNDaysCountsFromItsAnchor() {
        val event = timed(at(monday, 6), at(monday, 7), utc, Recurrence.EveryNDays(3, monday))
        val result = occurrencesIn(listOf(event), window(LocalDate(2026, 11, 28), LocalDate(2026, 12, 10)), utc)
        assertEquals(
            listOf(monday, LocalDate(2026, 12, 3), LocalDate(2026, 12, 6), LocalDate(2026, 12, 9)),
            result.map { it.firstDay },
        )
    }

    @Test
    fun timesPerPeriodRulesAreReadAsWeeklyAndMonthly() {
        val weekly = timed(at(monday, 8), at(monday, 9), utc, Recurrence.TimesPerWeek(3), id = "w")
        val monthly = timed(at(LocalDate(2026, 1, 31), 8), at(LocalDate(2026, 1, 31), 9), utc, Recurrence.TimesPerMonth(1), id = "m")
        val weeks = occurrencesIn(listOf(weekly), window(monday, LocalDate(2026, 12, 20)), utc)
        assertEquals(listOf(monday, LocalDate(2026, 12, 7), LocalDate(2026, 12, 14)), weeks.map { it.firstDay })
        val months = occurrencesIn(listOf(monthly), window(LocalDate(2026, 1, 1), LocalDate(2026, 5, 31)), utc)
        assertEquals(listOf(LocalDate(2026, 1, 31), LocalDate(2026, 3, 31), LocalDate(2026, 5, 31)), months.map { it.firstDay })
    }

    @Test
    fun repeatsKeepTheirWallClockTimeAcrossDaylightSaving() {
        val zone = berlin ?: return
        // Berlin switches to summer time on 2026-03-29 at 02:00.
        val sat = LocalDate(2026, 3, 28)
        val event = timed(at(sat, 9), at(sat, 10), zone, Recurrence.Daily)
        val result = occurrencesIn(listOf(event), window(sat, LocalDate(2026, 3, 30)), zone)
        assertEquals(3, result.size)
        assertTrue(result.all { it.start.toLocalDateTime(zone).hour == 9 && it.end.toLocalDateTime(zone).hour == 10 })
        // In UTC the start moves an hour earlier after the switch.
        assertEquals(23.hours, result[1].start - result[0].start)
        assertEquals(24.hours, result[2].start - result[1].start)
    }

    @Test
    fun weeklyRepeatAcrossTheAutumnSwitch() {
        val zone = berlin ?: return
        // Back to winter time on 2026-10-25.
        val thu = LocalDate(2026, 10, 22)
        val event = timed(at(thu, 20), at(thu, 21, 30), zone, Recurrence.Weekdays(setOf(DayOfWeek.THURSDAY)))
        val result = occurrencesIn(listOf(event), window(thu, LocalDate(2026, 11, 5)), zone)
        assertEquals(listOf(thu, LocalDate(2026, 10, 29), LocalDate(2026, 11, 5)), result.map { it.firstDay })
        assertTrue(result.all { it.start.toLocalDateTime(zone).hour == 20 })
        assertEquals(24.hours * 7 + 1.hours, result[1].start - result[0].start)
    }

    @Test
    fun overnightEventCoversBothDaysAndARepeatReachesIntoTheRange() {
        val event = timed(at(monday, 22), at(LocalDate(2026, 12, 1), 2), utc, Recurrence.Daily)
        val result = occurrencesIn(listOf(event), window(LocalDate(2026, 12, 3), LocalDate(2026, 12, 3)), utc)
        // Dec 2 22:00 – Dec 3 02:00 and Dec 3 22:00 – Dec 4 02:00.
        assertEquals(listOf(LocalDate(2026, 12, 2), LocalDate(2026, 12, 3)), result.map { it.firstDay })
        assertEquals(LocalDate(2026, 12, 3), result.first().lastDay)
    }

    @Test
    fun eventEndingAtMidnightStaysOnItsDay() {
        val event = timed(at(monday, 23), at(LocalDate(2026, 12, 1), 0), utc)
        val single = occurrencesIn(listOf(event), window(monday, LocalDate(2026, 12, 1)), utc).single()
        assertEquals(monday, single.lastDay)
    }

    @Test
    fun allDayEventsKeepTheirDatesInAnyZone() {
        val event = allDay(LocalDate(2026, 12, 24), LocalDate(2026, 12, 26))
        for (zone in listOfNotNull(utc, berlin, UtcOffset(hours = -10).asTimeZone())) {
            val single = occurrencesIn(listOf(event), window(LocalDate(2026, 12, 1), LocalDate(2026, 12, 31)), zone).single()
            assertEquals(LocalDate(2026, 12, 24), single.firstDay)
            assertEquals(LocalDate(2026, 12, 26), single.lastDay)
        }
    }

    @Test
    fun allDayEventsComeFirst() {
        val meeting = timed(at(monday, 0), at(monday, 1), utc)
        val holiday = allDay(monday, monday)
        assertEquals(listOf("a1", "e1"), occurrencesIn(listOf(meeting, holiday), window(monday, monday), utc).map { it.event.id })
    }

    @Test
    fun overlappingSpansSitSideBySide() {
        val placements = layoutLanes(listOf(0L to 60L, 30L to 90L, 60L to 120L, 200L to 230L))
        assertEquals(LanePlacement(0, 2), placements[0])
        assertEquals(LanePlacement(1, 2), placements[1])
        assertEquals(LanePlacement(0, 2), placements[2], "reuses the lane freed at 60")
        assertEquals(LanePlacement(0, 1), placements[3], "a later, separate group has the full width")
    }
}
