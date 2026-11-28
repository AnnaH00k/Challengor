package tech.hookin.challengor.data

import org.jetbrains.compose.resources.ExperimentalResourceApi
import tech.hookin.challengor.resources.Res
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Turns still images into an H.264 MP4 video, for sharing collage videos on social media.
 * Frames are fetched one at a time through a callback, so a long video never has to sit in memory
 * as decoded images all at once. Where the frames come from (diary photos, image files of a
 * recording) is up to the caller.
 */
interface VideoEncoder {
    /** `false` where the platform has no video encoder we use (desktop, web). */
    val isSupported: Boolean

    /**
     * Encodes [frameCount] frames, each shown for `1 / fps` seconds, into an MP4 of [width] x [height]
     * pixels. [frame] returns the JPEG (or other common image format) bytes of frame `i`; each frame
     * is drawn letterboxed on a dark background. Frames that can't be read are skipped.
     * With [watermark], every frame gets a small "Challengor" logo and name in the bottom-right
     * corner (see [watermarkLayout]); ad-free users get videos without it.
     * Returns the MP4 file bytes, or `null` if encoding failed.
     */
    suspend fun encode(
        frameCount: Int,
        frame: suspend (index: Int) -> ByteArray?,
        fps: Float,
        width: Int,
        height: Int,
        watermark: Boolean = false,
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
        watermark: Boolean,
    ): ByteArray? = null
}

/** Social apps refuse or hide very short clips, so exported videos last at least this long. */
const val MIN_VIDEO_SECONDS = 3f

/**
 * Which photo each video frame shows: all [frameCount] photos in order, repeated as a loop until the
 * video lasts at least [minSeconds] at [fps]. A quick collage of a few photos then still plays long
 * enough to be posted, and loops the way it does in the app.
 */
fun videoFrameOrder(frameCount: Int, fps: Float, minSeconds: Float = MIN_VIDEO_SECONDS): List<Int> {
    if (frameCount <= 0 || fps <= 0f) return emptyList()
    val loops = ceil(minSeconds * fps / frameCount).toInt().coerceAtLeast(1)
    return List(frameCount * loops) { it % frameCount }
}

/**
 * Raised whenever the encoders change how videos look (quality, watermark style), so videos saved by
 * an older version are encoded again instead of reused. Version 2: sharper encoding, optional watermark.
 */
const val VIDEO_ENCODER_VERSION = 2

/**
 * What a saved video was encoded as, e.g. `1080x1920@v2+wm`. A saved video is only reused while this
 * matches, so a new size, a new [VIDEO_ENCODER_VERSION] or a change of the watermark (the user went
 * ad-free) encodes it again.
 */
fun videoFormatKey(width: Int, height: Int, watermark: Boolean): String =
    "${width}x$height@v$VIDEO_ENCODER_VERSION" + if (watermark) "+wm" else ""

/** The name in the watermark, drawn right of the logo. */
const val WATERMARK_TEXT = "Challengor"

/** How opaque the watermark is: readable, without covering the photo. */
const val WATERMARK_ALPHA = 0.7f

/**
 * Sizes of the watermark, in pixels: the logo is a square of [logoSize], the name is [textSize] high
 * and starts [gap] right of the logo, and both keep [margin] from the bottom and right edges.
 */
data class WatermarkLayout(val logoSize: Float, val textSize: Float, val gap: Float, val margin: Float)

/** The watermark on a video of [width] x [height]: the logo about 4 % of the (shorter) side. */
fun watermarkLayout(width: Int, height: Int): WatermarkLayout {
    val unit = (minOf(width, height) * 0.04f).roundToInt().coerceAtLeast(12).toFloat()
    return WatermarkLayout(logoSize = unit, textSize = unit * 0.6f, gap = unit * 0.25f, margin = unit * 0.75f)
}

/** The app logo (PNG) for the watermark, or `null` if it can't be read; then only the name is drawn. */
@OptIn(ExperimentalResourceApi::class)
suspend fun watermarkLogo(): ByteArray? = try {
    Res.readBytes("drawable/logo_challengor.png")
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}
