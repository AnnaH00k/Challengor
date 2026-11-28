package tech.hookin.challengor.ui.components.diary

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.notesOf
import tech.hookin.challengor.data.photosOf
import tech.hookin.challengor.domain.canEditDay
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ProgressPhoto

/** What a participant wrote and photographed on one day of a challenge. */
data class DiaryDay(
    val date: LocalDate,
    /** 1-based day of the participant's own window. */
    val dayNumber: Int,
    val note: String,
    /** Oldest first. */
    val photos: List<ProgressPhoto>,
    /** The day can still be written about, and its photos deleted. */
    val editable: Boolean,
)

/** The diary of a participation: every day with a note or a photo, newest day first. */
fun LocalState.diaryOf(participation: Participation, today: LocalDate): List<DiaryDay> {
    val notes = notesOf(participation.id).filter { it.text.isNotBlank() }.associateBy { it.date }
    val photos = photosOf(participation.id).groupBy { it.date }
    return (notes.keys + photos.keys)
        .sortedDescending()
        .map { date ->
            DiaryDay(
                date = date,
                dayNumber = participation.startDate.daysUntil(date) + 1,
                note = notes[date]?.text.orEmpty(),
                photos = photos[date].orEmpty(),
                editable = canEditDay(participation, date, today),
            )
        }
}
