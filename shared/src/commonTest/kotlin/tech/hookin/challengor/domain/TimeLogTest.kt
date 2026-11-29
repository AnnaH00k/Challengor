package tech.hookin.challengor.domain

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.model.TimeEntry
import kotlin.test.Test
import kotlin.test.assertEquals

class TimeLogTest {
    private fun entry(id: String, date: LocalDate, startedAt: Long, minutes: Long, deleted: Boolean = false) =
        TimeEntry(id, "p", "t", date, startedAt, minutes * 60_000L, updatedAt = 0, deleted = deleted)

    // 2026-01-05 is a Monday.
    private val sunday = LocalDate(2026, 1, 4)
    private val monday = LocalDate(2026, 1, 5)
    private val wednesday = LocalDate(2026, 1, 7)

    private val entries = listOf(
        entry("a", monday, startedAt = 100, minutes = 30),
        entry("b", wednesday, startedAt = 300, minutes = 15),
        entry("c", monday, startedAt = 200, minutes = 10),
        entry("d", sunday, startedAt = 50, minutes = 60),
        entry("e", wednesday, startedAt = 400, minutes = 99, deleted = true),
    )

    @Test
    fun groupsByDayNewestFirstWithTotals() {
        val days = groupTimeLogByDay(entries) { it }
        assertEquals(listOf(wednesday, monday, sunday), days.map { it.date })
        assertEquals(listOf(15L, 40L, 60L), days.map { it.totalMillis / 60_000L })
        assertEquals(listOf("c", "a"), days[1].items.map { it.id })
    }

    @Test
    fun weekTotalRunsFromMondayToSunday() {
        assertEquals(55L, weekTotalMillis(entries, wednesday) / 60_000L)
        assertEquals(60L, weekTotalMillis(entries, sunday) / 60_000L)
        assertEquals(55L, weekTotalMillis(entries, LocalDate(2026, 1, 11)) / 60_000L)
    }
}
