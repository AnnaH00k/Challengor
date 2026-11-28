package tech.hookin.challengor.data

import kotlin.math.ceil

/**
 * Turns still images into an H.264 MP4 video, for sharing timelapses on social media.
 * Frames are fetched one at a time through a callback, so a long timelapse never has to sit in memory
 * as decoded images all at once.
 */
interface VideoEncoder {
    /** `false` where the platform has no video encoder we use (desktop, web). */
    val isSupported: Boolean

    /**
     * Encodes [frameCount] frames, each shown for `1 / fps` seconds, into an MP4 of [width] x [height]
     * pixels. [frame] returns the JPEG (or other common image format) bytes of frame `i`; each frame
     * is drawn letterboxed on a dark background. Frames that can't be read are skipped.
     * Returns the MP4 file bytes, or `null` if encoding failed.
     */
    suspend fun encode(
        frameCount: Int,
        frame: suspend (index: Int) -> ByteArray?,
        fps: Float,
        width: Int,
        height: Int,
    ): ByteArray?
}

/** The platform's encoder: MediaCodec on Android, AVAssetWriter on iOS, none elsewhere. */
expect fun provideVideoEncoder(): VideoEncoder

/** Used where videos can't be made. */
object NoVideoEncoder : VideoEncoder {
    override val isSupported = false
    override suspend fun encode(
        frameCount: Int,
        frame: suspend (index: Int) -> ByteArray?,
        fps: Float,
        width: Int,
        height: Int,
    ): ByteArray? = null
}

/** Social apps refuse or hide very short clips, so exported videos last at least this long. */
const val MIN_VIDEO_SECONDS = 3f

/**
 * Which photo each video frame shows: all [frameCount] photos in order, repeated as a loop until the
 * video lasts at least [minSeconds] at [fps]. A quick timelapse of a few photos then still plays long
 * enough to be posted, and loops the way it does in the app.
 */
fun videoFrameOrder(frameCount: Int, fps: Float, minSeconds: Float = MIN_VIDEO_SECONDS): List<Int> {
    if (frameCount <= 0 || fps <= 0f) return emptyList()
    val loops = ceil(minSeconds * fps / frameCount).toInt().coerceAtLeast(1)
    return List(frameCount * loops) { it % frameCount }
}
