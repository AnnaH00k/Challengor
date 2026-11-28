package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import tech.hookin.challengor.model.CatchUpMode
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CatchUpTest {
    private val jan1 = LocalDate(2026, 1, 1)
    private fun day(n: Int) = jan1.plus(n, DateTimeUnit.DAY)

    private fun challenge(days: Int, mode: ScheduleMode = ScheduleMode.DAILY_REPEAT) = Challenge(
        id = "c1", creatorId = "u1", title = "Write", description = "", topics = emptyList(),
        visibility = Visibility.PUBLIC, scheduleMode = mode, timing = Timing.Relative(days), createdAt = 0, updatedAt = 0,
    )

    private val write = TaskTemplate("write", "c1", null, "Write", 0, updatedAt = 0, target = 1000, unit = "words")

    private fun log(n: Int, amount: Int) =
        TaskCompletion("p1", "write", day(n), done = amount > 0, updatedAt = 0, amount = amount)

    private fun tick(taskId: String, n: Int) = TaskCompletion("p1", taskId, day(n), done = true, updatedAt = 0)

    private fun plan(
        mode: CatchUpMode,
        completions: List<TaskCompletion>,
        today: Int,
        days: Int = 10,
        templates: List<TaskTemplate> = listOf(write),
        challenge: Challenge = challenge(days),
    ) = CatchUpPlanner.plan(
        challenge, templates, participation(jan1, day(days - 1)).copy(catchUp = mode), completions, day(today),
    )

    @Test
    fun offCarriesNothingOver() {
        assertTrue(plan(CatchUpMode.OFF, listOf(log(0, 0)), today = 1).isEmpty)
    }

    @Test
    fun nextDayGetsTheWholeShortfall() {
        assertEquals(mapOf("words" to 400), plan(CatchUpMode.NEXT_DAY, listOf(log(0, 600)), today = 1).extraByUnit)
    }

    @Test
    fun nextWeekSpreadsOverSevenDays() {
        assertEquals(100, plan(CatchUpMode.NEXT_WEEK, listOf(log(0, 300)), today = 1).extraByUnit["words"])
        // Day 2 paid its share, the rest is spread over the six days left.
        assertEquals(100, plan(CatchUpMode.NEXT_WEEK, listOf(log(0, 300), log(1, 1100)), today = 2).extraByUnit["words"])
    }

    @Test
    fun whatIsLeftAfterTheWeekIsDueAtOnce() {
        val logs = listOf(log(0, 300)) + (1..7).map { log(it, 1000) }
        assertEquals(700, plan(CatchUpMode.NEXT_WEEK, logs, today = 8).extraByUnit["words"])
    }

    @Test
    fun restOfChallengeSpreadsEvenly() {
        assertEquals(100, plan(CatchUpMode.REST_OF_CHALLENGE, listOf(log(0, 100)), today = 1).extraByUnit["words"])
    }

    @Test
    fun workingAheadCancelsTheDebt() {
        assertTrue(plan(CatchUpMode.NEXT_DAY, listOf(log(0, 1500), log(1, 500)), today = 2).isEmpty, "buffer from day 1")
        assertTrue(plan(CatchUpMode.NEXT_DAY, listOf(log(0, 500), log(1, 1500)), today = 2).isEmpty, "made up on day 2")
    }

    @Test
    fun spreadingStopsAtTheEndOfTheWindow() {
        assertEquals(300, plan(CatchUpMode.NEXT_WEEK, listOf(log(0, 400)), today = 1, days = 3).extraByUnit["words"])
    }

    @Test
    fun checkboxTasksNeverComeBack() {
        val templates = listOf(
            TaskTemplate("a", "c1", null, "A", 0, updatedAt = 0),
            TaskTemplate("b", "c1", null, "B", 1, updatedAt = 0),
        )
        assertTrue(plan(CatchUpMode.NEXT_DAY, listOf(tick("a", 1)), today = 2, templates = templates).isEmpty)
    }

    @Test
    fun dayPlanOnlyCountsDaysWithThatUnit() {
        val templates = listOf(0, 2, 4).map {
            TaskTemplate("w$it", "c1", it, "Write", 0, updatedAt = 0, target = 1000, unit = "words")
        }
        val challenge = challenge(5, ScheduleMode.DAY_PLAN)
        fun extraOn(today: Int) = plan(
            CatchUpMode.REST_OF_CHALLENGE, emptyList(), today = today, days = 5, templates = templates, challenge = challenge,
        ).extraByUnit["words"]
        assertEquals(null, extraOn(1), "nothing to write on day 2")
        assertEquals(500, extraOn(2), "1000 missed, spread over day 3 and day 5")
    }
}
