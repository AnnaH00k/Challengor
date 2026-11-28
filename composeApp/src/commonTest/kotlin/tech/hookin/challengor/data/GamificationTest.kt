package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import tech.hookin.challengor.domain.Badge
import tech.hookin.challengor.domain.BadgeStatus
import tech.hookin.challengor.domain.StreakDay
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.DayNote
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.MAX_STREAK_FREEZES
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.StreakFreeze
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GamificationTest {
    private val utc = TimeZone.UTC

    /** Thursday, 1 January 2026. */
    private val jan1 = LocalDate(2026, 1, 1)
    private fun day(n: Int) = jan1.plus(n - 1, DateTimeUnit.DAY)
    private fun millis(n: Int) = day(n).toEpochDays() * 86_400_000L + 3_600_000L

    private fun challenge(id: String, creator: String = "other") = Challenge(
        id = id, creatorId = creator, title = id, description = "", topics = emptyList(),
        visibility = Visibility.PUBLIC, scheduleMode = ScheduleMode.DAILY_REPEAT, timing = Timing.Relative(30),
        createdAt = millis(1), updatedAt = 0,
    )

    private fun task(challengeId: String) = TaskTemplate("t-$challengeId", challengeId, null, "Do it", 0, updatedAt = 0)

    private fun participation(id: String, challengeId: String, start: Int, end: Int, left: Boolean = false, updated: Int = start) =
        Participation(id, challengeId, "me", day(start), day(end), joinedAt = millis(start), updatedAt = millis(updated), left = left)

    private fun ticks(participationId: String, challengeId: String, vararg days: Int) =
        days.map { TaskCompletion(participationId, "t-$challengeId", day(it), done = true, updatedAt = millis(it)) }

    private fun List<BadgeStatus>.of(badge: Badge) = first { it.badge == badge }

    /** Jan 1–3 all done in c1; Jan 5–6 done in c2, then Jan 7–9 missed. Weekly freezes apply until Jan 20. */
    private val state = LocalState(
        challenges = listOf(challenge("c1"), challenge("c2"), challenge("mine", creator = "me")),
        tasks = listOf(task("c1"), task("c2"), task("mine")),
        participations = listOf(participation("p1", "c1", 1, 3), participation("p2", "c2", 5, 9)),
        completions = ticks("p1", "c1", 1, 2, 3) + ticks("p2", "c2", 5, 6),
        notes = (1..3).map { DayNote("p1", day(it), "Note $it", updatedAt = 0) } +
            DayNote("p2", day(5), "  ", updatedAt = 0) +
            DayNote("p2", day(6), "Gone", updatedAt = 0, deleted = true) +
            DayNote("someone-else", day(6), "Not mine", updatedAt = 0),
        photos = listOf(
            ProgressPhoto("ph1", "p1", day(2), null, null, 1, 1, createdAt = 0, updatedAt = 0),
            ProgressPhoto("ph2", "p2", day(5), null, null, 1, 1, createdAt = 0, updatedAt = 0, deleted = true),
        ),
        adFreezesSince = day(20),
    )

    @Test
    fun streakRunsAcrossChallengesWithNeutralGapsAndAFreeze() {
        val info = state.streakOf("me", today = day(10), timeZone = utc)
        assertEquals(StreakDay.NEUTRAL, info.days[day(4)] ?: StreakDay.NEUTRAL, "no challenge on Jan 4")
        assertEquals(StreakDay.FROZEN, info.days[day(7)])
        assertEquals(StreakDay.MISSED, info.days[day(8)])
        assertEquals(0, info.current)
        assertEquals(5, info.longest)
    }

    @Test
    fun afterTheSwitchOnlyTheUsersEarnedFreezesBridgeMisses() {
        val switched = state.copy(
            adFreezesSince = day(1),
            streakFreezes = listOf(
                StreakFreeze("f1", "me", earnedOn = day(2)),
                StreakFreeze("f2", "someone-else", earnedOn = day(2)),
            ),
        )
        val info = switched.streakOf("me", today = day(10), timeZone = utc)
        assertEquals(StreakDay.FROZEN, info.days[day(7)])
        assertEquals(StreakDay.MISSED, info.days[day(8)])
        assertEquals(0, info.freezesAvailable)

        val none = state.copy(adFreezesSince = day(1)).streakOf("me", today = day(10), timeZone = utc)
        assertEquals(StreakDay.MISSED, none.days[day(7)])
    }

    @Test
    fun earningFreezesStopsAtTwoAndStartsAgainOnceOneIsUsed() {
        val clock = FakeClock(day(5))
        val app = testContainer(clock = clock)
        app.store.update { state.copy(adFreezesSince = day(1)) }

        assertTrue(app.gamification.earnFreeze("me"))
        assertTrue(app.gamification.earnFreeze("me"))
        assertFalse(app.gamification.earnFreeze("me"), "at most $MAX_STREAK_FREEZES")
        assertEquals(2, app.store.current.streakOf("me", clock.today(), utc).freezesAvailable)
        assertEquals(listOf(day(5), day(5)), app.store.current.streakFreezes.map { it.earnedOn })

        // Jan 7 is missed and uses one, so another can be earned.
        clock.advanceDays(3)
        assertEquals(1, app.store.current.streakOf("me", clock.today(), utc).freezesAvailable)
        assertTrue(app.gamification.earnFreeze("me"))
        assertFalse(app.gamification.earnFreeze("me"))
    }

    @Test
    fun streakIsOngoingWhileTodayIsOpen() {
        val info = state.streakOf("me", today = day(7), timeZone = utc)
        assertEquals(5, info.current)
        assertTrue(info.todayOpen)
        assertFalse(info.freezeUsedThisWeek)
    }

    @Test
    fun daysAfterLeavingDoNotBreakTheStreak() {
        val left = state.copy(
            participations = state.participations.map {
                if (it.id == "p2") it.copy(left = true, updatedAt = millis(7)) else it
            },
        )
        val info = left.streakOf("me", today = day(10), timeZone = utc)
        assertEquals(5, info.current)
        assertTrue(info.days.keys.none { it >= day(7) })
    }

    @Test
    fun badgesFromTheState() {
        val badges = state.badgesOf("me", today = day(10), timeZone = utc)
        assertTrue(badges.of(Badge.FIRST_STEP).earned)
        assertEquals(day(1), badges.of(Badge.FIRST_STEP).earnedOn)
        assertEquals(2, badges.of(Badge.FIRST_STEP).count)

        assertTrue(badges.of(Badge.FINISHER_1).earned, "c1 was completed")
        assertEquals(day(3), badges.of(Badge.FINISHER_1).earnedOn)
        assertTrue(badges.of(Badge.FLAWLESS).earned)
        assertEquals(1, badges.of(Badge.FINISHER_5).count, "c2 wasn't completed")

        assertEquals(5, badges.of(Badge.STREAK_7).count)
        assertFalse(badges.of(Badge.STREAK_7).earned)

        assertEquals(3, badges.of(Badge.DIARIST_10).count, "blank, deleted and other people's notes don't count")
        assertEquals(1, badges.of(Badge.SHUTTERBUG_10).count, "deleted photos don't count")

        assertTrue(badges.of(Badge.CREATOR).earned)
        assertEquals(day(1), badges.of(Badge.CREATOR).earnedOn)
    }

    @Test
    fun anOpenBoxMeansNeitherCompletedNorFlawless() {
        // Jan 3 of c1 was left open.
        val notAll = state.copy(completions = ticks("p1", "c1", 1, 2))
        val badges = notAll.badgesOf("me", today = day(10), timeZone = utc)
        assertFalse(badges.of(Badge.FINISHER_1).earned)
        assertFalse(badges.of(Badge.FLAWLESS).earned)
    }

    @Test
    fun aGoalReachedBySpreadingIsCompletedButNotFlawless() {
        val pages = TaskTemplate("t-read", "read", null, "Read", 0, updatedAt = 0, target = 10, unit = "pages")
        val spread = LocalState(
            challenges = listOf(challenge("read")),
            tasks = listOf(pages),
            participations = listOf(participation("p3", "read", 12, 13)),
            completions = listOf(
                TaskCompletion("p3", "t-read", day(12), done = false, updatedAt = millis(12), amount = 0),
                TaskCompletion("p3", "t-read", day(13), done = true, updatedAt = millis(13), amount = 20),
            ),
        )
        val badges = spread.badgesOf("me", today = day(14), timeZone = utc)
        assertTrue(badges.of(Badge.FINISHER_1).earned)
        assertFalse(badges.of(Badge.FLAWLESS).earned)
    }

    @Test
    fun newUserHasNothing() {
        val badges = LocalState().badgesOf("me", today = day(1), timeZone = utc)
        assertTrue(badges.none { it.earned })
        assertEquals(0, LocalState().streakOf("me", day(1), utc).current)
    }

    @Test
    fun seenBadgesAreRememberedAcrossRestarts() {
        val settings = MapSettings()
        val preferences = AppPreferences(settings)
        assertNull(preferences.seenBadges("me").value, "not checked yet")
        preferences.markBadgesSeen("me", listOf(Badge.FIRST_STEP.id))
        preferences.markBadgesSeen("me", listOf(Badge.CREATOR.id, Badge.FIRST_STEP.id))
        assertEquals(setOf("FIRST_STEP", "CREATOR"), preferences.seenBadges("me").value)
        assertEquals(setOf("FIRST_STEP", "CREATOR"), AppPreferences(settings).seenBadges("me").value, "read back after restart")
        assertNull(preferences.seenBadges("someone else").value, "kept per user")
    }
}
