package tech.hookin.challengor.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.window
import tech.hookin.challengor.model.DEFAULT_TIMELAPSE_FPS
import tech.hookin.challengor.model.MAX_TIMELAPSE_FRAMES
import tech.hookin.challengor.model.MIN_TIMELAPSE_FRAMES
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.Timelapse
import tech.hookin.challengor.model.clampTimelapseFps
import tech.hookin.challengor.model.newId

/** Why a timelapse couldn't be saved. */
enum class TimelapseError { NOT_FOUND, PHOTOS_OFF, TOO_FEW_FRAMES }

sealed interface SaveTimelapseResult {
    data class Saved(val timelapse: Timelapse) : SaveTimelapseResult
    data class Failed(val error: TimelapseError) : SaveTimelapseResult
}

/**
 * Timelapses of a participant's progress photos: which photos are frames, how fast they play,
 * which diary day shows them, and their export as an MP4 video.
 */
class TimelapseRepository(
    private val store: LocalStore,
    private val photoStorage: PhotoStorage,
    private val encoder: VideoEncoder,
    private val clock: AppClock,
    /** Media sync is on, so photos with a `remoteKey` but no file here are still coming. */
    private val mediaSyncOn: () -> Boolean = { false },
) {
    /** Videos can be made here; elsewhere timelapses can only be played in the app. */
    val exportSupported: Boolean get() = encoder.isSupported && photoStorage.isSupported

    /** Saves a new timelapse of [participationId] from [photoIds] (all usable photos if `null`). */
    fun create(
        participationId: String,
        photoIds: Collection<String>? = null,
        fps: Float = DEFAULT_TIMELAPSE_FPS,
    ): SaveTimelapseResult {
        val state = store.current
        if (state.participations.none { it.id == participationId }) return failed(TimelapseError.NOT_FOUND)
        if (state.challengeOfParticipation(participationId)?.photosEnabled == false) return failed(TimelapseError.PHOTOS_OFF)
        val frames = state.framesFor(participationId, photoIds)
        if (frames.size < MIN_TIMELAPSE_FRAMES) return failed(TimelapseError.TOO_FEW_FRAMES)

        val now = clock.nowMillis()
        val timelapse = Timelapse(
            id = newId(),
            participationId = participationId,
            photoIds = frames.map { it.id },
            fps = clampTimelapseFps(fps),
            createdAt = now,
            updatedAt = now,
        )
        store.update { it.copy(timelapses = it.timelapses + timelapse) }
        return SaveTimelapseResult.Saved(timelapse)
    }

    /**
     * Changes frames and speed of a timelapse. The frames always keep the photos' date order,
     * whatever order [photoIds] has. An exported video no longer matches, so it is deleted.
     */
    suspend fun update(id: String, photoIds: Collection<String>, fps: Float): SaveTimelapseResult {
        val existing = timelapse(id) ?: return failed(TimelapseError.NOT_FOUND)
        val frames = store.current.framesFor(existing.participationId, photoIds)
        if (frames.size < MIN_TIMELAPSE_FRAMES) return failed(TimelapseError.TOO_FEW_FRAMES)
        val newIds = frames.map { it.id }
        val newFps = clampTimelapseFps(fps)
        if (newIds == existing.photoIds && newFps == existing.fps) return SaveTimelapseResult.Saved(existing)

        // The uploaded video no longer matches either; media sync uploads the next export again.
        val updated = existing.copy(
            photoIds = newIds, fps = newFps, videoFile = null, videoFormat = null,
            remoteKey = null, remoteVideoFormat = null, updatedAt = clock.nowMillis(),
        )
        replace(updated)
        deleteVideoOf(existing)
        return SaveTimelapseResult.Saved(updated)
    }

    /** Sets only the speed; see [update]. */
    suspend fun setSpeed(id: String, fps: Float): SaveTimelapseResult {
        val existing = timelapse(id) ?: return failed(TimelapseError.NOT_FOUND)
        return update(id, existing.photoIds, fps)
    }

    /**
     * Shows the timelapse in the diary on [date], or nowhere if `null`. The day must be in the
     * participant's window and not in the future. Unlike notes, a finished challenge's days still
     * take a timelapse: the end is exactly when people want to look back at their progress.
     */
    fun attach(id: String, date: LocalDate?): Boolean {
        val existing = timelapse(id) ?: return false
        if (date != null) {
            val participation = store.current.participations.find { it.id == existing.participationId } ?: return false
            if (participation.left || date !in participation.window || date > clock.today()) return false
        }
        if (existing.attachedDate == date) return true
        replace(existing.copy(attachedDate = date, updatedAt = clock.nowMillis()))
        return true
    }

    fun detach(id: String): Boolean = attach(id, null)

    /** Soft-deletes the timelapse (so the deletion can sync) and removes its video from the device. */
    suspend fun delete(id: String): Boolean {
        val existing = timelapse(id) ?: return false
        replace(existing.copy(deleted = true, videoFile = null, videoFormat = null, updatedAt = clock.nowMillis()))
        deleteVideoOf(existing)
        return true
    }

    /** The timelapse, if it exists and isn't deleted. */
    fun timelapse(id: String): Timelapse? = store.current.timelapses.find { it.id == id && !it.deleted }

    /** Frames that can be played right now: photos deleted since are skipped. */
    fun framesOf(timelapse: Timelapse): List<ProgressPhoto> = store.current.framesOf(timelapse)

    /**
     * The timelapse as an MP4 of [width] x [height], encoded now or reused from the last export.
     * Finishes even if the screen that asked is closed, so no half-written video stays behind.
     * [watermark] adds the Challengor watermark (users with ads get it); it is part of the saved
     * video's format, so going ad-free encodes the video again without it.
     * Returns `null` if videos aren't supported here or encoding failed.
     */
    suspend fun exportVideo(id: String, width: Int, height: Int, watermark: Boolean): ByteArray? {
        if (!exportSupported) return null
        val existing = timelapse(id) ?: return null
        val frames = framesOf(existing)
        if (frames.size < MIN_TIMELAPSE_FRAMES) return null
        val format = videoFormatKey(width, height, watermark)

        return withContext(NonCancellable + Dispatchers.Default) {
            reusableVideo(existing, frames, format)?.let { return@withContext it }
            val order = videoFrameOrder(frames.size, existing.fps)
            val video = encoder.encode(
                frameCount = order.size,
                frame = { i -> photoStorage.read(frames[order[i]].localFile ?: return@encode null) },
                fps = existing.fps,
                width = width,
                height = height,
                watermark = watermark,
            ) ?: return@withContext null
            keepVideo(existing.id, video, format)
            video
        }
    }

    /**
     * Forgets videos whose file is gone (backups hold no files) and deletes videos that still show
     * photos deleted since, so a deleted photo never survives inside a video. Photos that media sync
     * is still downloading don't count as gone.
     */
    suspend fun cleanUpVideos() {
        if (!photoStorage.isSupported) return
        val state = store.current
        val mediaComing = mediaSyncOn()
        val stale = state.timelapses.filter { t ->
            val file = t.videoFile ?: return@filter false
            t.deleted || !photoStorage.exists(file) || state.hasLostFrames(t, mediaComing)
        }
        if (stale.isEmpty()) return
        stale.forEach { deleteVideoOf(it) }
        val ids = stale.mapTo(HashSet()) { it.id }
        store.update { s ->
            // Device-local, never synced, so no updatedAt bump.
            s.copy(timelapses = s.timelapses.map { if (it.id in ids) it.copy(videoFile = null, videoFormat = null) else it })
        }
    }

    /** Removes the video files of [timelapses], e.g. before wiping all data. */
    suspend fun deleteFiles(timelapses: List<Timelapse>) = timelapses.forEach { deleteVideoOf(it) }

    private suspend fun reusableVideo(timelapse: Timelapse, frames: List<ProgressPhoto>, format: String): ByteArray? {
        val file = timelapse.videoFile ?: return null
        // A photo deleted since the export would still be in the video.
        if (timelapse.videoFormat != format || frames.size != timelapse.photoIds.size) return null
        return photoStorage.read(file)
    }

    private suspend fun keepVideo(id: String, video: ByteArray, format: String) {
        val file = videoFileName(id)
        if (!photoStorage.write(file, video)) return
        val current = timelapse(id)
        if (current == null) {
            // Deleted while encoding.
            photoStorage.delete(file)
            return
        }
        // Device-local, never synced, so no updatedAt bump.
        replace(current.copy(videoFile = file, videoFormat = format))
    }

    /** Only ever deletes the timelapse's own video name, whatever a restored backup says. */
    private suspend fun deleteVideoOf(timelapse: Timelapse) {
        if (timelapse.videoFile != null) photoStorage.delete(videoFileName(timelapse.id))
    }

    private fun replace(timelapse: Timelapse) {
        store.update { state -> state.copy(timelapses = state.timelapses.map { if (it.id == timelapse.id) timelapse else it }) }
    }

    private fun failed(error: TimelapseError) = SaveTimelapseResult.Failed(error)

    /** Some frame of [t] is gone for good: deleted, or without a file here that media sync would bring. */
    private fun LocalState.hasLostFrames(t: Timelapse, mediaComing: Boolean): Boolean {
        if (framesOf(t).size == t.photoIds.size) return false
        if (!mediaComing) return true
        val byId = photos.associateBy { it.id }
        return t.photoIds.any { id ->
            val photo = byId[id]
            photo == null || photo.deleted || photo.participationId != t.participationId ||
                (photo.localFile == null && photo.thumbnailFile == null && photo.remoteKey == null)
        }
    }

    companion object {
        fun videoFileName(timelapseId: String) = "$timelapseId.mp4"
    }
}

/** Photos of a participation that can become frames: shown photos, oldest day first. */
fun LocalState.timelapsePhotosOf(participationId: String): List<ProgressPhoto> =
    photosOf(participationId).sortedWith(compareBy<ProgressPhoto> { it.date }.thenBy { it.createdAt })

/** Non-deleted timelapses of a participation, newest first. */
fun LocalState.timelapsesOf(participationId: String): List<Timelapse> =
    timelapses.filter { it.participationId == participationId && !it.deleted }.sortedByDescending { it.createdAt }

/** The playable frames of [timelapse], in its order; photos deleted since are left out. */
fun LocalState.framesOf(timelapse: Timelapse): List<ProgressPhoto> {
    val byId = photosOf(timelapse.participationId).associateBy { it.id }
    return timelapse.photoIds.mapNotNull { byId[it] }
}

/** [photoIds] (or all photos if `null`) of the participation, in date order and capped. */
private fun LocalState.framesFor(participationId: String, photoIds: Collection<String>?): List<ProgressPhoto> {
    val wanted = photoIds?.toHashSet()
    return timelapsePhotosOf(participationId)
        .filter { wanted == null || it.id in wanted }
        .take(MAX_TIMELAPSE_FRAMES)
}
