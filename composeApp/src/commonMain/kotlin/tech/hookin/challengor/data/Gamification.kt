package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import tech.hookin.challengor.domain.BadgeCalculator
import tech.hookin.challengor.domain.BadgeFacts
import tech.hookin.challengor.domain.BadgeMetric
import tech.hookin.challengor.domain.BadgeStatus
import tech.hookin.challengor.domain.ChallengeProgress
import tech.hookin.challengor.domain.DayOutcome
import tech.hookin.challengor.domain.ProgressStatus
import tech.hookin.challengor.domain.StreakCalculator
import tech.hookin.challengor.domain.StreakInfo
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

// Streak and badges of a user, derived from the local state. Nothing here is stored.

/**
 * The user's streak over all their challenges. Days of a challenge from the day they left it
 * on are left out, so leaving doesn't count as missing.
 */
fun LocalState.streakOf(
    userId: String,
    today: LocalDate,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): StreakInfo = streakFrom(progressesOf(userId, today, timeZone), userId, today)

/** Every badge with the user's standing, in [tech.hookin.challengor.domain.Badge] order. */
fun LocalState.badgesOf(
    userId: String,
    today: LocalDate,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): List<BadgeStatus> = BadgeCalculator.evaluate(badgeFactsOf(userId, today, timeZone))

/**
 * The numbers badges are worked out from. Every run of a challenge counts on its own,
 * so finishing a challenge again counts as another completion.
 */
fun LocalState.badgeFactsOf(
    userId: String,
    today: LocalDate,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): BadgeFacts {
    val mine = participations.filter { it.userId == userId }
    val mineIds = mine.mapTo(HashSet()) { it.id }

    // The personal everyday tasks count for the streak, but aren't a challenge joined or created.
    // Tracking-only projects (e.g. imported from Clockify) count for neither.
    val joined = mine.filter { challenge(it.challengeId)?.let { c -> !c.personal && !c.trackingOnly } == true }.groupBy { it.challengeId }.values.map { runs -> runs.minOf { it.joinedAt }.toDate(timeZone) }
    val progresses = progressesOf(userId, today, timeZone)
    val completed = progresses.filter { (_, progress) -> progress.isSuccess }
    val flawless = completed.filter { (_, progress) ->
        // Every day must be on time: spread, partly done or missed days all rule it out.
        progress.days.none { it.outcome in NOT_FLAWLESS }
    }
    fun List<Pair<LocalDate, ChallengeProgress>>.finishDates() = map { (end, _) -> minOf(end, today) }

    val noteDates = notes.filter { it.participationId in mineIds && !it.deleted && it.text.isNotBlank() }.map { it.date }
    val photoDates = photos.filter { it.participationId in mineIds && !it.deleted }.map { it.date }
    val createdDates = challenges.filter { it.creatorId == userId && !it.deleted && !it.personal && !it.trackingOnly }.map { it.createdAt.toDate(timeZone) }
    val streak = streakFrom(progresses, userId, today)

    return BadgeFacts(
        joined = joined.size,
        completed = completed.size,
        flawless = flawless.size,
        longestStreak = streak.longest,
        notes = noteDates.size,
        photos = photoDates.size,
        created = createdDates.size,
        dates = mapOf(
            BadgeMetric.JOINED to joined,
            BadgeMetric.COMPLETED to completed.finishDates(),
            BadgeMetric.FLAWLESS to flawless.finishDates(),
            BadgeMetric.LONGEST_STREAK to streak.milestones,
            BadgeMetric.NOTES to noteDates,
            BadgeMetric.PHOTOS to photoDates,
            BadgeMetric.CREATED to createdDates,
        ),
    )
}

/** The streak over [progresses], with the freezes [userId] earned and the old weekly ones before [LocalState.adFreezesSince]. */
private fun LocalState.streakFrom(
    progresses: List<Pair<LocalDate, ChallengeProgress>>,
    userId: String,
    today: LocalDate,
): StreakInfo = StreakCalculator.calculate(
    progresses = progresses.map { it.second },
    today = today,
    earnedFreezes = streakFreezes.filter { it.userId == userId }.map { it.earnedOn },
    weeklyFreezesUntil = adFreezesSince,
)

/**
 * Progress of every participation of [userId] whose challenge still exists and has a checklist (not
 * tracking-only), paired with its end date.
 * Left participations keep only the days before the day they were left.
 */
private fun LocalState.progressesOf(
    userId: String,
    today: LocalDate,
    timeZone: TimeZone,
): List<Pair<LocalDate, ChallengeProgress>> =
    participations
        .filter { it.userId == userId && hasChecklist(it) }
        .mapNotNull { participation ->
            val progress = progressOf(participation, today) ?: return@mapNotNull null
            val trimmed = if (participation.left && progress.status == ProgressStatus.ABANDONED) {
                val leftOn = participation.updatedAt.toDate(timeZone)
                progress.copy(days = progress.days.filter { it.date < leftOn })
            } else {
                progress
            }
            participation.endDate to trimmed
        }

private val NOT_FLAWLESS = setOf(DayOutcome.MISSED, DayOutcome.PARTLY_DONE, DayOutcome.SPREAD)

@OptIn(ExperimentalTime::class)
private fun Long.toDate(timeZone: TimeZone): LocalDate =
    Instant.fromEpochMilliseconds(this).toLocalDateTime(timeZone).date
