package tech.hookin.challengor.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * A timelapse made from the progress photos of one participation: the photos are its frames,
 * played at [fps]. Only references are stored; the images stay in the photo storage, so a
 * timelapse costs almost nothing until it is exported as a video.
 *
 * Photos deleted after the timelapse was made keep their id in [photoIds] but are skipped when
 * it is played, so deleting a photo always removes it from every timelapse too.
 */
@Serializable
data class Timelapse(
    val id: String,
    val participationId: String,
    /** The frames, oldest photo first. */
    val photoIds: List<String>,
    val fps: Float = DEFAULT_TIMELAPSE_FPS,
    /** File name of the last exported MP4 inside the app's photo folder; `null` until exported. */
    val videoFile: String? = null,
    /** Size of [videoFile] as `<width>x<height>`, so a video in another format is encoded again. */
    val videoFormat: String? = null,
    /** The diary day this timelapse is shown on; `null` = not in the diary. */
    val attachedDate: LocalDate? = null,
    val createdAt: Long,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /** Where the exported video is in the sync folder (`media/<id>.mp4`); `null` = not uploaded. */
    val remoteKey: String? = null,
    /** The `videoFormat` of the uploaded video, so a device that downloads it can reuse it. */
    val remoteVideoFormat: String? = null,
)

const val DEFAULT_TIMELAPSE_FPS = 8f
const val MIN_TIMELAPSE_FPS = 1f

/** Fast enough for a year of daily photos in a few seconds; faster than screens refresh makes no sense. */
const val MAX_TIMELAPSE_FPS = 60f

/** A timelapse needs at least this many frames to show any change. */
const val MIN_TIMELAPSE_FRAMES = 2

/** Four photos a day for more than a year; keeps a crafted backup from creating huge timelapses. */
const val MAX_TIMELAPSE_FRAMES = 2000

/** [fps] made safe to play: inside the allowed range, never NaN. */
fun clampTimelapseFps(fps: Float): Float =
    if (fps.isNaN()) DEFAULT_TIMELAPSE_FPS else fps.coerceIn(MIN_TIMELAPSE_FPS, MAX_TIMELAPSE_FPS)
