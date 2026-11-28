package tech.hookin.challengor.data

import tech.hookin.challengor.model.WORK_LAPSE_START_INTERVAL_MS

/**
 * How a work timelapse picks its frames, so a session of any length becomes a video of 10–30 s.
 *
 * Recording starts with a frame every second. When [WORK_LAPSE_MAX_FRAMES] frames are reached,
 * every second frame is deleted and the interval doubles (1 s, 2 s, 4 s, …). Frame `i` is always
 * the one taken at `i * interval` of recorded time, so the kept frames stay evenly spaced over the
 * whole session and the video never gets longer than 30 s at [WORK_LAPSE_FPS].
 */
object WorkLapseFrames {
    /** Where the next frame is due, in recorded time (pauses not counted). */
    fun nextFrameDueMs(progress: WorkLapseProgress): Long = progress.frameCount * progress.intervalMs

    /** Whether a frame should be taken now, after [recordedMs] of recording. */
    fun isFrameDue(progress: WorkLapseProgress, recordedMs: Long): Boolean = recordedMs >= nextFrameDueMs(progress)

    /**
     * The progress after one more frame was saved. Once that makes [WORK_LAPSE_MAX_FRAMES], the
     * result asks for halving: see [WorkLapseProgress.needsHalving] and [halved].
     */
    fun afterFrame(progress: WorkLapseProgress): WorkLapseProgress = progress.copy(frameCount = progress.frameCount + 1)

    /** Which of [frameCount] frames stay when halving: the even ones, so frame `i` moves to `i / 2`. */
    fun keptWhenHalving(frameCount: Int): List<Int> = (0 until frameCount step 2).toList()

    /** The progress once every second frame is deleted: half the frames, twice the interval. */
    fun halved(progress: WorkLapseProgress): WorkLapseProgress =
        WorkLapseProgress(frameCount = keptWhenHalving(progress.frameCount).size, intervalMs = progress.intervalMs * 2)

    /**
     * The frame rate of the video of [frameCount] frames: [WORK_LAPSE_FPS] from 10 s of frames on;
     * fewer frames play slower so the video still lasts 10 s, but never slower than
     * [WORK_LAPSE_MIN_FPS]. Very short sessions so give a shorter clip instead of a slideshow.
     */
    fun fps(frameCount: Int): Float =
        (frameCount / WORK_LAPSE_MIN_SECONDS).coerceIn(WORK_LAPSE_MIN_FPS, WORK_LAPSE_FPS)

    /** How long the video of [frameCount] frames plays, in seconds. */
    fun videoSeconds(frameCount: Int): Float = if (frameCount <= 0) 0f else frameCount / fps(frameCount)
}

/** Frames saved so far and the time between them. */
data class WorkLapseProgress(
    val frameCount: Int = 0,
    val intervalMs: Long = WORK_LAPSE_START_INTERVAL_MS,
) {
    val needsHalving: Boolean get() = frameCount >= WORK_LAPSE_MAX_FRAMES
}

/** Work timelapse videos play at this rate. */
const val WORK_LAPSE_FPS = 30f

/** The slowest a short work timelapse plays, so it never turns into a slideshow. */
const val WORK_LAPSE_MIN_FPS = 10f

/** Videos with enough frames last at least this long. */
const val WORK_LAPSE_MIN_SECONDS = 10f

/** 30 s at [WORK_LAPSE_FPS]; reaching it halves the frames. */
const val WORK_LAPSE_MAX_FRAMES = 900

/** Size of the video, portrait like the phone that recorded it. */
const val WORK_LAPSE_VIDEO_WIDTH = 1080
const val WORK_LAPSE_VIDEO_HEIGHT = 1920
