package tech.hookin.challengor.domain

import kotlinx.datetime.LocalDate
import kotlin.math.min

/** What a badge counts. */
enum class BadgeMetric {
    /** Challenges joined. */
    JOINED,

    /** Challenge runs completed with everything reached ([ProgressStatus.COMPLETED_SUCCESS]). */
    COMPLETED,

    /** Completed challenge runs without a missed, partly done or spread day. */
    FLAWLESS,

    /** Longest overall streak in days, see [StreakCalculator]. */
    LONGEST_STREAK,

    /** Diary notes written. */
    NOTES,

    /** Progress photos added. */
    PHOTOS,

    /** Challenges created. */
    CREATED,
}

/**
 * Everything that can be earned. Badges are derived from what the user did, never stored.
 * Badges of one [metric] form tiers: [tier] 1 is the first step, higher tiers need more.
 */
enum class Badge(
    val title: String,
    val description: String,
    val metric: BadgeMetric,
    val threshold: Int,
    val tier: Int = 1,
) {
    FIRST_STEP("First step", "Join your first challenge.", BadgeMetric.JOINED, 1),
    FINISHER_1("Finisher", "Complete a challenge with everything reached.", BadgeMetric.COMPLETED, 1, tier = 1),
    FINISHER_5("Seasoned finisher", "Complete 5 challenges with everything reached.", BadgeMetric.COMPLETED, 5, tier = 2),
    FINISHER_10("Veteran finisher", "Complete 10 challenges with everything reached.", BadgeMetric.COMPLETED, 10, tier = 3),
    FLAWLESS("Flawless", "Complete a challenge with every day done on the day itself.", BadgeMetric.FLAWLESS, 1),
    STREAK_7("Week streak", "Keep a streak for 7 days.", BadgeMetric.LONGEST_STREAK, 7, tier = 1),
    STREAK_30("Month streak", "Keep a streak for 30 days.", BadgeMetric.LONGEST_STREAK, 30, tier = 2),
    STREAK_100("Hundred streak", "Keep a streak for 100 days.", BadgeMetric.LONGEST_STREAK, 100, tier = 3),
    DIARIST_10("Diarist", "Write 10 diary notes.", BadgeMetric.NOTES, 10, tier = 1),
    DIARIST_50("Devoted diarist", "Write 50 diary notes.", BadgeMetric.NOTES, 50, tier = 2),
    SHUTTERBUG_10("Shutterbug", "Add 10 progress photos.", BadgeMetric.PHOTOS, 10, tier = 1),
    SHUTTERBUG_50("Keen shutterbug", "Add 50 progress photos.", BadgeMetric.PHOTOS, 50, tier = 2),
    CREATOR("Creator", "Create your own challenge.", BadgeMetric.CREATED, 1),
    ;

    /** Stable key, e.g. for remembering which badges were already celebrated. */
    val id: String get() = name

    /** How many tiers this badge's [metric] has; 1 for single badges. */
    val tierCount: Int get() = entries.count { it.metric == metric }

    companion object {
        fun byId(id: String): Badge? = entries.find { it.id == id }
    }
}

/**
 * Plain numbers about a user, so badges can be worked out without app types.
 *
 * @property dates Optional: the day of each counted event per metric (any order), to tell when a badge
 *   was earned. For [BadgeMetric.LONGEST_STREAK] pass [StreakInfo.milestones].
 */
data class BadgeFacts(
    val joined: Int = 0,
    val completed: Int = 0,
    val flawless: Int = 0,
    val longestStreak: Int = 0,
    val notes: Int = 0,
    val photos: Int = 0,
    val created: Int = 0,
    val dates: Map<BadgeMetric, List<LocalDate>> = emptyMap(),
) {
    fun count(metric: BadgeMetric): Int = when (metric) {
        BadgeMetric.JOINED -> joined
        BadgeMetric.COMPLETED -> completed
        BadgeMetric.FLAWLESS -> flawless
        BadgeMetric.LONGEST_STREAK -> longestStreak
        BadgeMetric.NOTES -> notes
        BadgeMetric.PHOTOS -> photos
        BadgeMetric.CREATED -> created
    }
}

/**
 * Where the user stands with one badge.
 *
 * @property count The current value of the badge's metric, can be above the threshold.
 * @property earnedOn When it was earned, if known.
 */
data class BadgeStatus(
    val badge: Badge,
    val count: Int,
    val earnedOn: LocalDate? = null,
) {
    val earned: Boolean get() = count >= badge.threshold

    /** Share of the way to the badge, 0.0 to 1.0. */
    val progress: Float get() = min(count.coerceAtLeast(0).toFloat() / badge.threshold, 1f)
}

object BadgeCalculator {

    /** One status per [Badge], in declaration order. */
    fun evaluate(facts: BadgeFacts): List<BadgeStatus> = Badge.entries.map { badge ->
        val count = facts.count(badge.metric)
        val earnedOn = if (count >= badge.threshold) {
            facts.dates[badge.metric]?.sorted()?.getOrNull(badge.threshold - 1)
        } else {
            null
        }
        BadgeStatus(badge, count, earnedOn)
    }

    /** Earned badges whose [Badge.id] is not in [seen] yet, i.e. still to be celebrated. */
    fun newlyEarned(statuses: List<BadgeStatus>, seen: Set<String>): List<Badge> =
        statuses.filter { it.earned && it.badge.id !in seen }.map { it.badge }
}
