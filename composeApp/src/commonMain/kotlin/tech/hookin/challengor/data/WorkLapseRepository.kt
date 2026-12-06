package tech.hookin.challengor.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.model.CameraFacing
import tech.hookin.challengor.model.WorkTimelapse
import tech.hookin.challengor.model.newId

/**
 * Work timelapses: the records of recordings, their frames on the device and the video made from them.
 * The recording itself (camera, timing) is done by `WorkLapseCapture` and the platform recorder.
 */
class WorkLapseRepository(
    private val store: LocalStore,
    private val storage: WorkLapseStorage,
    private val encoder: VideoEncoder,
    private val clock: AppClock,
) {
    /** Recording and making videos work here. */
    val isSupported: Boolean get() = storage.isSupported && encoder.isSupported

    /**
     * Saves a new, still empty recording for the timed task [taskId] of [participationId] on [date].
     * `null` if there is no such participation (or it was left) or the task isn't a timed one of its challenge.
     */
    fun create(participationId: String, taskId: String, date: LocalDate, camera: CameraFacing): WorkTimelapse? {
        val state = store.current
        val participation = state.participations.find { it.id == participationId && !it.left } ?: return null
        val task = state.tasks.find { it.id == taskId && it.challengeId == participation.challengeId } ?: return null
        if (!task.timed || !task.isMeasurable) return null
        val now = clock.nowMillis()
        val record = WorkTimelapse(
            id = newId(),
            participationId = participationId,
            taskId = taskId,
            date = date,
            camera = camera,
            startedAt = now,
        )
        store.update { it.copy(workTimelapses = it.workTimelapses + record) }
        return record
    }

    /** The recording, if it exists and isn't deleted. */
    fun workTimelapse(id: String): WorkTimelapse? = store.current.workTimelapses.find { it.id == id && !it.deleted }

    /** Saves how far the recording [id] got, so it can be finished after the app was killed. */
    fun saveProgress(id: String, progress: WorkLapseProgress, recordedMs: Long) {
        val existing = workTimelapse(id) ?: return
        replace(
            existing.copy(
                frameCount = progress.frameCount,
                captureIntervalMs = progress.intervalMs,
                recordedMs = recordedMs.coerceAtLeast(0),
                updatedAt = clock.nowMillis(),
            ),
        )
    }

    /** Marks the recording [id] as stopped by the user, with its final progress. */
    fun finish(id: String, progress: WorkLapseProgress, recordedMs: Long) {
        saveProgress(id, progress, recordedMs)
        // Strictly newer than the progress just saved, so a later sync takes the finished one.
        workTimelapse(id)?.let { replace(it.copy(finished = true, updatedAt = maxOf(clock.nowMillis(), it.updatedAt + 1))) }
    }

    /**
     * Recordings that were cut short (the app was killed while recording), except [recordingId],
     * the one being recorded right now. Each can still be finished as a video or deleted.
     */
    fun leftovers(recordingId: String?): List<WorkTimelapse> =
        store.current.workTimelapses.filter { !it.deleted && !it.finished && it.id != recordingId }

    /**
     * Finishes a recording that was cut short, with the frames that are on the device. Returns
     * `false` if no frame was saved; then the recording is deleted, as there is nothing to show.
     */
    suspend fun finishLeftover(id: String): Boolean {
        val existing = workTimelapse(id) ?: return false
        val frames = storage.frames(id)
        if (frames.isEmpty()) {
            delete(id)
            return false
        }
        replace(existing.copy(frameCount = frames.size, finished = true, updatedAt = clock.nowMillis()))
        return true
    }

    /**
     * The video of the recording [id], encoded now or reused from before; see [VideoEncoder.encode].
     * [watermark] adds the Challengor watermark (users with ads); it is part of the saved video's format,
     * so going ad-free encodes the video again. [onProgress] gets 0..1 while encoding.
     * Finishes even if the screen that asked is closed. `null` if there are no frames or encoding failed.
     */
    suspend fun exportVideo(id: String, watermark: Boolean, onProgress: (Float) -> Unit = {}): ByteArray? {
        if (!isSupported) return null
        val existing = workTimelapse(id) ?: return null
        val format = videoFormatKey(WORK_LAPSE_VIDEO_WIDTH, WORK_LAPSE_VIDEO_HEIGHT, watermark)

        return withContext(NonCancellable + Dispatchers.Default) {
            if (existing.videoFile != null && existing.videoFormat == format) {
                storage.readVideo(id)?.let { return@withContext it }
            }
            val frames = storage.frames(id)
            if (frames.isEmpty()) return@withContext null
            val fps = WorkLapseFrames.fps(frames.size)
            val order = videoFrameOrder(frames.size, fps)
            val video = encoder.encode(
                frameCount = order.size,
                frame = { i ->
                    onProgress(i.toFloat() / order.size)
                    storage.readFrame(id, frames[order[i]])
                },
                fps = fps,
                width = WORK_LAPSE_VIDEO_WIDTH,
                height = WORK_LAPSE_VIDEO_HEIGHT,
                watermark = watermark,
            ) ?: return@withContext null
            keepVideo(id, video, format)
            onProgress(1f)
            video
        }
    }

    /** The saved video's path for playing it, `null` until [exportVideo] made one. */
    suspend fun videoPath(id: String): String? = workTimelapse(id)?.videoFile?.let { storage.videoPath(id) }

    /** Soft-deletes the recording (so the deletion can sync) and removes its frames and video. */
    suspend fun delete(id: String): Boolean {
        val existing = workTimelapse(id) ?: return false
        replace(existing.copy(deleted = true, finished = true, videoFile = null, videoFormat = null, updatedAt = clock.nowMillis()))
        deleteFilesOf(id)
        return true
    }

    /**
     * Forgets videos whose file is gone (backups hold no files), and removes the files of deleted
     * recordings and of recordings the data doesn't know (e.g. after restoring an older backup).
     */
    suspend fun cleanUp() {
        if (!storage.isSupported) return
        val state = store.current
        val missing = state.workTimelapses.filter { it.videoFile != null && !it.deleted && storage.videoPath(it.id) == null }
        if (missing.isNotEmpty()) {
            val ids = missing.mapTo(HashSet()) { it.id }
            store.update { s ->
                // Device-local, never synced, so no updatedAt bump.
                s.copy(workTimelapses = s.workTimelapses.map { if (it.id in ids) it.copy(videoFile = null, videoFormat = null) else it })
            }
        }
        // Read the ids again: a recording started meanwhile has frames that belong to it.
        val orphans = storage.recordingIds().filter { it !in store.current.liveIds() }
        orphans.forEach { deleteFilesOf(it) }
        state.workTimelapses.filter { it.deleted }.forEach { storage.deleteVideo(it.id) }
    }

    /** Removes the frames and videos of [records], e.g. before wiping all data. */
    suspend fun deleteFiles(records: List<WorkTimelapse>) = records.forEach { deleteFilesOf(it.id) }

    private fun LocalState.liveIds(): Set<String> = workTimelapses.filter { !it.deleted }.mapTo(HashSet()) { it.id }

    private suspend fun keepVideo(id: String, video: ByteArray, format: String) {
        if (!storage.writeVideo(id, video)) return
        val current = workTimelapse(id)
        if (current == null) {
            // Deleted while encoding.
            storage.deleteVideo(id)
            return
        }
        // Device-local, never synced, so no updatedAt bump.
        replace(current.copy(videoFile = videoFileName(id), videoFormat = format))
    }

    private suspend fun deleteFilesOf(id: String) {
        storage.deleteFrames(id)
        storage.deleteVideo(id)
    }

    private fun replace(record: WorkTimelapse) {
        store.update { state -> state.copy(workTimelapses = state.workTimelapses.map { if (it.id == record.id) record else it }) }
    }

    companion object {
        fun videoFileName(id: String) = "$id.mp4"
    }
}

/** The participation's work timelapses that were stopped, newest first. */
fun LocalState.workTimelapsesOf(participationId: String): List<WorkTimelapse> =
    workTimelapses.filter { it.participationId == participationId && !it.deleted && it.finished }.sortedByDescending { it.startedAt }
