package tech.hookin.challengor.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.view.Surface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlin.math.roundToLong

actual fun provideVideoEncoder(): VideoEncoder = AndroidVideoEncoder

/**
 * H.264 via MediaCodec with a surface input: every frame is decoded, drawn letterboxed onto the
 * encoder's input surface with a hardware canvas and muxed into an MP4 by MediaMuxer.
 *
 * Frames posted through a canvas get the wall-clock time as timestamp, which says nothing about
 * the timelapse speed. The encoder emits frames in input order (no B-frames for surface input with
 * the default profile), so each output frame gets its timestamp from its position instead.
 */
private object AndroidVideoEncoder : VideoEncoder {
    private const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val TIMEOUT_US = 10_000L

    /** Frames the encoder may hold before we wait for it, so the input surface never blocks forever. */
    private const val MAX_IN_FLIGHT = 4
    private const val MAX_WAIT_ROUNDS = 300

    /** Same dark green as the share images, behind letterboxed photos. */
    private val BACKGROUND = Color.rgb(0x1F, 0x2C, 0x13)

    override val isSupported = true

    override suspend fun encode(
        frameCount: Int,
        frame: suspend (index: Int) -> ByteArray?,
        fps: Float,
        width: Int,
        height: Int,
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (frameCount <= 0 || fps <= 0f || width <= 0 || height <= 0) return@withContext null
        val out = File.createTempFile("timelapse", ".mp4")
        try {
            val written = Session(out, fps, width, height).use { session ->
                for (i in 0 until frameCount) {
                    val bytes = frame(i) ?: continue
                    val bitmap = decode(bytes, width, height) ?: continue
                    session.draw(bitmap)
                    bitmap.recycle()
                }
                session.finish()
            }
            if (written > 0) out.readBytes() else null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } finally {
            out.delete()
        }
    }

    /** Decodes at roughly the video size, so a big photo doesn't take more memory than needed. */
    private fun decode(bytes: ByteArray, width: Int, height: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= width || bounds.outHeight / (sample * 2) >= height) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    /** One encoding run: codec, its input surface and the muxer. */
    private class Session(out: File, private val fps: Float, private val width: Int, private val height: Int) : AutoCloseable {
        private val codec = MediaCodec.createEncoderByType(MIME)
        private val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        private val surface: Surface
        private val info = MediaCodec.BufferInfo()
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private var track = -1
        private var muxing = false
        private var posted = 0
        private var written = 0
        private var ended = false

        init {
            val format = MediaFormat.createVideoFormat(MIME, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate(width, height, fps))
                setInteger(MediaFormat.KEY_FRAME_RATE, fps.roundToInt().coerceAtLeast(1))
                // Every photo differs a lot from the last one; frequent key frames keep scrubbing in players quick.
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            surface = codec.createInputSurface()
            codec.start()
        }

        fun draw(bitmap: Bitmap) {
            val canvas = lockCanvas()
            try {
                canvas.drawColor(BACKGROUND)
                canvas.drawBitmap(bitmap, null, fitRect(bitmap.width, bitmap.height), paint)
            } finally {
                surface.unlockCanvasAndPost(canvas)
            }
            posted++
            drain(endOfStream = false)
            // Don't run far ahead of the encoder: a full input queue would block the next lockCanvas.
            var rounds = 0
            while (posted - written > MAX_IN_FLIGHT && rounds++ < MAX_WAIT_ROUNDS) drain(endOfStream = false, wait = true)
        }

        /** Ends the stream and returns the number of frames in the video. */
        fun finish(): Int {
            if (posted == 0) return 0
            codec.signalEndOfInputStream()
            drain(endOfStream = true)
            return written
        }

        private fun lockCanvas(): Canvas =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) surface.lockHardwareCanvas() else surface.lockCanvas(null)

        /** The largest rectangle with the image's aspect ratio that fits the video, centred. */
        private fun fitRect(imageWidth: Int, imageHeight: Int): RectF {
            val scale = minOf(width.toFloat() / imageWidth, height.toFloat() / imageHeight)
            val w = imageWidth * scale
            val h = imageHeight * scale
            val left = (width - w) / 2f
            val top = (height - h) / 2f
            return RectF(left, top, left + w, top + h)
        }

        private fun drain(endOfStream: Boolean, wait: Boolean = false) {
            var idleRounds = 0
            while (!ended) {
                val index = codec.dequeueOutputBuffer(info, if (endOfStream || wait) TIMEOUT_US else 0L)
                when {
                    index == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                        if (!endOfStream || ++idleRounds > MAX_WAIT_ROUNDS) return
                    }
                    index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        track = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxing = true
                    }
                    index >= 0 -> {
                        writeSample(index)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) ended = true
                        if (wait && !endOfStream) return
                    }
                }
            }
        }

        private fun writeSample(index: Int) {
            val buffer = codec.getOutputBuffer(index)
            val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
            if (buffer != null && muxing && !isConfig && info.size > 0) {
                info.presentationTimeUs = (written * 1_000_000.0 / fps).roundToLong()
                buffer.position(info.offset)
                buffer.limit(info.offset + info.size)
                muxer.writeSampleData(track, buffer, info)
                written++
            }
            codec.releaseOutputBuffer(index, false)
        }

        override fun close() {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { surface.release() }
            if (muxing) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    /** Roughly 0.15 bits per pixel per frame, enough for photos that change every frame. */
    private fun bitRate(width: Int, height: Int, fps: Float): Int =
        (width.toLong() * height * fps * 0.15).toLong().coerceIn(4_000_000L, 20_000_000L).toInt()
}
