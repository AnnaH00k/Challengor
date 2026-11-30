package tech.hookin.challengor.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecInfo.CodecProfileLevel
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
 * H.264 via MediaCodec: every frame is decoded, drawn letterboxed into a bitmap (plus the watermark),
 * converted to YUV into the codec's input buffer with its timestamp from the video speed, and muxed
 * into an MP4.
 */
private object AndroidVideoEncoder : VideoEncoder {
    private const val MIME = MediaFormat.MIMETYPE_VIDEO_AVC
    private const val TIMEOUT_US = 10_000L

    private const val MAX_WAIT_ROUNDS = 300

    /**
     * Same dark green as the share images, behind letterboxed photos. A plain ARGB literal: `Color.rgb`
     * isn't available in JVM unit tests, where the container still creates this object.
     */
    private const val BACKGROUND = 0xFF1F2C13.toInt()

    override val isSupported = true

    override suspend fun encode(
        frameCount: Int,
        frame: suspend (index: Int) -> ByteArray?,
        fps: Float,
        width: Int,
        height: Int,
        watermark: Boolean,
    ): ByteArray? = withContext(Dispatchers.IO) {
        if (frameCount <= 0 || fps <= 0f || width <= 0 || height <= 0) return@withContext null
        val out = File.createTempFile("video", ".mp4")
        var mark: Watermark? = null
        try {
            if (watermark) mark = Watermark(watermarkLogo(), width, height)
            val written = Session(out, fps, width, height, mark).use { session ->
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
            mark?.recycle()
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
     * [bitmap] halved (with filtering) until it is at most twice [targetWidth] x [targetHeight]. A single
     * bilinear step from far bigger skips pixels and turns fine detail into jagged noise. Returns
     * [bitmap] itself if it is small enough; otherwise a new bitmap the caller recycles.
     */
    private fun stepDown(bitmap: Bitmap, targetWidth: Int, targetHeight: Int): Bitmap {
        var current = bitmap
        while (current.width > targetWidth * 2 && current.height > targetHeight * 2) {
            val next = Bitmap.createScaledBitmap(current, current.width / 2, current.height / 2, true)
            if (current !== bitmap) current.recycle()
            current = next
        }
        return current
    }

    /**
     * The "Challengor" watermark for a [width] x [height] video: [logo] (PNG bytes; left out if `null`
     * or unreadable) with rounded corners and the name right of it, bottom-right, half transparent.
     * Everything is measured once; [draw] only paints.
     */
    private class Watermark(logo: ByteArray?, width: Int, height: Int) {
        private val layout = watermarkLayout(width, height)
        private val alpha = (WATERMARK_ALPHA * 255).roundToInt()
        private val logoSize = layout.logoSize.roundToInt()
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.alpha = this@Watermark.alpha
            textSize = layout.textSize
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            // Keeps the name readable on light photos.
            setShadowLayer(layout.textSize * 0.2f, 0f, layout.textSize * 0.05f, Color.argb(140, 0, 0, 0))
        }
        private val logoPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { this.alpha = this@Watermark.alpha }
        private val logoBitmap: Bitmap? = logo?.let { roundedLogo(it) }
        private val textX: Float
        private val textBaseline: Float
        private val logoX: Float
        private val logoY: Float

        init {
            val right = width - layout.margin
            val bottom = height - layout.margin
            textX = right - textPaint.measureText(WATERMARK_TEXT)
            val metrics = textPaint.fontMetrics
            // The name is centred on the logo's middle.
            textBaseline = bottom - layout.logoSize / 2f - (metrics.ascent + metrics.descent) / 2f
            logoX = textX - layout.gap - layout.logoSize
            logoY = bottom - layout.logoSize
        }

        fun draw(canvas: Canvas) {
            logoBitmap?.let { canvas.drawBitmap(it, logoX, logoY, logoPaint) }
            canvas.drawText(WATERMARK_TEXT, textX, textBaseline, textPaint)
        }

        fun recycle() {
            logoBitmap?.recycle()
        }

        private fun roundedLogo(bytes: ByteArray): Bitmap? {
            if (logoSize <= 0) return null
            val decoded = decode(bytes, logoSize, logoSize) ?: return null
            val small = stepDown(decoded, logoSize, logoSize)
            val out = Bitmap.createBitmap(logoSize, logoSize, Bitmap.Config.ARGB_8888)
            val size = logoSize.toFloat()
            Canvas(out).apply {
                clipPath(Path().apply { addRoundRect(RectF(0f, 0f, size, size), size * 0.22f, size * 0.22f, Path.Direction.CW) })
                drawBitmap(small, null, RectF(0f, 0f, size, size), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            }
            if (small !== decoded) small.recycle()
            decoded.recycle()
            return out
        }
    }

    /**
     * One encoding run: codec and muxer. Frames go in as YUV 4:2:0 images in the codec's own input
     * buffers. (Drawing onto the codec's input surface with a hardware canvas crashed the render thread
     * on some devices and emulators; plain buffers work everywhere.)
     */
    private class Session(
        out: File,
        private val fps: Float,
        private val width: Int,
        private val height: Int,
        private val watermark: Watermark?,
    ) : AutoCloseable {
        private val codec = MediaCodec.createEncoderByType(MIME)
        private val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        private val info = MediaCodec.BufferInfo()
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val canvasBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        private val canvas = Canvas(canvasBitmap)
        private val pixels = IntArray(width * height)
        private val lumaRow = ByteArray(width)
        private var track = -1
        private var muxing = false
        private var posted = 0
        private var written = 0
        private var ended = false

        init {
            try {
                codec.configure(format(tuned = true), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            } catch (e: Exception) {
                // Some encoders claim High profile or VBR but refuse them; the plain settings work everywhere.
                codec.reset()
                codec.configure(format(tuned = false), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            }
            codec.start()
        }

        /** The video settings; [tuned] adds High profile and variable bitrate where the codec supports them. */
        private fun format(tuned: Boolean): MediaFormat = MediaFormat.createVideoFormat(MIME, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
            setInteger(MediaFormat.KEY_BIT_RATE, bitRate(width, height, fps))
            setInteger(MediaFormat.KEY_FRAME_RATE, fps.roundToInt().coerceAtLeast(1))
            // Every photo differs a lot from the last one; regular key frames keep scrubbing in players quick.
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 2)
            if (!tuned) return@apply
            val capabilities = try {
                codec.codecInfo.getCapabilitiesForType(MIME)
            } catch (e: Exception) {
                return@apply
            }
            // Variable bitrate spends the bits on detailed frames instead of spreading them evenly.
            if (capabilities.encoderCapabilities?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) == true) {
                setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
            }
            // High profile compresses noticeably better than the default Baseline; every phone made since 2012 plays it.
            highProfileLevel(capabilities)?.let { level ->
                setInteger(MediaFormat.KEY_PROFILE, CodecProfileLevel.AVCProfileHigh)
                setInteger(MediaFormat.KEY_LEVEL, level)
            }
        }

        /** The level needed for this video in High profile, or `null` if the codec can't encode that. */
        private fun highProfileLevel(capabilities: MediaCodecInfo.CodecCapabilities): Int? {
            val needed = if (fps <= 30f) CodecProfileLevel.AVCLevel41 else CodecProfileLevel.AVCLevel42
            val best = capabilities.profileLevels.orEmpty()
                .filter { it.profile == CodecProfileLevel.AVCProfileHigh }
                .maxOfOrNull { it.level } ?: return null
            return needed.takeIf { best >= needed }
        }

        fun draw(bitmap: Bitmap) {
            canvas.drawColor(BACKGROUND)
            val rect = fitRect(bitmap.width, bitmap.height)
            val scaled = stepDown(bitmap, rect.width().roundToInt(), rect.height().roundToInt())
            canvas.drawBitmap(scaled, null, rect, paint)
            if (scaled !== bitmap) scaled.recycle()
            watermark?.draw(canvas)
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

        /**
         * BT.601 limited range, the colours every player expects from H.264. Each chroma sample is the
         * average of its 2 x 2 pixels, so coloured edges stay smooth instead of jagged.
         */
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
                    lumaRow[col] = (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte()
                }
                if (yPlane.pixelStride == 1) {
                    yBuf.position(yRow)
                    yBuf.put(lumaRow, 0, width)
                } else {
                    for (col in 0 until width) yBuf.put(yRow + col * yPlane.pixelStride, lumaRow[col])
                }
            }
            for (row in 0 until height / 2) {
                for (col in 0 until width / 2) {
                    val top = (row * 2) * width + col * 2
                    val bottom = top + width
                    val c00 = pixels[top]
                    val c01 = pixels[top + 1]
                    val c10 = pixels[bottom]
                    val c11 = pixels[bottom + 1]
                    val r = (((c00 shr 16) and 0xFF) + ((c01 shr 16) and 0xFF) + ((c10 shr 16) and 0xFF) + ((c11 shr 16) and 0xFF) + 2) shr 2
                    val g = (((c00 shr 8) and 0xFF) + ((c01 shr 8) and 0xFF) + ((c10 shr 8) and 0xFF) + ((c11 shr 8) and 0xFF) + 2) shr 2
                    val b = ((c00 and 0xFF) + (c01 and 0xFF) + (c10 and 0xFF) + (c11 and 0xFF) + 2) shr 2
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

    /**
     * Roughly 0.35 bits per pixel per frame: photos change completely every frame, so they need far
     * more than filmed video. 10 to 20 Mbps, what phones record 1080p at.
     */
    private fun bitRate(width: Int, height: Int, fps: Float): Int =
        (width.toLong() * height * fps * 0.35).toLong().coerceIn(10_000_000L, 20_000_000L).toInt()
}
