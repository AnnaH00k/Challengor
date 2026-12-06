package tech.hookin.challengor.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** Which camera films a work timelapse. */
@Serializable
enum class CameraFacing { FRONT, BACK }

/**
 * A recording of the user working on a timed task, played back as a short timelapse video.
 * The frames are JPEG files on the device (not part of backups); only this record is stored in the
 * app data. While recording, [frameCount], [captureIntervalMs] and [recordedMs] are saved now and
 * then, so a recording cut short by the app being killed can still be finished as a video.
 */
@Serializable
data class WorkTimelapse(
    val id: String,
    val participationId: String,
    /** The timed task it was recorded for. */
    val taskId: String,
    /** The challenge day of that task. */
    val date: LocalDate,
    val camera: CameraFacing,
    /** Frames saved so far (after any halving, see `WorkLapseFrames`). */
    val frameCount: Int = 0,
    /** Time between two kept frames; doubles each time the frames are halved. */
    val captureIntervalMs: Long = WORK_LAPSE_START_INTERVAL_MS,
    val startedAt: Long,
    /** Time spent recording, pauses not counted. */
    val recordedMs: Long = 0,
    /** The user stopped it; `false` while recording, or when the app was killed during a recording. */
    val finished: Boolean = false,
    /** File name of the encoded MP4 in the work timelapse folder; `null` until encoded. */
    val videoFile: String? = null,
    /** What [videoFile] was encoded as, see `videoFormatKey`; another format is encoded again. */
    val videoFormat: String? = null,
    val updatedAt: Long = startedAt,
    val deleted: Boolean = false,
    /** Where the video is in the sync folder (`media/<id>.mp4`); `null` = not uploaded. */
    val remoteKey: String? = null,
    /** The `videoFormat` of the uploaded video, so a device that downloads it can reuse it. */
    val remoteVideoFormat: String? = null,
)

/** A frame a second at the start; see `WorkLapseFrames` for how it grows. */
const val WORK_LAPSE_START_INTERVAL_MS = 1_000L
