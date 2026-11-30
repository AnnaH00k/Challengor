package tech.hookin.challengor.domain

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.model.TimeEntry
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    @Test
    fun customRangesGetDailyOrMonthlyBars() {
        val entries = listOf(
            entry("a", LocalDate(2026, 11, 3), 30),
            entry("b", LocalDate(2026, 11, 20), 60, task = "read"),
            entry("c", LocalDate(2026, 12, 2), 15),
        )
        val month = TimeStatsCalculator.calculateRange(entries, DateWindow(LocalDate(2026, 11, 3), LocalDate(2026, 12, 2)), byTask)
        assertNull(month.period)
        assertEquals(StatsBucket.DAY, month.bucket)
        assertEquals(30, month.bars.size)
        assertEquals(105 * minute, month.total)

        // Longer than 62 days: a bar per month, the first and last cut to the range.
        val long = TimeStatsCalculator.calculateRange(entries, DateWindow(LocalDate(2026, 10, 15), LocalDate(2026, 12, 31)), byTask)
        assertEquals(StatsBucket.MONTH, long.bucket)
        assertEquals(listOf(LocalDate(2026, 10, 15), LocalDate(2026, 11, 1), LocalDate(2026, 12, 1)), long.bars.map { it.range.start })
        assertEquals(90 * minute, long.bars[1].total)

        val day = TimeStatsCalculator.calculateRange(entries, DateWindow(LocalDate(2026, 11, 3), LocalDate(2026, 11, 3)), byTask)
        assertEquals(StatsBucket.NONE, day.bucket)
        assertTrue(day.bars.isEmpty())
    }

    @Test
    fun customRangeOfAWeekMatchesTheWeek() {
        val anchor = LocalDate(2026, 11, 25)
        val entries = listOf(entry("a", LocalDate(2026, 11, 23), 30), entry("b", LocalDate(2026, 11, 29), 45, task = "read"))
        val week = TimeStatsCalculator.calculate(entries, StatsPeriod.WEEK, anchor, byTask)
        val custom = TimeStatsCalculator.calculateRange(entries, StatsPeriod.WEEK.rangeContaining(anchor), byTask)
        assertEquals(week.total, custom.total)
        assertEquals(week.bars, custom.bars)
        assertEquals(StatsPeriod.WEEK, week.period)
    }

    @Test
    fun pinnedColoursWinAndTheOthersAvoidThem() {
        val entries = listOf(entry("a", LocalDate(2026, 11, 23), 30), entry("b", LocalDate(2026, 11, 23), 45, task = "read"))
        val stats = TimeStatsCalculator.calculate(entries, StatsPeriod.DAY, LocalDate(2026, 11, 23), byTask, colorIndex = mapOf("read" to 0))
        assertEquals(mapOf("read" to 0, "journal" to 1), stats.groups.associate { it.id to it.colorIndex })
    }

    @Test
    fun presetsResolveFromToday() {
        val today = LocalDate(2026, 11, 30) // a Monday
        assertEquals(DateWindow(LocalDate(2026, 11, 23), LocalDate(2026, 11, 29)), RangePreset.LAST_WEEK.range(today))
        assertEquals(DateWindow(LocalDate(2026, 10, 1), LocalDate(2026, 10, 31)), RangePreset.LAST_MONTH.range(today))
        assertEquals(DateWindow(LocalDate(2026, 11, 1), LocalDate(2026, 11, 30)), RangePreset.LAST_30_DAYS.range(today))
        assertEquals(DateWindow(LocalDate(2026, 11, 29), LocalDate(2026, 11, 29)), RangePreset.YESTERDAY.range(today))
    }

    @Test
    fun onlyEntriesWithATimeOfDayHaveOne() {
        val day = LocalDate(2026, 11, 30)
        val timer = TimeEntry("t", "p1", "journal", day, startedAt = 1_000, durationMillis = 600_000, updatedAt = 601_000)
        val byHand = timer.copy(id = "h", manual = true, updatedAt = 900_000)
        val typed = timer.copy(id = "m", manual = true, untimed = true, updatedAt = 1_000)
        // Typed in before the flag existed: logged at its start, so it would end after it was logged.
        val legacy = timer.copy(id = "l", manual = true, updatedAt = 1_000)
        assertTrue(timer.hasTimeOfDay)
        assertTrue(byHand.hasTimeOfDay)
        assertFalse(typed.hasTimeOfDay)
        assertFalse(legacy.hasTimeOfDay)

        // Without a time of day, the time still counts in the statistics.
        val stats = TimeStatsCalculator.calculate(listOf(timer, typed), StatsPeriod.DAY, day, byTask)
        assertEquals(1_200_000L, stats.total)
    }
}
