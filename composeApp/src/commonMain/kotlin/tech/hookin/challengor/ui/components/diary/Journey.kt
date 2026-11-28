package tech.hookin.challengor.ui.components.diary

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.photosOf
import tech.hookin.challengor.domain.canEditDay
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ProgressPhoto

/** One photo of a [Journey], with the day of the participant's window it belongs to. */
data class JourneyPhoto(
    val photo: ProgressPhoto,
    /** 1-based day of the participant's own window. */
    val dayNumber: Int,
    /** The photo's day can still be edited, so the photo may be deleted. */
    val editable: Boolean,
)

/** Every photo of one run of a challenge, so the whole process can be seen at a glance. */
data class Journey(
    /** Newest day first; within a day, the newest photo first. */
    val photos: List<JourneyPhoto> = emptyList(),
) {
    val photoCount: Int get() = photos.size

    /** Distinct days with at least one photo. */
    val dayCount: Int get() = photos.distinctBy { it.photo.date }.size

    val isEmpty: Boolean get() = photos.isEmpty()
}

/** The photo journey of a participation: all its shown photos, newest first. */
fun LocalState.journeyOf(participation: Participation, today: LocalDate): Journey =
    Journey(
        photosOf(participation.id)
            .sortedWith(compareByDescending<ProgressPhoto> { it.date }.thenByDescending { it.createdAt })
            .map { photo ->
                JourneyPhoto(
                    photo = photo,
                    dayNumber = participation.startDate.daysUntil(photo.date) + 1,
                    editable = canEditDay(participation, photo.date, today),
                )
            },
    )
