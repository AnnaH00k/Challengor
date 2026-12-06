package tech.hookin.challengor.ui.components.diary

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.AddPhotoResult
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.PhotoError
import tech.hookin.challengor.data.challengeOfParticipation

/** Writing the note and adding or removing the photos of one participation and day. */
class DiaryActions(
    val participationId: String,
    val date: LocalDate,
    /** New photos can be added; `false` on the web, which only shows photos synced from the apps. */
    val canAddPhotos: Boolean,
    /** The creator allows a diary line per day. */
    val notesEnabled: Boolean = true,
    /** The creator allows progress photos per day. */
    val photosEnabled: Boolean = true,
    val setNote: (text: String) -> Unit,
    /** Stores the image; [onError] is called if it couldn't be added. */
    val addPhoto: (bytes: ByteArray, onError: (PhotoError) -> Unit) -> Unit,
    val deletePhoto: (photoId: String) -> Unit,
)

/** [DiaryActions] backed by the diary repository; photo work runs in [scope], e.g. a `viewModelScope`. */
fun diaryActionsFor(container: AppContainer, scope: CoroutineScope, participationId: String, date: LocalDate) = DiaryActions(
    participationId = participationId,
    date = date,
    canAddPhotos = container.diary.canAddPhotos,
    notesEnabled = container.store.current.challengeOfParticipation(participationId)?.notesEnabled ?: true,
    photosEnabled = container.store.current.challengeOfParticipation(participationId)?.photosEnabled ?: true,
    setNote = { container.diary.setNote(participationId, date, it) },
    addPhoto = { bytes, onError ->
        scope.launch {
            val result = container.diary.addPhoto(participationId, date, bytes)
            if (result is AddPhotoResult.Failed) onError(result.error)
        }
    },
    deletePhoto = { scope.launch { container.diary.deletePhoto(it) } },
)

/** Short, friendly reason shown when a photo couldn't be added. */
val PhotoError.message: String
    get() = when (this) {
        PhotoError.NOT_SUPPORTED -> "Photos are available in the app"
        PhotoError.DAY_LOCKED -> "This day can't be changed anymore"
        PhotoError.DAY_FULL -> "That's the most photos for one day"
        PhotoError.UNREADABLE -> "That image couldn't be opened"
        PhotoError.NOT_ALLOWED -> "This challenge has no photos"
    }
