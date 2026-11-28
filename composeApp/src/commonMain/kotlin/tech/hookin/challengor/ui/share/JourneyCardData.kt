package tech.hookin.challengor.ui.share

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.notesOf
import tech.hookin.challengor.data.photosOf
import tech.hookin.challengor.data.progressOf
import tech.hookin.challengor.data.streakOf
import tech.hookin.challengor.domain.DayOutcome
import tech.hookin.challengor.domain.window
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.utils.safeFileName

/** At most this many photos make up the grid of a journey image. */
const val MAX_JOURNEY_PHOTOS = 9

/** Everything a share image shows about a whole challenge so far, from day 1 to today. Plain data, so it can be tested. */
data class JourneyCardData(
    val challengeTitle: String,
    /** First day of the participant's window. */
    val startDate: LocalDate,
    /** 1-based day of today within the window; today is moved into the window first. */
    val currentDay: Int,
    val totalDays: Int,
    /** Share of the whole challenge done, 0.0 to 1.0, for the progress bar. */
    val fraction: Float,
    /** Can go above 100 when more than planned was done. */
    val percent: Int,
    /** Days in a row done on time over all challenges, see `streakOf`. */
    val streak: Int,
    /** Days of this challenge done completely on the day itself. */
    val onTimeDays: Int,
    /** How every day of the window went, first day first; days after today are [DayOutcome.UPCOMING]. */
    val outcomes: List<DayOutcome>,
    /** The newest diary line of the run, `null` if there is none. */
    val note: String?,
    /** At most [MAX_JOURNEY_PHOTOS] photos spread over the run, oldest day first, see [samplePhotos]. */
    val photos: List<ProgressPhoto>,
) {
    val hasPhotos: Boolean get() = photos.isNotEmpty()
}

/**
 * The journey share image of the participation [participationId]: every day from the first one to
 * [today]. Returns `null` if the participation or its challenge doesn't exist (any more).
 */
fun LocalState.journeyCardData(participationId: String, today: LocalDate): JourneyCardData? {
    val participation = participations.find { it.id == participationId } ?: return null
    val challenge = challenge(participation.challengeId) ?: return null
    val progress = progressOf(participation, today) ?: return null
    val window = participation.window
    val lastDay = today.coerceIn(window.start, window.end)
    val inRun = { date: LocalDate -> date >= window.start && date <= lastDay }

    return JourneyCardData(
        challengeTitle = challenge.title,
        startDate = window.start,
        currentDay = window.start.daysUntil(lastDay) + 1,
        totalDays = window.dayCount,
        fraction = progress.fraction,
        percent = progress.percent,
        streak = streakOf(participation.userId, today).current,
        onTimeDays = progress.spread.onTimeDays,
        outcomes = progress.days.map { it.outcome },
        note = notesOf(participationId)
            .lastOrNull { inRun(it.date) && it.text.isNotBlank() }
            ?.text?.trim(),
        photos = samplePhotos(photosOf(participationId).filter { inRun(it.date) }),
    )
}

/**
 * Picks the newest photo of every day that has photos and, if that is more than [max] days,
 * [max] of them evenly spaced over the run, always keeping the first and the latest day.
 * [photos] must be oldest first; the result is ordered by day.
 */
fun samplePhotos(photos: List<ProgressPhoto>, max: Int = MAX_JOURNEY_PHOTOS): List<ProgressPhoto> {
    val perDay = photos.groupBy { it.date }.entries.sortedBy { it.key }.map { it.value.last() }
    if (perDay.size <= max) return perDay
    if (max <= 1) return perDay.takeLast(max)
    val last = perDay.lastIndex
    return List(max) { i -> perDay[(i * last + (max - 1) / 2) / (max - 1)] }
}

/** File name of a journey image, e.g. `challengor-Morning-walk-journey.png`. */
fun JourneyCardData.fileName(): String =
    "challengor-${safeFileName(challengeTitle)}-journey.png"
