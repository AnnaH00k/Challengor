package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Consistent vs. reaching the goal by spreading missed work over other days. */
class SpreadStatsTest {
    private val jan1 = LocalDate(2026, 1, 1)
    private fun day(n: Int) = jan1.plus(n, DateTimeUnit.DAY)
    private val dayMillis = 86_400_000L

    private val challenge = Challenge(
        id = "c1", creatorId = "u1", title = "Write", description = "", topics = emptyList(),
        visibility = Visibility.PUBLIC, scheduleMode = ScheduleMode.DAILY_REPEAT, timing = Timing.Relative(3),
        createdAt = 0, updatedAt = 0,
    )
    private val write = TaskTemplate("write", "c1", null, "Write", 0, updatedAt = 0, target = 1000, unit = "words")
    private val stretch = TaskTemplate("stretch", "c1", null, "Stretch", 0, updatedAt = 0)
    private val yoga = TaskTemplate("yoga", "c1", null, "Yoga", 1, updatedAt = 0)

    private fun log(n: Int, amount: Int) =
        TaskCompletion("p1", "write", day(n), done = amount > 0, updatedAt = day(n).toEpochDays() * dayMillis, amount = amount)

    private fun tick(n: Int, tickedOn: Int = n, taskId: String = "stretch") =
        TaskCompletion("p1", taskId, day(n), done = true, updatedAt = day(tickedOn).toEpochDays() * dayMillis + 1000)

    private fun calc(completions: List<TaskCompletion>, today: Int, templates: List<TaskTemplate> = listOf(write)) =
        ProgressCalculator.calculate(challenge, templates, participation(jan1, day(2)), completions, day(today))

    @Test
    fun everyDayOnTimeIsConsistent() {
        val progress = calc(listOf(log(0, 1000), log(1, 1200), log(2, 1000)), today = 2)
        assertTrue(progress.spread.isConsistent)
        assertEquals(3, progress.spread.onTimeDays)
        assertEquals(3, progress.spread.longestOnTimeStreak)
        assertEquals(3, progress.spread.currentOnTimeStreak)
    }

    @Test
    fun aShortDayMadeUpLaterIsSpread() {
        val progress = calc(listOf(log(0, 500), log(1, 1500), log(2, 1000)), today = 2)
        assertTrue(progress.isSuccess)
        assertFalse(progress.spread.isConsistent)
        assertEquals(1, progress.spread.spreadDays)
        assertEquals(mapOf("words" to 500L), progress.spread.amountSpread)
        assertEquals(DayOutcome.SPREAD, progress.days[0].outcome)
        assertTrue(progress.days[0].wasSpread)
        assertEquals(2, progress.spread.currentOnTimeStreak)
    }

    @Test
    fun workingAheadCoversALaterShortDayAsSpread() {
        val progress = calc(listOf(log(0, 2000), log(1, 0)), today = 2)
        assertEquals(DayOutcome.SPREAD, progress.days[1].outcome)
    }

    @Test
    fun aPartlyDoneDayIsSpread() {
        val progress = calc(listOf(log(0, 500), log(1, 1000)), today = 2)
        assertEquals(listOf(DayOutcome.SPREAD, DayOutcome.ON_TIME, DayOutcome.OPEN), progress.days.map { it.outcome })
        assertEquals(1, progress.spread.spreadDays)
        assertEquals(emptyMap(), progress.spread.amountSpread, "nothing was made up on other days")
    }

    @Test
    fun aDayWithNothingDoneIsMissed() {
        val progress = calc(listOf(log(0, 0), log(1, 1000)), today = 2)
        assertEquals(listOf(DayOutcome.MISSED, DayOutcome.ON_TIME, DayOutcome.OPEN), progress.days.map { it.outcome })
        assertEquals(1, progress.spread.missedDays)
        assertEquals(1, progress.spread.currentOnTimeStreak, "an unfinished today doesn't break the streak")
    }

    @Test
    fun aBoxTickedOnALaterDayIsOnTime() {
        val progress = calc(listOf(tick(0, tickedOn = 1), tick(1), tick(2)), today = 2, templates = listOf(stretch))
        assertEquals(DayOutcome.ON_TIME, progress.days[0].outcome, "just a forgotten tick")
        assertTrue(progress.spread.isConsistent)
    }

    @Test
    fun boxesCanOnlyBePartlyDoneNotSpread() {
        val progress = calc(listOf(tick(0)), today = 2, templates = listOf(stretch, yoga))
        assertEquals(listOf(DayOutcome.PARTLY_DONE, DayOutcome.MISSED, DayOutcome.OPEN), progress.days.map { it.outcome })
        assertEquals(1, progress.spread.partlyDoneDays)
        assertEquals(0, progress.spread.spreadDays)
        assertEquals(0, progress.spread.currentOnTimeStreak)
    }

    @Test
    fun boxesDoneAndAmountShortIsSpread() {
        val progress = calc(listOf(tick(0), log(0, 500)), today = 1, templates = listOf(stretch, write))
        assertEquals(DayOutcome.SPREAD, progress.days[0].outcome)
    }

    @Test
    fun boxesDoneButNothingWrittenIsPartlyDone() {
        val progress = calc(listOf(tick(0)), today = 1, templates = listOf(stretch, write))
        assertEquals(DayOutcome.PARTLY_DONE, progress.days[0].outcome)
    }

    @Test
    fun anOpenBoxIsPartlyDoneEvenIfTheAmountWasSpread() {
        val progress = calc(listOf(log(0, 500)), today = 1, templates = listOf(stretch, write))
        assertEquals(DayOutcome.PARTLY_DONE, progress.days[0].outcome)
    }
}
