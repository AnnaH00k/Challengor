package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import tech.hookin.challengor.model.CatchUpMode
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** A timed goal needs its minutes every day while catch-up is off; one long day doesn't finish it. */
class DailyTimeTargetTest {
    private val jan1 = LocalDate(2026, 1, 1)
    private fun day(n: Int) = jan1.plus(n, DateTimeUnit.DAY)
    private val challenge = Challenge(
        id = "c1", creatorId = "u1", title = "Code", description = "", topics = emptyList(),
        visibility = Visibility.PUBLIC, scheduleMode = ScheduleMode.DAILY_REPEAT,
        timing = Timing.Fixed(jan1, day(2)), createdAt = 0, updatedAt = 0,
    )
    private val code = task("t", null).copy(target = 24, unit = TIME_UNIT, timed = true)
    private val words = task("w", null).copy(target = 24, unit = "words")

    private fun logged(taskId: String, date: LocalDate, amount: Int) =
        TaskCompletion("p1", taskId, date, done = amount > 0, updatedAt = 0, amount = amount)

    private fun calc(vararg completions: TaskCompletion, catchUp: CatchUpMode = CatchUpMode.OFF, today: LocalDate = day(2), timed: Boolean = true) =
        ProgressCalculator.calculate(
            challenge,
            listOf(if (timed) code else words),
            participation(jan1, day(2)).copy(catchUp = catchUp),
            completions.toList(),
            today,
        )

    @Test
    fun oneLongDayDoesNotFinishATimedChallenge() {
        val progress = calc(logged("t", jan1, 200))
        assertFalse(progress.isSuccess)
        assertEquals(24, progress.goals.single().achieved)
        assertEquals(33, progress.percent)
        assertEquals(listOf(DayOutcome.ON_TIME, DayOutcome.MISSED, DayOutcome.OPEN), progress.days.map { it.outcome })
        // The day itself still shows what was tracked.
        assertEquals(200, progress.days.first().amounts.values.single())
    }

    @Test
    fun everyDayReachedIsASuccess() {
        val progress = calc(logged("t", jan1, 30), logged("t", day(1), 24), logged("t", day(2), 24))
        assertTrue(progress.isSuccess)
    }

    @Test
    fun withCatchUpOnExtraMinutesMakeUpOtherDays() {
        val progress = calc(logged("t", jan1, 200), catchUp = CatchUpMode.NEXT_DAY)
        assertEquals(200, progress.goals.single().achieved)
        assertTrue(progress.isSuccess)
    }

    @Test
    fun wordsStillAddUpOverTheChallenge() {
        val progress = calc(logged("w", jan1, 200), timed = false)
        assertEquals(200, progress.goals.single().achieved)
        assertTrue(progress.isSuccess)
    }
}
