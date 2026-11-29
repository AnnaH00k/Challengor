package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import tech.hookin.challengor.model.CatchUpMode
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RecurrenceTest {
    private val mon = LocalDate(2026, 1, 5) // a Monday
    private fun day(n: Int) = mon.plus(n, DateTimeUnit.DAY)
    private fun dates(vararg days: Int) = days.map(::day).toSet()

    private fun challenge(timing: Timing = Timing.Fixed(mon, day(13)), mode: ScheduleMode = ScheduleMode.DAILY_REPEAT) = Challenge(
        id = "c1", creatorId = "u1", title = "t", description = "", topics = emptyList(),
        visibility = Visibility.PUBLIC, scheduleMode = mode, timing = timing, createdAt = 0, updatedAt = 0,
    )

    private fun repeating(id: String, recurrence: Recurrence?, target: Int? = null) =
        TaskTemplate(id, "c1", null, id, 0, updatedAt = 0, recurrence = recurrence, target = target, unit = target?.let { "min" })

    private fun done(taskId: String, date: LocalDate, amount: Int? = null) =
        TaskCompletion("p1", taskId, date, done = true, updatedAt = 0, amount = amount)

    // --- the rule itself ---

    @Test
    fun noRuleAndDailyAreEveryDay() {
        (0..10).forEach { n ->
            assertTrue(isDueOn(null, day(n), emptySet()))
            assertTrue(isDueOn(Recurrence.Daily, day(n), emptySet()))
        }
    }

    @Test
    fun weekdaysMatchTheDayOfWeek() {
        val rule = Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY))
        assertEquals(listOf(0, 2, 4, 7, 9, 11), (0..13).filter { isDueOn(rule, day(it), emptySet()) })
        assertFalse(isDueOn(Recurrence.Weekdays(emptySet()), mon, emptySet()))
    }

    @Test
    fun everyNDaysCountsFromTheAnchorInBothDirections() {
        val rule = Recurrence.EveryNDays(3, anchor = day(10))
        assertEquals(listOf(1, 4, 7, 10, 13), (0..13).filter { isDueOn(rule, day(it), emptySet()) })
        // Long before the anchor, across a month and year boundary.
        assertTrue(isDueOn(rule, LocalDate(2025, 12, 31), emptySet())) // 15 days before day(10) = Jan 15
        assertFalse(isDueOn(rule, LocalDate(2025, 12, 30), emptySet()))
        assertTrue(isDueOn(Recurrence.EveryNDays(1, mon), day(5), emptySet()))
    }

    @Test
    fun timesPerWeekShowsEveryDayUntilTheQuotaIsReached() {
        val rule = Recurrence.TimesPerWeek(2)
        val doneOn = dates(0, 2) // Monday and Wednesday
        assertTrue(isDueOn(rule, day(0), doneOn), "done that day: still shown")
        assertTrue(isDueOn(rule, day(1), doneOn), "only one done so far")
        assertTrue(isDueOn(rule, day(2), doneOn), "the day it reached the quota")
        assertFalse(isDueOn(rule, day(3), doneOn), "quota reached")
        assertFalse(isDueOn(rule, day(6), doneOn), "Sunday is still the same week")
        assertTrue(isDueOn(rule, day(7), doneOn), "a new week starts on Monday")
    }

    @Test
    fun timesPerWeekWeekRunsMondayToSundayAcrossAMonthBoundary() {
        // Mon 2026-01-26 to Sun 2026-02-01 is one week.
        val rule = Recurrence.TimesPerWeek(1)
        val doneOn = setOf(LocalDate(2026, 1, 27))
        assertFalse(isDueOn(rule, LocalDate(2026, 2, 1), doneOn))
        assertTrue(isDueOn(rule, LocalDate(2026, 2, 2), doneOn))
        val progress = assertNotNull(periodProgress(rule, LocalDate(2026, 2, 1), doneOn))
        assertEquals(DateWindow(LocalDate(2026, 1, 26), LocalDate(2026, 2, 1)), progress.range)
        assertEquals(1, progress.done)
        assertTrue(progress.isReached)
    }

    @Test
    fun timesPerMonthUsesCalendarMonthsIncludingFebruary() {
        val rule = Recurrence.TimesPerMonth(2)
        val doneOn = setOf(LocalDate(2026, 2, 3), LocalDate(2026, 2, 28))
        assertTrue(isDueOn(rule, LocalDate(2026, 2, 27), doneOn))
        assertTrue(isDueOn(rule, LocalDate(2026, 2, 28), doneOn), "done on the last day of February")
        assertTrue(isDueOn(rule, LocalDate(2026, 3, 1), doneOn), "a new month")
        val feb = assertNotNull(periodProgress(rule, LocalDate(2026, 2, 10), doneOn))
        assertEquals(DateWindow(LocalDate(2026, 2, 1), LocalDate(2026, 2, 28)), feb.range)
        assertEquals(2, feb.done)
        assertEquals(RecurrencePeriod.MONTH, feb.period)
        // Leap year February and a 31-day month.
        assertEquals(LocalDate(2028, 2, 29), assertNotNull(periodProgress(rule, LocalDate(2028, 2, 1), emptySet())).range.end)
        val jan = assertNotNull(periodProgress(rule, LocalDate(2026, 1, 31), setOf(LocalDate(2026, 1, 31))))
        assertEquals(DateWindow(LocalDate(2026, 1, 1), LocalDate(2026, 1, 31)), jan.range)
        assertEquals(1, jan.done)
    }

    @Test
    fun periodProgressIsNullForFixedDayRules() {
        assertNull(periodProgress(null, mon, emptySet()))
        assertNull(periodProgress(Recurrence.Weekdays(setOf(DayOfWeek.MONDAY)), mon, emptySet()))
    }

    @Test
    fun activeRangeLimitsTheDays() {
        val task = repeating("a", null).copy(activeFrom = day(2), activeUntil = day(4))
        assertEquals(listOf(2, 3, 4), (0..6).filter { task.isDueOn(day(it), emptySet()) })
    }

    @Test
    fun tasksForDayRespectsRecurrenceOnlyForRepeatingChallenges() {
        val templates = listOf(
            repeating("daily", null),
            repeating("mondays", Recurrence.Weekdays(setOf(DayOfWeek.MONDAY))).copy(position = 1),
        )
        assertEquals(listOf("daily", "mondays"), tasksForDay(ScheduleMode.DAILY_REPEAT, templates, 0, mon, emptyList()).map { it.id })
        assertEquals(listOf("daily"), tasksForDay(ScheduleMode.DAILY_REPEAT, templates, 1, day(1), emptyList()).map { it.id })
        // A day-plan task keeps its day, whatever rule it carries.
        val plan = listOf(task("d1", dayIndex = 1).copy(recurrence = Recurrence.Weekdays(setOf(DayOfWeek.MONDAY))))
        assertEquals(listOf("d1"), tasksForDay(ScheduleMode.DAY_PLAN, plan, 1, day(1), emptyList()).map { it.id })
    }

    @Test
    fun dayPlanRepeatingTasksShowOnTheDaysTheirRuleFallsOn() {
        val plan = listOf(
            repeating("gym", Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))),
            repeating("run", Recurrence.TimesPerWeek(2)).copy(position = 1),
            task("d1", dayIndex = 1),
        )
        fun due(n: Int, completions: List<TaskCompletion> = emptyList()) =
            tasksForDay(ScheduleMode.DAY_PLAN, plan, n, day(n), completions).map { it.id }
        assertEquals(listOf("gym", "run"), due(0))
        assertEquals(listOf("run", "d1"), due(1), "the day's own to-do comes after the repeating tasks")
        assertEquals(listOf("gym", "run"), due(3))
        val twoRuns = listOf(done("run", day(0)), done("run", day(1)))
        assertEquals(listOf("gym"), due(3, twoRuns), "2× per week reached")
        assertEquals(listOf("gym", "run"), due(7, twoRuns), "a new week")
    }

    @Test
    fun dayPlanProgressCountsRepeatingTasks() {
        val plan = challenge(mode = ScheduleMode.DAY_PLAN) // two weeks from a Monday
        val templates = listOf(
            repeating("gym", Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))),
            repeating("run", Recurrence.TimesPerWeek(2)).copy(position = 1),
            task("d2", dayIndex = 2),
        )
        val p = participation(mon, day(13))
        val occurrences = occurrencesOf(plan, templates, p, listOf(done("run", day(1))), DateWindow(mon, day(13)))
        assertEquals(listOf(0, 3, 7, 10), occurrences.filter { it.task.id == "gym" }.map { mon.daysUntil(it.date) })
        // Week 1: one run done (Tue) and one missed on Sunday; week 2: two missed on Sunday.
        val runs = occurrences.filter { it.task.id == "run" }
        assertEquals(listOf(1, 6, 13, 13), runs.map { mon.daysUntil(it.date) })
        assertEquals(listOf(false, true, true, true), runs.map { it.missed })

        val completions = listOf(done("gym", day(0)), done("run", day(1)), done("d2", day(2)), done("gym", day(3)), done("run", day(4)))
        val progress = ProgressCalculator.calculate(plan, templates, p, completions, today = day(6))
        assertEquals(4 + 4 + 1, progress.total, "gym 4×, run 2× per week, d2 once")
        assertEquals(5, progress.dueTotal)
        assertEquals(5, progress.done)
        assertEquals(DayOutcome.REST, progress.days[5].outcome, "Saturday has nothing due")
        assertEquals(DayOutcome.REST, progress.days[6].outcome, "Sunday: the weekly runs are done, nothing missed")
        val streak = StreakCalculator.calculate(listOf(progress), today = day(6))
        assertEquals(5, streak.current, "Monday to Friday each had something done")
    }

    @Test
    fun dayPlanCatchUpCountsRepeatingTasks() {
        val plan = challenge(mode = ScheduleMode.DAY_PLAN)
        val task = repeating("write", Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)), target = 30)
        val p = participation(mon, day(13)).copy(catchUp = CatchUpMode.REST_OF_CHALLENGE)
        assertTrue(CatchUpPlanner.plan(plan, listOf(task), p, listOf(done("write", day(0), amount = 30)), today = day(2)).isEmpty)
        assertTrue(CatchUpPlanner.plan(plan, listOf(task), p, emptyList(), today = day(2)).extraByUnit.values.sum() > 0)
    }

    @Test
    fun plannedOccurrencesPerRule() {
        val twoWeeks = DateWindow(mon, day(13))
        assertEquals(14, plannedOccurrences(null, twoWeeks))
        assertEquals(4, plannedOccurrences(Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY)), twoWeeks))
        assertEquals(6, plannedOccurrences(Recurrence.TimesPerWeek(3), twoWeeks))
        // Saturday to Tuesday: 2 days of one week, 2 of the next.
        assertEquals(4, plannedOccurrences(Recurrence.TimesPerWeek(3), DateWindow(day(5), day(8))))
        assertEquals(5, plannedOccurrences(Recurrence.EveryNDays(3, mon), twoWeeks))
        assertEquals(3, plannedOccurrences(Recurrence.TimesPerMonth(3), DateWindow(LocalDate(2026, 2, 1), LocalDate(2026, 2, 28))))
    }

    // --- progress, streak and catch-up ---

    @Test
    fun weekdayRuleDoesNotCountOtherDaysAsMissed() {
        val task = repeating("gym", Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY)))
        val progress = ProgressCalculator.calculate(
            challenge(), listOf(task), participation(mon, day(13)), listOf(done("gym", day(0)), done("gym", day(3))), today = day(6),
        )
        assertEquals(4, progress.total)
        assertEquals(2, progress.dueTotal)
        assertEquals(100, progress.onTrackPercent)
        assertEquals(DayOutcome.ON_TIME, progress.days[0].outcome)
        assertEquals(DayOutcome.REST, progress.days[1].outcome, "Tuesday has nothing due")
        assertTrue(progress.days[1].isRestDay)
        assertEquals(0, progress.spread.missedDays)
    }

    @Test
    fun timesPerWeekOnlyMissesTheShortfallAtTheEndOfTheWeek() {
        val task = repeating("run", Recurrence.TimesPerWeek(3))
        // Week 1: done twice (Tue, Thu); week 2 is running.
        val completions = listOf(done("run", day(1)), done("run", day(3)), done("run", day(7)))
        val progress = ProgressCalculator.calculate(challenge(), listOf(task), participation(mon, day(13)), completions, today = day(9))
        assertEquals(6, progress.total, "3 per week over two weeks")
        assertEquals(DayOutcome.REST, progress.days[0].outcome, "Monday without a run isn't missed")
        assertEquals(DayOutcome.ON_TIME, progress.days[1].outcome)
        assertEquals(DayOutcome.MISSED, progress.days[6].outcome, "Sunday: one run short for the week")
        assertEquals(1, progress.days[6].total)
        assertEquals(DayOutcome.ON_TIME, progress.days[7].outcome)
        assertEquals(DayOutcome.REST, progress.days[9].outcome, "today, open but not required yet")
        // Due so far: 2 done + 1 missed in week 1, 1 done in week 2.
        assertEquals(4, progress.dueTotal)
        assertEquals(3, progress.done)
    }

    @Test
    fun timesPerWeekQuotaIsClippedToTheWindow() {
        val task = repeating("run", Recurrence.TimesPerWeek(3))
        // Joined on Saturday: only Saturday and Sunday of that week are in the window.
        val progress = ProgressCalculator.calculate(
            challenge(Timing.Fixed(day(5), day(6))), listOf(task), participation(day(5), day(6)), emptyList(), today = day(10),
        )
        assertEquals(2, progress.total)
        assertEquals(2, progress.days.last().total)
    }

    @Test
    fun streakIsNotBrokenByDaysWithoutDueTasks() {
        val task = repeating("gym", Recurrence.EveryNDays(2, mon))
        val completions = listOf(done("gym", day(0)), done("gym", day(2)), done("gym", day(4)))
        val progress = ProgressCalculator.calculate(challenge(), listOf(task), participation(mon, day(13)), completions, today = day(5))
        val streak = StreakCalculator.calculate(listOf(progress), today = day(5))
        assertEquals(3, streak.current)
        assertEquals(StreakDay.NEUTRAL, streak.days[day(1)])
        assertEquals(StreakDay.NEUTRAL, streak.days[day(5)], "today has nothing due")
    }

    @Test
    fun ongoingTimingRollsUpToToday() {
        val ongoing = challenge(Timing.Ongoing(mon))
        val window = assertNotNull(ongoing.timing.windowFor(day(2)))
        assertEquals(day(2), window.start)
        assertEquals(ONGOING_END, window.end)
        val p = participation(day(2), ONGOING_END)
        assertEquals(DateWindow(day(2), day(4)), ongoing.timing.trackedWindow(p, day(4)))
        assertEquals(DateWindow(day(2), day(2)), ongoing.timing.trackedWindow(p, day(0)), "not started yet")
        assertNull(Timing.Ongoing(mon).validate())
        assertEquals(0, Timing.Ongoing(mon).planDays)

        val progress = ProgressCalculator.calculate(
            ongoing, listOf(repeating("a", null)), p, listOf(done("a", day(2)), done("a", day(3)), done("a", day(4))), today = day(4),
        )
        assertEquals(3, progress.days.size)
        assertEquals(3, progress.total)
        assertEquals(ProgressStatus.ACTIVE, progress.status, "never finished, even with everything done")
    }

    @Test
    fun catchUpIgnoresDaysTheTaskIsNotDue() {
        val task = repeating("write", Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)), target = 30)
        val p = participation(mon, day(13)).copy(catchUp = CatchUpMode.REST_OF_CHALLENGE)
        // Monday done, Tuesday not due: nothing to catch up on Wednesday.
        val plan = CatchUpPlanner.plan(challenge(), listOf(task), p, listOf(done("write", day(0), amount = 30)), today = day(2))
        assertTrue(plan.isEmpty)
        // Monday skipped: Wednesday brings it back.
        val behind = CatchUpPlanner.plan(challenge(), listOf(task), p, emptyList(), today = day(2))
        assertTrue(behind.extraByUnit.values.sum() > 0)
    }

    @Test
    fun validation() {
        assertNull(Recurrence.TimesPerWeek(7).validate())
        assertNotNull(Recurrence.TimesPerWeek(8).validate())
        assertNotNull(Recurrence.TimesPerMonth(0).validate())
        assertNotNull(Recurrence.Weekdays(emptySet()).validate())
        assertNotNull(Recurrence.EveryNDays(0, mon).validate())
    }
}
