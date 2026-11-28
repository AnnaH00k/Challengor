package tech.hookin.challengor.domain

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BadgeTest {
    private fun day(n: Int) = LocalDate(2026, 1, n)
    private fun List<BadgeStatus>.of(badge: Badge) = first { it.badge == badge }

    @Test
    fun nothingDoneMeansNothingEarned() {
        val statuses = BadgeCalculator.evaluate(BadgeFacts())
        assertEquals(Badge.entries.size, statuses.size)
        assertTrue(statuses.none { it.earned })
        assertTrue(statuses.all { it.progress == 0f && it.earnedOn == null })
    }

    @Test
    fun statusesFollowDeclarationOrder() {
        assertEquals(Badge.entries, BadgeCalculator.evaluate(BadgeFacts()).map { it.badge })
    }

    @Test
    fun singleStepBadges() {
        val statuses = BadgeCalculator.evaluate(BadgeFacts(joined = 1, flawless = 1, created = 1))
        assertTrue(statuses.of(Badge.FIRST_STEP).earned)
        assertTrue(statuses.of(Badge.FLAWLESS).earned)
        assertTrue(statuses.of(Badge.CREATOR).earned)
        assertFalse(statuses.of(Badge.FINISHER_1).earned)
    }

    @Test
    fun tiersAreEarnedOneAfterTheOther() {
        val statuses = BadgeCalculator.evaluate(BadgeFacts(completed = 6))
        assertTrue(statuses.of(Badge.FINISHER_1).earned)
        assertTrue(statuses.of(Badge.FINISHER_5).earned)
        assertFalse(statuses.of(Badge.FINISHER_10).earned)
        assertEquals(0.6f, statuses.of(Badge.FINISHER_10).progress)
    }

    @Test
    fun streakBadgesUseTheLongestStreak() {
        val statuses = BadgeCalculator.evaluate(BadgeFacts(longestStreak = 30))
        assertTrue(statuses.of(Badge.STREAK_7).earned)
        assertTrue(statuses.of(Badge.STREAK_30).earned)
        assertEquals(0.3f, statuses.of(Badge.STREAK_100).progress)
    }

    @Test
    fun diaryAndPhotoTiers() {
        val statuses = BadgeCalculator.evaluate(BadgeFacts(notes = 10, photos = 9))
        assertTrue(statuses.of(Badge.DIARIST_10).earned)
        assertEquals(0.2f, statuses.of(Badge.DIARIST_50).progress)
        assertFalse(statuses.of(Badge.SHUTTERBUG_10).earned)
        assertEquals(0.9f, statuses.of(Badge.SHUTTERBUG_10).progress)
    }

    @Test
    fun progressIsCappedAtOneAndCountKeepsTheRealValue() {
        val status = BadgeCalculator.evaluate(BadgeFacts(notes = 70)).of(Badge.DIARIST_50)
        assertEquals(1f, status.progress)
        assertEquals(70, status.count)
    }

    @Test
    fun earnedOnIsTheDayTheThresholdWasReached() {
        val facts = BadgeFacts(
            completed = 5,
            dates = mapOf(BadgeMetric.COMPLETED to listOf(day(9), day(2), day(5), day(7), day(3))),
        )
        val statuses = BadgeCalculator.evaluate(facts)
        assertEquals(day(2), statuses.of(Badge.FINISHER_1).earnedOn)
        assertEquals(day(9), statuses.of(Badge.FINISHER_5).earnedOn)
        assertNull(statuses.of(Badge.FINISHER_10).earnedOn)
    }

    @Test
    fun earnedOnIsUnknownWithoutDates() {
        val status = BadgeCalculator.evaluate(BadgeFacts(joined = 2)).of(Badge.FIRST_STEP)
        assertTrue(status.earned)
        assertNull(status.earnedOn)
    }

    @Test
    fun streakMilestonesGiveTheDayOfEachStreakBadge() {
        val milestones = (1..8).map(::day)
        val facts = BadgeFacts(longestStreak = 8, dates = mapOf(BadgeMetric.LONGEST_STREAK to milestones))
        assertEquals(day(7), BadgeCalculator.evaluate(facts).of(Badge.STREAK_7).earnedOn)
    }

    @Test
    fun newlyEarnedSkipsSeenAndLockedBadges() {
        val statuses = BadgeCalculator.evaluate(BadgeFacts(joined = 1, completed = 1))
        assertEquals(listOf(Badge.FINISHER_1), BadgeCalculator.newlyEarned(statuses, setOf(Badge.FIRST_STEP.id)))
        assertEquals(emptyList(), BadgeCalculator.newlyEarned(statuses, setOf("FIRST_STEP", "FINISHER_1")))
    }

    @Test
    fun badgeMetadata() {
        assertEquals(3, Badge.FINISHER_5.tierCount)
        assertEquals(2, Badge.DIARIST_10.tierCount)
        assertEquals(1, Badge.CREATOR.tierCount)
        assertEquals(Badge.STREAK_30, Badge.byId("STREAK_30"))
        assertNull(Badge.byId("NOPE"))
        Badge.entries.groupBy { it.metric }.values.forEach { tiers ->
            assertEquals(tiers.indices.map { it + 1 }, tiers.map { it.tier })
            assertEquals(tiers.map { it.threshold }.sorted(), tiers.map { it.threshold })
        }
    }
}
