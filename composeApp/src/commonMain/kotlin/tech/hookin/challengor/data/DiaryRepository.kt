package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.canEditDay
import tech.hookin.challengor.model.DayNote
import tech.hookin.challengor.model.MAX_NOTE_LENGTH
import tech.hookin.challengor.model.MAX_PHOTOS_PER_DAY
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.newId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/** Why a photo couldn't be added. */
enum class PhotoError { NOT_SUPPORTED, DAY_LOCKED, DAY_FULL, UNREADABLE, NOT_ALLOWED }

sealed interface AddPhotoResult {
    data class Added(val photo: ProgressPhoto) : AddPhotoResult
    data class Failed(val error: PhotoError) : AddPhotoResult
}

/**
 * The daily diary of a challenge: one short note and a few progress photos per day.
 * Only days that can still be ticked off can be written about, like tasks.
 */
class DiaryRepository(
    private val store: LocalStore,
    private val photoStorage: PhotoStorage,
    private val clock: AppClock,
) {
    /** Photos can be shown here (they may come from another device through media sync). */
    val photosSupported: Boolean get() = photoStorage.isSupported

    /** New photos can be added here; `false` on the web. */
    val canAddPhotos: Boolean get() = photoStorage.canCapture

    /**
     * Saves the day's note, cut to [MAX_NOTE_LENGTH]. A blank text soft-deletes the note.
     * Returns `false` if the day can't be edited.
     */
    fun setNote(participationId: String, date: LocalDate, text: String): Boolean {
        if (!canEdit(participationId, date)) return false
        if (store.current.challengeOfParticipation(participationId)?.notesEnabled == false) return false
        val clean = text.trim().take(MAX_NOTE_LENGTH)
        val existing = store.current.notes.find { it.participationId == participationId && it.date == date }
        if (existing == null && clean.isEmpty()) return true
        if (existing != null && existing.text == clean && existing.deleted == clean.isEmpty()) return true

        val note = DayNote(participationId, date, clean, updatedAt = clock.nowMillis(), deleted = clean.isEmpty())
        store.update { state -> state.copy(notes = state.notes.filterNot { it.id == note.id } + note) }
        return true
    }

    /** Compresses and stores [bytes] as a photo of the day. */
    suspend fun addPhoto(participationId: String, date: LocalDate, bytes: ByteArray): AddPhotoResult {
        if (!photoStorage.canCapture) return AddPhotoResult.Failed(PhotoError.NOT_SUPPORTED)
        if (!canEdit(participationId, date)) return AddPhotoResult.Failed(PhotoError.DAY_LOCKED)
        if (store.current.challengeOfParticipation(participationId)?.photosEnabled == false) {
            return AddPhotoResult.Failed(PhotoError.NOT_ALLOWED)
        }
        // Photos that media sync is still downloading count too, so the day never ends up over the limit.
        val taken = store.current.photos.count {
            it.participationId == participationId && it.date == date && !it.deleted &&
                (it.localFile != null || it.thumbnailFile != null || it.remoteKey != null)
        }
        if (taken >= MAX_PHOTOS_PER_DAY) {
            return AddPhotoResult.Failed(PhotoError.DAY_FULL)
        }

        // Finishes even if the screen that asked is closed meanwhile, so a picked photo is never half saved.
        return withContext(NonCancellable + Dispatchers.Default) { storePhoto(participationId, date, bytes) }
    }

    private suspend fun storePhoto(participationId: String, date: LocalDate, bytes: ByteArray): AddPhotoResult {
        val id = newId()
        val stored = photoStorage.save(id, bytes) ?: return AddPhotoResult.Failed(PhotoError.UNREADABLE)
        val now = clock.nowMillis()
        val photo = ProgressPhoto(
            id = id,
            participationId = participationId,
            date = date,
            localFile = stored.file,
            thumbnailFile = stored.thumbnailFile,
            width = stored.width,
            height = stored.height,
            createdAt = now,
            updatedAt = now,
        )
        store.update { it.copy(photos = it.photos + photo) }
        return AddPhotoResult.Added(photo)
    }

    /** Soft-deletes the photo (so the deletion can sync) and removes its files from the device. */
    suspend fun deletePhoto(photoId: String): Boolean {
        val photo = store.current.photos.find { it.id == photoId && !it.deleted } ?: return false
        val now = clock.nowMillis()
        store.update { state ->
            state.copy(photos = state.photos.map { if (it.id == photoId) it.copy(deleted = true, updatedAt = now) else it })
        }
        deleteFiles(photo)
        return true
    }

    /**
     * The image bytes of a photo, the small preview if [thumbnail]. While media sync has only brought
     * the preview so far, that is shown full size too. `null` if the file is gone.
     */
    suspend fun imageOf(photo: ProgressPhoto, thumbnail: Boolean = false): ByteArray? {
        val file = (if (thumbnail) photo.thumbnailFile ?: photo.localFile else photo.localFile ?: photo.thumbnailFile) ?: return null
        return photoStorage.read(file)
    }

    /**
     * Marks photos whose files aren't on this device (e.g. after restoring a backup, which holds no
     * image files) as not stored locally, so they stop showing as empty tiles and counting towards limits.
     * They keep their metadata and `remoteKey`, so media sync downloads them again (it fetches every
     * photo with a `remoteKey` and no file name here).
     */
    suspend fun forgetMissingFiles() {
        if (!photoStorage.isSupported) return
        val missing = store.current.photos
            .filter { photo -> !photo.deleted && (photo.localFile ?: photo.thumbnailFile)?.let { !photoStorage.exists(it) } == true }
            .mapTo(HashSet()) { it.id }
        if (missing.isEmpty()) return
        store.update { state ->
            state.copy(
                photos = state.photos.map {
                    // Device-local, never synced, so no updatedAt bump.
                    if (it.id in missing) it.copy(localFile = null, thumbnailFile = null) else it
                },
            )
        }
    }

    /** Removes the files of all photos in [photos], e.g. before wiping all data. */
    suspend fun deleteFiles(photos: List<ProgressPhoto>) = photos.forEach { deleteFiles(it) }

    private suspend fun deleteFiles(photo: ProgressPhoto) {
        listOfNotNull(photo.localFile, photo.thumbnailFile).forEach { photoStorage.delete(it) }
    }

    private fun canEdit(participationId: String, date: LocalDate): Boolean {
        val participation = store.current.participations.find { it.id == participationId } ?: return false
        return canEditDay(participation, date, clock.today())
    }
}
