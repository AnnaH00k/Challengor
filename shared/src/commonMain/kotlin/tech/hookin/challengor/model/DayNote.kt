package tech.hookin.challengor.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * A short diary line a participant writes about one day of a challenge.
 * Clearing the text soft-deletes the note, so the change syncs like any other update.
 */
@Serializable
data class DayNote(
    val participationId: String,
    val date: LocalDate,
    val text: String,
    val updatedAt: Long,
    val deleted: Boolean = false,
) {
    /** Deterministic id: there is at most one note per participation and day. */
    val id: String get() = dayNoteId(participationId, date)
}

fun dayNoteId(participationId: String, date: LocalDate): String = "$participationId:$date"

/** Longest diary line, short enough to fit on a share image. */
const val MAX_NOTE_LENGTH = 280
