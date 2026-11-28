package tech.hookin.challengor.ui.share

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import tech.hookin.challengor.data.streakOf
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.noteOf
import tech.hookin.challengor.data.photosOf
import tech.hookin.challengor.data.progressOf
import tech.hookin.challengor.domain.window
import tech.hookin.challengor.model.MAX_PHOTOS_PER_DAY
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.utils.WEB_APP_URL
import tech.hookin.challengor.ui.utils.safeFileName

/** Size of a share image, in pixels. */
enum class ShareFormat(val label: String, val widthPx: Int, val heightPx: Int) {
    /** 9:16, for Instagram and WhatsApp stories. */
    STORY("Story", 1080, 1920),

    /** 1:1, for feed posts and chats. */
    SQUARE("Square", 1080, 1080),
    ;

    val aspectRatio: Float get() = widthPx.toFloat() / heightPx
}

/** Colours of a share image: forest green with sage type, or the reverse. */
enum class ShareCardStyle(val label: String) {
    FOREST("Dark"),
    SAGE("Light"),
}

/** Everything a share image shows about one day of a challenge. Plain data, so it can be tested. */
data class ShareCardData(
    val challengeTitle: String,
    val date: LocalDate,
    /** 1-based day within the participant's window. */
    val dayNumber: Int,
    val totalDays: Int,
    /** Share of the whole challenge done, 0.0 to 1.0, for the progress ring or bar. */
    val fraction: Float,
    /** Can go above 100 when more than planned was done. */
    val percent: Int,
    /** Days in a row done on time, see `SpreadStats.currentOnTimeStreak`. */
    val streak: Int,
    /** Every task of [date] is done. */
    val dayComplete: Boolean,
    /** The day's diary line, `null` if there is none. */
    val note: String?,
    /** Photos of [date], oldest first, at most [MAX_PHOTOS_PER_DAY]. */
    val photos: List<ProgressPhoto>,
    /** Web address printed in the footer, without the scheme. */
    val link: String = SHARE_LINK,
) {
    val hasPhotos: Boolean get() = photos.isNotEmpty()
}

/** The app's address as printed on share images, e.g. `annah00k.github.io/Challengor`. */
val SHARE_LINK: String = WEB_APP_URL.removePrefix("https://").removeSuffix("/")

/**
 * The share image content of [date] in the participation [participationId], with progress as of [today].
 * A [date] outside the participation's window is moved to its first or last day.
 * Returns `null` if the participation or its challenge doesn't exist (any more).
 */
fun LocalState.shareCardData(participationId: String, date: LocalDate, today: LocalDate): ShareCardData? {
    val participation = participations.find { it.id == participationId } ?: return null
    val challenge = challenge(participation.challengeId) ?: return null
    val progress = progressOf(participation, today) ?: return null
    val window = participation.window
    val day = date.coerceIn(window.start, window.end)

    return ShareCardData(
        challengeTitle = challenge.title,
        date = day,
        dayNumber = window.start.daysUntil(day) + 1,
        totalDays = window.dayCount,
        fraction = progress.fraction,
        percent = progress.percent,
        streak = streakOf(participation.userId, today).current,
        dayComplete = progress.days.find { it.date == day }?.isComplete == true,
        note = noteOf(participationId, day)?.text?.trim()?.takeIf { it.isNotEmpty() },
        photos = photosOf(participationId, day).take(MAX_PHOTOS_PER_DAY),
    )
}

/** File name of a share image, e.g. `challengor-Morning-walk-day-12.png`. */
fun ShareCardData.fileName(): String =
    "challengor-${safeFileName(challengeTitle)}-day-$dayNumber.png"
