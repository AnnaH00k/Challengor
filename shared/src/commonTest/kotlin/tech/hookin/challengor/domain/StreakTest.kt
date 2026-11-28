package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import tech.hookin.challengor.domain.DayOutcome.MISSED
import tech.hookin.challengor.domain.DayOutcome.ON_TIME
import tech.hookin.challengor.domain.DayOutcome.OPEN
import tech.hookin.challengor.domain.DayOutcome.PARTLY_DONE
import tech.hookin.challengor.domain.DayOutcome.REST
import tech.hookin.challengor.domain.DayOutcome.SPREAD
import tech.hookin.challengor.domain.DayOutcome.UPCOMING
import tech.hookin.challengor.model.MAX_STREAK_FREEZES
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The overall streak: any challenge done counts, today open is fine. Missed days are bridged by one
 * freeze per ISO week before the switch to earned freezes, and by earned freezes after it.
 */
class StreakTest {
    /** A Monday. */
    private val mon = LocalDate(2026, 11, 23)
    private fun day(n: Int) = mon.plus(n, DateTimeUnit.DAY)

    /** A challenge whose day [start] + i has outcome `outcomes[i]`. */
    private fun challenge(start: Int, vararg outcomes: DayOutcome) = ChallengeProgress(
        total = 0, credited = 0f, dueTotal = 0, dueCredited = 0f, status = ProgressStatus.ACTIVE,
        days = outcomes.mapIndexed { i, outcome ->
            DayProgress(date = day(start + i), dayIndex = i, total = if (outcome == REST) 0 else 1, done = 0, outcome = outcome)
        },
    )

    /**
     * [earned] are the days freezes were earned on. Weekly freezes apply before day [weeklyUntil];
     * by default that is far ahead, so the older tests below check the weekly rule.
     */
    private fun calc(
        vararg progresses: ChallengeProgress,
        today: Int,
        earned: List<Int> = emptyList(),
        weeklyUntil: Int? = 100,
    ) = StreakCalculator.calculate(progresses.toList(), day(today), earned.map(::day), weeklyUntil?.let(::day))

    @Test
    fun noChallengesMeansNoStreak() {
        val info = StreakCalculator.calculate(emptyList(), mon)
        assertEquals(0, info.current)
        assertEquals(0, info.longest)
        assertFalse(info.todayDone)
        assertFalse(info.freezeUsedThisWeek)
        assertEquals(0, info.freezesAvailable)
        assertTrue(info.canEarnFreeze)
        assertTrue(info.days.isEmpty())
    }

    @Test
    fun doneDaysInARowCountUpToToday() {
        val info = calc(challenge(0, ON_TIME, ON_TIME, ON_TIME), today = 2)
        assertEquals(3, info.current)
        assertEquals(3, info.longest)
        assertTrue(info.todayDone)
        assertFalse(info.atRisk)
    }

    @Test
    fun todayStillOpenDoesNotBreakTheStreak() {
        val info = calc(challenge(0, ON_TIME, ON_TIME, OPEN), today = 2)
        assertEquals(2, info.current)
        assertFalse(info.todayDone)
        assertTrue(info.todayOpen)
        assertTrue(info.atRisk)
        assertEquals(StreakDay.OPEN, info.days[day(2)])
        assertFalse(info.freezeUsedThisWeek, "an open today needs no freeze")
    }

    @Test
    fun oneDoneChallengeIsEnoughEvenIfAnotherWasMissed() {
        val info = calc(
            challenge(0, ON_TIME, MISSED, ON_TIME),
            challenge(0, MISSED, ON_TIME, PARTLY_DONE),
            today = 2,
        )
        assertEquals(3, info.current)
        assertFalse(info.freezeUsedThisWeek)
    }

    @Test
    fun firstMissOfTheWeekIsFrozenAndKeepsTheStreak() {
        val info = calc(challenge(0, ON_TIME, ON_TIME, MISSED, ON_TIME), today = 3)
        assertEquals(StreakDay.FROZEN, info.days[day(2)])
        assertEquals(3, info.current, "the frozen day keeps the streak but doesn't add to it")
        assertTrue(info.freezeUsedThisWeek)
    }

    @Test
    fun secondMissInTheSameWeekResets() {
        val info = calc(challenge(0, ON_TIME, MISSED, ON_TIME, MISSED, ON_TIME), today = 4)
        assertEquals(StreakDay.FROZEN, info.days[day(1)])
        assertEquals(StreakDay.MISSED, info.days[day(3)])
        assertEquals(1, info.current)
        assertEquals(2, info.longest)
    }

    @Test
    fun twoMissesInARowResetEvenWithAFreeze() {
        val info = calc(challenge(0, ON_TIME, ON_TIME, MISSED, MISSED, OPEN), today = 4)
        assertEquals(StreakDay.FROZEN, info.days[day(2)])
        assertEquals(StreakDay.MISSED, info.days[day(3)])
        assertEquals(0, info.current)
        assertEquals(2, info.longest)
        assertFalse(info.atRisk, "nothing left to lose")
    }

    @Test
    fun missesOnSundayAndTheNextMondayUseOneFreezeOfEachWeek() {
        // Fri, Sat done, Sun missed, Mon missed, Tue done.
        val info = calc(challenge(4, ON_TIME, ON_TIME, MISSED, MISSED, ON_TIME), today = 8)
        assertEquals(StreakDay.FROZEN, info.days[day(6)], "Sunday uses last week's freeze")
        assertEquals(StreakDay.FROZEN, info.days[day(7)], "Monday uses the new week's freeze")
        assertEquals(3, info.current)
        assertTrue(info.freezeUsedThisWeek)
    }

    @Test
    fun aNewWeekBringsTheFreezeBack() {
        // Week 1: freeze used Tuesday. Week 2: another miss on Wednesday is bridged again.
        val info = calc(
            challenge(0, ON_TIME, MISSED, ON_TIME, ON_TIME, ON_TIME, ON_TIME, ON_TIME, ON_TIME, ON_TIME, MISSED, OPEN),
            today = 10,
        )
        assertEquals(StreakDay.FROZEN, info.days[day(1)])
        assertEquals(StreakDay.FROZEN, info.days[day(9)])
        assertEquals(8, info.current)
        assertTrue(info.freezeUsedThisWeek)
    }

    @Test
    fun freezeFromLastWeekDoesNotShowThisWeek() {
        val info = calc(challenge(5, ON_TIME, MISSED, ON_TIME), today = 7)
        assertEquals(StreakDay.FROZEN, info.days[day(6)])
        assertFalse(info.freezeUsedThisWeek)
        assertEquals(2, info.current)
    }

    @Test
    fun withoutFreezesEveryMissResets() {
        val info = calc(challenge(0, ON_TIME, MISSED, ON_TIME), today = 2, weeklyUntil = null)
        assertEquals(StreakDay.MISSED, info.days[day(1)])
        assertEquals(1, info.current)
        assertEquals(0, info.freezesAvailable)
    }

    @Test
    fun weeklyFreezesStopAtTheCutover() {
        // Missed Tuesday (before the switch on Wednesday) is bridged; missed Thursday is not.
        val info = calc(challenge(0, ON_TIME, MISSED, ON_TIME, MISSED, ON_TIME), today = 4, weeklyUntil = 2)
        assertEquals(StreakDay.FROZEN, info.days[day(1)])
        assertEquals(StreakDay.MISSED, info.days[day(3)])
        assertEquals(1, info.current)
    }

    @Test
    fun afterTheCutoverAnEarnedFreezeBridgesAMiss() {
        // The weekly freeze of this week was never used, but it doesn't count any more.
        val info = calc(challenge(0, ON_TIME, ON_TIME, MISSED, ON_TIME), today = 3, earned = listOf(0), weeklyUntil = 0)
        assertEquals(StreakDay.FROZEN, info.days[day(2)])
        assertEquals(3, info.current)
        assertTrue(info.freezeUsedThisWeek)
        assertEquals(0, info.freezesAvailable)
    }

    @Test
    fun earnedFreezesAreUsedOldestFirstAndTheRestStaysAvailable() {
        // Earned on day 0, 3 and 5; a miss on day 4 uses the one of day 0, not the newer one of day 3.
        val info = calc(
            challenge(0, ON_TIME, ON_TIME, ON_TIME, ON_TIME, MISSED, ON_TIME, MISSED, ON_TIME),
            today = 7,
            earned = listOf(5, 0, 3),
            weeklyUntil = 0,
        )
        assertEquals(StreakDay.FROZEN, info.days[day(4)])
        assertEquals(StreakDay.FROZEN, info.days[day(6)])
        assertEquals(6, info.current)
        assertEquals(1, info.freezesAvailable)
        assertTrue(info.canEarnFreeze)
    }

    @Test
    fun aFreezeEarnedAfterTheMissedDayDoesNotBridgeIt() {
        val info = calc(challenge(0, ON_TIME, ON_TIME, MISSED, ON_TIME), today = 3, earned = listOf(3), weeklyUntil = 0)
        assertEquals(StreakDay.MISSED, info.days[day(2)])
        assertEquals(1, info.current)
        assertEquals(1, info.freezesAvailable, "the freeze is kept for a later miss")
    }

    @Test
    fun aFreezeEarnedOnTheMissedDayItselfBridgesIt() {
        val info = calc(challenge(0, ON_TIME, MISSED, ON_TIME), today = 2, earned = listOf(1), weeklyUntil = 0)
        assertEquals(StreakDay.FROZEN, info.days[day(1)])
        assertEquals(2, info.current)
    }

    @Test
    fun earnedFreezesAreNotSpentWithoutAStreak() {
        val info = calc(challenge(0, MISSED, MISSED, ON_TIME, MISSED, OPEN), today = 4, earned = listOf(0, 0), weeklyUntil = 0)
        assertEquals(StreakDay.MISSED, info.days[day(0)])
        assertEquals(StreakDay.MISSED, info.days[day(1)])
        assertEquals(StreakDay.FROZEN, info.days[day(3)])
        assertEquals(1, info.current)
        assertEquals(1, info.freezesAvailable)
    }

    @Test
    fun twoMissesInARowUseTwoEarnedFreezes() {
        val info = calc(challenge(0, ON_TIME, MISSED, MISSED, ON_TIME), today = 3, earned = listOf(0, 0), weeklyUntil = 0)
        assertEquals(StreakDay.FROZEN, info.days[day(1)])
        assertEquals(StreakDay.FROZEN, info.days[day(2)])
        assertEquals(2, info.current)
        assertEquals(0, info.freezesAvailable)
    }

    @Test
    fun noMoreFreezesCanBeEarnedAtTheCap() {
        val info = calc(challenge(0, ON_TIME), today = 0, earned = listOf(0, 0), weeklyUntil = 0)
        assertEquals(MAX_STREAK_FREEZES, info.freezesAvailable)
        assertFalse(info.canEarnFreeze)
        assertEquals(2, StreakInfo.empty(day(0), freezesAvailable = 2).freezesAvailable)
    }

    @Test
    fun noFreezeIsSpentWithoutAStreak() {
        val info = calc(challenge(0, MISSED, ON_TIME, MISSED, ON_TIME), today = 3)
        assertEquals(StreakDay.MISSED, info.days[day(0)])
        assertEquals(StreakDay.FROZEN, info.days[day(2)], "the freeze was still there for the real streak")
        assertEquals(2, info.current)
    }

    @Test
    fun spreadAndPartlyDoneDaysAreNotDone() {
        val info = calc(challenge(0, ON_TIME, SPREAD, PARTLY_DONE, ON_TIME), today = 3)
        assertEquals(StreakDay.FROZEN, info.days[day(1)])
        assertEquals(StreakDay.MISSED, info.days[day(2)])
        assertEquals(1, info.current)
    }

    @Test
    fun restDaysAndDaysWithoutChallengesAreNeutral() {
        // Done Mon, rest Tue, nothing at all Wed–Thu, done Fri.
        val info = calc(challenge(0, ON_TIME, REST), challenge(4, ON_TIME), today = 4)
        assertEquals(StreakDay.NEUTRAL, info.days[day(1)])
        assertNull(info.days[day(2)])
        assertEquals(2, info.current)
        assertFalse(info.freezeUsedThisWeek)
    }

    @Test
    fun todayWithOnlyRestIsNeutralAndKeepsTheStreak() {
        val info = calc(challenge(0, ON_TIME, ON_TIME, REST), today = 2)
        assertEquals(StreakDay.NEUTRAL, info.days[day(2)])
        assertEquals(2, info.current)
        assertFalse(info.todayDone)
        assertFalse(info.atRisk)
    }

    @Test
    fun daysAfterTodayAreIgnored() {
        val info = calc(challenge(0, ON_TIME, OPEN, UPCOMING, UPCOMING), today = 1)
        assertEquals(setOf(day(0), day(1)), info.days.keys)
        assertEquals(1, info.current)
    }

    @Test
    fun longestIsKeptAfterAResetAndMilestonesTellWhenEachLengthWasReached() {
        val info = calc(
            challenge(0, ON_TIME, ON_TIME, ON_TIME, MISSED, MISSED, ON_TIME, ON_TIME, ON_TIME, ON_TIME),
            today = 8,
        )
        assertEquals(4, info.current)
        assertEquals(4, info.longest)
        assertEquals(listOf(day(0), day(1), day(2), day(8)), info.milestones)

        val shorter = calc(challenge(0, ON_TIME, ON_TIME, ON_TIME, MISSED, MISSED, ON_TIME), today = 5)
        assertEquals(1, shorter.current)
        assertEquals(3, shorter.longest)
    }

    @Test
    fun weekRunsMondayToSundayWithDaysAheadLeftEmpty() {
        val info = calc(challenge(0, ON_TIME, MISSED, ON_TIME, OPEN), today = 3)
        val week = info.week
        assertEquals(7, week.size)
        assertEquals(mon, week.first().first)
        assertEquals(day(6), week.last().first)
        assertEquals(
            listOf(StreakDay.DONE, StreakDay.FROZEN, StreakDay.DONE, StreakDay.OPEN, null, null, null),
            week.map { it.second },
        )
    }

    @Test
    fun weekStartIsMonday() {
        assertEquals(mon, weekStart(mon))
        assertEquals(mon, weekStart(day(6)))
        assertEquals(day(7), weekStart(day(7)))
    }

    @Test
    fun weekOfAPastDateShowsThatWeek() {
        // Last week: done, missed (frozen), done; this week: done, today open.
        val info = calc(challenge(-7, ON_TIME, MISSED, ON_TIME, REST, REST, REST, REST, ON_TIME, OPEN), today = 1)

        val lastWeek = info.weekOf(day(-5))

        assertEquals(day(-7), lastWeek.first().first)
        assertEquals(StreakDay.DONE, lastWeek[0].second)
        assertEquals(StreakDay.FROZEN, lastWeek[1].second)
        assertEquals(StreakDay.DONE, lastWeek[2].second)
        assertEquals(1, info.freezesUsedInWeekOf(day(-5)))
        assertEquals(0, info.freezesUsedInWeekOf(day(0)))
        assertEquals(info.week, info.weekOf(day(1)))
    }

    @Test
    fun weekOfAFutureDateHasOnlyDaysAhead() {
        val info = calc(challenge(0, ON_TIME, OPEN), today = 1)

        val nextWeek = info.weekOf(day(9))

        assertEquals(day(7), nextWeek.first().first)
        assertTrue(nextWeek.all { it.second == null })
    }
}
