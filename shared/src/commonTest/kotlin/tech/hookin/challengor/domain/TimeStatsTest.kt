package tech.hookin.challengor.domain

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.model.TimeEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TimeStatsTest {
    private val minute = 60_000L

    private fun entry(id: String, date: LocalDate, minutes: Long, task: String = "journal", deleted: Boolean = false) =
        TimeEntry(id, "p1", task, date, startedAt = 0, durationMillis = minutes * minute, updatedAt = 0, deleted = deleted)

    private val byTask: (TimeEntry) -> StatsKey = { StatsKey(it.taskTemplateId!!, it.taskTemplateId!!) }

    @Test
    fun rangesOfEachPeriod() {
        val fri = LocalDate(2026, 11, 27)
        assertEquals(DateWindow(fri, fri), StatsPeriod.DAY.rangeContaining(fri))
        assertEquals(DateWindow(LocalDate(2026, 11, 23), LocalDate(2026, 11, 29)), StatsPeriod.WEEK.rangeContaining(fri))
        assertEquals(DateWindow(LocalDate(2026, 11, 1), LocalDate(2026, 11, 30)), StatsPeriod.MONTH.rangeContaining(fri))
        assertEquals(DateWindow(LocalDate(2026, 1, 1), LocalDate(2026, 12, 31)), StatsPeriod.YEAR.rangeContaining(fri))
    }

    @Test
    fun weekAcrossMonthsAndLeapFebruary() {
        assertEquals(
            DateWindow(LocalDate(2026, 12, 28), LocalDate(2027, 1, 3)),
            StatsPeriod.WEEK.rangeContaining(LocalDate(2027, 1, 1)),
        )
        assertEquals(29, StatsPeriod.MONTH.rangeContaining(LocalDate(2028, 2, 10)).dayCount)
        assertEquals(LocalDate(2026, 2, 28), StatsPeriod.MONTH.shift(LocalDate(2026, 1, 31), 1))
    }

    @Test
    fun drillingDownGoesToTheNextFinerPeriod() {
        assertEquals(StatsPeriod.MONTH, StatsPeriod.YEAR.finer)
        assertEquals(StatsPeriod.DAY, StatsPeriod.WEEK.finer)
        assertNull(StatsPeriod.DAY.finer)
    }

    @Test
    fun weekBarsSumUpToTheTotal() {
        val mon = LocalDate(2026, 11, 23)
        val stats = TimeStatsCalculator.calculate(
            entries = listOf(
                entry("a", mon, 10),
                entry("b", mon, 5, task = "read"),
                entry("c", LocalDate(2026, 11, 25), 20),
                entry("outside", LocalDate(2026, 11, 30), 60),
                entry("gone", mon, 60, deleted = true),
            ),
            period = StatsPeriod.WEEK,
            anchor = LocalDate(2026, 11, 27),
            keyOf = byTask,
        )
        assertEquals(35 * minute, stats.total)
        assertEquals(7, stats.bars.size)
        assertEquals(stats.total, stats.bars.sumOf { it.total })
        assertEquals(mapOf("journal" to 10 * minute, "read" to 5 * minute), stats.bars[0].segments)
        assertEquals(listOf("journal", "read"), stats.groups.map { it.id })
        assertEquals(30f / 35, stats.groups.first().share)
    }

    @Test
    fun monthAndYearBars() {
        val anchor = LocalDate(2026, 11, 27)
        val entries = listOf(entry("a", LocalDate(2026, 3, 2), 10), entry("b", LocalDate(2026, 11, 2), 15))
        val month = TimeStatsCalculator.calculate(entries, StatsPeriod.MONTH, anchor, byTask)
        assertEquals(30, month.bars.size)
        assertEquals(15 * minute, month.total)

        val year = TimeStatsCalculator.calculate(entries, StatsPeriod.YEAR, anchor, byTask)
        assertEquals(12, year.bars.size)
        assertEquals(10 * minute, year.bars[2].total)
        assertEquals(15 * minute, year.bars[10].total)
        assertEquals(25 * minute, year.total)
    }

    @Test
    fun dayHasNoBarsButItsEntriesAndColorsFollowTheOrder() {
        val day = LocalDate(2026, 11, 27)
        val stats = TimeStatsCalculator.calculate(
            entries = listOf(entry("a", day, 10), entry("b", day, 30, task = "read")),
            period = StatsPeriod.DAY,
            anchor = day,
            keyOf = byTask,
            colorOrder = listOf("journal", "read"),
        )
        assertTrue(stats.bars.isEmpty())
        assertEquals(2, stats.entries.size)
        assertEquals(mapOf("read" to 1, "journal" to 0), stats.groups.associate { it.id to it.colorIndex })
    }

    @Test
    fun entriesWithoutKeyAreLeftOut() {
        val day = LocalDate(2026, 11, 27)
        val stats = TimeStatsCalculator.calculate(
            entries = listOf(entry("a", day, 10), entry("b", day, 30, task = "other")),
            period = StatsPeriod.DAY,
            anchor = day,
            keyOf = { if (it.taskTemplateId == "journal") byTask(it) else null },
        )
        assertEquals(10 * minute, stats.total)
    }
}
