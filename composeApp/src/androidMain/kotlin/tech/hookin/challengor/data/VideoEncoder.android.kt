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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.roundToInt
import kotlin.math.roundToLong

actual fun provideVideoEncoder(): VideoEncoder = AndroidVideoEncoder

/**
 * H.264 via MediaCodec: every frame is decoded, drawn letterboxed into a bitmap, converted to YUV
 * into the codec's input buffer with its timestamp from the timelapse speed, and muxed into an MP4.
 */
private object AndroidVideoEncoder : VideoEncoder {
    private const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val TIMEOUT_US = 10_000L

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

    /**
     * One encoding run: codec and muxer. Frames go in as YUV 4:2:0 images in the codec's own input
     * buffers. (Drawing onto the codec's input surface with a hardware canvas crashed the render thread
     * on some devices and emulators; plain buffers work everywhere.)
     */
    private class Session(out: File, private val fps: Float, private val width: Int, private val height: Int) : AutoCloseable {
        private val codec = MediaCodec.createEncoderByType(MIME)
        private val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        private val info = MediaCodec.BufferInfo()
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val canvasBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        private val canvas = Canvas(canvasBitmap)
        private val pixels = IntArray(width * height)
        private var track = -1
        private var muxing = false
        private var posted = 0
        private var written = 0
        private var ended = false

        init {
            val format = MediaFormat.createVideoFormat(MIME, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_BIT_RATE, bitRate(width, height, fps))
                setInteger(MediaFormat.KEY_FRAME_RATE, fps.roundToInt().coerceAtLeast(1))
                // Every photo differs a lot from the last one; frequent key frames keep scrubbing in players quick.
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
        }

        fun draw(bitmap: Bitmap) {
            canvas.drawColor(BACKGROUND)
            canvas.drawBitmap(bitmap, null, fitRect(bitmap.width, bitmap.height), paint)
            canvasBitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            val index = inputBuffer() ?: return
            val image = codec.getInputImage(index) ?: return
            fillYuv(image)
            codec.queueInputBuffer(index, 0, width * height * 3 / 2, timeUs(posted), 0)
            posted++
            drain(endOfStream = false)
        }

        /** Ends the stream and returns the number of frames in the video. */
        fun finish(): Int {
            if (posted == 0) return 0
            val index = inputBuffer() ?: return written
            codec.queueInputBuffer(index, 0, 0, timeUs(posted), MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            drain(endOfStream = true)
            return written
        }

        /** A free input buffer, draining output meanwhile so the codec never stalls; `null` if it never frees one. */
        private fun inputBuffer(): Int? {
            repeat(MAX_WAIT_ROUNDS) {
                val index = codec.dequeueInputBuffer(TIMEOUT_US)
                if (index >= 0) return index
                drain(endOfStream = false)
            }
            return null
        }

        /** BT.601 limited range, the colours every player expects from H.264. */
        private fun fillYuv(image: android.media.Image) {
            val (yPlane, uPlane, vPlane) = image.planes
            val yBuf = yPlane.buffer
            val uBuf = uPlane.buffer
            val vBuf = vPlane.buffer
            for (row in 0 until height) {
                val yRow = row * yPlane.rowStride
                for (col in 0 until width) {
                    val c = pixels[row * width + col]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    yBuf.put(yRow + col * yPlane.pixelStride, (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte())
                }
            }
            for (row in 0 until height / 2) {
                for (col in 0 until width / 2) {
                    val c = pixels[(row * 2) * width + col * 2]
                    val r = (c shr 16) and 0xFF
                    val g = (c shr 8) and 0xFF
                    val b = c and 0xFF
                    uBuf.put(row * uPlane.rowStride + col * uPlane.pixelStride, (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).toByte())
                    vBuf.put(row * vPlane.rowStride + col * vPlane.pixelStride, (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).toByte())
                }
            }
        }

        private fun timeUs(frame: Int): Long = (frame * 1_000_000.0 / fps).roundToLong()

        /** The largest rectangle with the image's aspect ratio that fits the video, centred. */
        private fun fitRect(imageWidth: Int, imageHeight: Int): RectF {
            val scale = minOf(width.toFloat() / imageWidth, height.toFloat() / imageHeight)
            val w = imageWidth * scale
            val h = imageHeight * scale
            val left = (width - w) / 2f
            val top = (height - h) / 2f
            return RectF(left, top, left + w, top + h)
        }

        private fun drain(endOfStream: Boolean) {
            var idleRounds = 0
            while (!ended) {
                val index = codec.dequeueOutputBuffer(info, if (endOfStream) TIMEOUT_US else 0L)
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
                    }
                }
            }
        }

        private fun writeSample(index: Int) {
            val buffer = codec.getOutputBuffer(index)
            val isConfig = info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0
            if (buffer != null && muxing && !isConfig && info.size > 0) {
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
            if (muxing) runCatching { muxer.stop() }
            runCatching { muxer.release() }
            canvasBitmap.recycle()
        }
    }

    /** Roughly 0.15 bits per pixel per frame, enough for photos that change every frame. */
    private fun bitRate(width: Int, height: Int, fps: Float): Int =
        (width.toLong() * height * fps * 0.15).toLong().coerceIn(4_000_000L, 20_000_000L).toInt()
}
