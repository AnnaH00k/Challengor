package tech.hookin.challengor.data

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.useContents
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AVFoundation.AVAssetWriter
import platform.AVFoundation.AVAssetWriterInput
import platform.AVFoundation.AVAssetWriterInputPixelBufferAdaptor
import platform.AVFoundation.AVAssetWriterStatusCompleted
import platform.AVFoundation.AVFileTypeMPEG4
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVVideoAverageBitRateKey
import platform.AVFoundation.AVVideoCodecKey
import platform.AVFoundation.AVVideoCodecTypeH264
import platform.AVFoundation.AVVideoCompressionPropertiesKey
import platform.AVFoundation.AVVideoHeightKey
import platform.AVFoundation.AVVideoMaxKeyFrameIntervalKey
import platform.AVFoundation.AVVideoWidthKey
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextScaleCTM
import platform.CoreGraphics.CGContextSetInterpolationQuality
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGContextTranslateCTM
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.kCGInterpolationHigh
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreMedia.CMTimeMake
import platform.CoreVideo.CVPixelBufferCreate
import platform.CoreVideo.CVPixelBufferGetBaseAddress
import platform.CoreVideo.CVPixelBufferGetBytesPerRow
import platform.CoreVideo.CVPixelBufferLockBaseAddress
import platform.CoreVideo.CVPixelBufferRef
import platform.CoreVideo.CVPixelBufferRefVar
import platform.CoreVideo.CVPixelBufferRelease
import platform.CoreVideo.CVPixelBufferUnlockBaseAddress
import platform.CoreVideo.kCVPixelFormatType_32BGRA
import platform.CoreVideo.kCVReturnSuccess
import platform.Foundation.NSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfURL
import platform.UIKit.UIGraphicsPopContext
import platform.UIKit.UIGraphicsPushContext
import platform.UIKit.UIImage
import platform.posix.memcpy
import tech.hookin.challengor.model.newId
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import kotlin.math.roundToLong

actual fun provideVideoEncoder(): VideoEncoder = IosVideoEncoder

/**
 * H.264 via AVAssetWriter: each frame is decoded as a UIImage (which applies the photo's
 * orientation), drawn letterboxed into a BGRA pixel buffer and appended at its frame time.
 */
@OptIn(ExperimentalForeignApi::class)
private object IosVideoEncoder : VideoEncoder {
    /** Fine enough for any fps between 1 and 60 without drift. */
    private const val TIMESCALE = 6000

    override val isSupported = true

    override suspend fun encode(
        frameCount: Int,
        frame: suspend (index: Int) -> ByteArray?,
        fps: Float,
        width: Int,
        height: Int,
    ): ByteArray? = withContext(Dispatchers.Default) {
        if (frameCount <= 0 || fps <= 0f || width <= 0 || height <= 0) return@withContext null
        val url = NSURL.fileURLWithPath(NSTemporaryDirectory() + "timelapse-${newId()}.mp4")
        try {
            encodeTo(url, frameCount, frame, fps, width, height)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        } finally {
            NSFileManager.defaultManager.removeItemAtURL(url, null)
        }
    }

    private suspend fun encodeTo(
        url: NSURL,
        frameCount: Int,
        frame: suspend (index: Int) -> ByteArray?,
        fps: Float,
        width: Int,
        height: Int,
    ): ByteArray? {
        val writer = AVAssetWriter.assetWriterWithURL(url, fileType = AVFileTypeMPEG4, error = null) ?: return null
        val settings = mapOf<Any?, Any?>(
            AVVideoCodecKey to AVVideoCodecTypeH264,
            AVVideoWidthKey to width,
            AVVideoHeightKey to height,
            AVVideoCompressionPropertiesKey to mapOf<Any?, Any?>(
                AVVideoAverageBitRateKey to bitRate(width, height, fps),
                AVVideoMaxKeyFrameIntervalKey to fps.roundToInt().coerceAtLeast(1),
            ),
        )
        val input = AVAssetWriterInput.assetWriterInputWithMediaType(AVMediaTypeVideo, outputSettings = settings)
        input.expectsMediaDataInRealTime = false
        val adaptor = AVAssetWriterInputPixelBufferAdaptor.assetWriterInputPixelBufferAdaptorWithAssetWriterInput(
            input,
            sourcePixelBufferAttributes = null,
        )
        if (!writer.canAddInput(input)) return null
        writer.addInput(input)
        if (!writer.startWriting()) return null
        writer.startSessionAtSourceTime(CMTimeMake(0, TIMESCALE))

        var written = 0L
        for (i in 0 until frameCount) {
            val bytes = frame(i) ?: continue
            val image = UIImage(data = bytes.toNSData()) ?: continue
            val buffer = pixelBuffer(width, height) ?: continue
            try {
                draw(image, buffer, width, height)
                while (!input.readyForMoreMediaData) delay(5)
                if (!adaptor.appendPixelBuffer(buffer, withPresentationTime = frameTime(written, fps))) break
                written++
            } finally {
                CVPixelBufferRelease(buffer)
            }
        }
        input.markAsFinished()
        if (written == 0L) {
            writer.cancelWriting()
            return null
        }
        // Without an end time the last frame would get no duration at all.
        writer.endSessionAtSourceTime(frameTime(written, fps))
        suspendCancellableCoroutine { cont -> writer.finishWritingWithCompletionHandler { cont.resume(Unit) } }
        if (writer.status != AVAssetWriterStatusCompleted) return null
        return NSData.dataWithContentsOfURL(url)?.toByteArray()
    }

    private fun frameTime(index: Long, fps: Float) = CMTimeMake((index * TIMESCALE / fps.toDouble()).roundToLong(), TIMESCALE)

    private fun pixelBuffer(width: Int, height: Int): CVPixelBufferRef? = memScoped {
        val out = alloc<CVPixelBufferRefVar>()
        val status = CVPixelBufferCreate(null, width.convert(), height.convert(), kCVPixelFormatType_32BGRA, null, out.ptr)
        if (status == kCVReturnSuccess) out.value else null
    }

    /** Fills the buffer with the background colour and draws [image] centred, as large as it fits. */
    private fun draw(image: UIImage, buffer: CVPixelBufferRef, width: Int, height: Int) {
        CVPixelBufferLockBaseAddress(buffer, 0u)
        val colorSpace = CGColorSpaceCreateDeviceRGB()
        val context = CGBitmapContextCreate(
            data = CVPixelBufferGetBaseAddress(buffer),
            width = width.convert(),
            height = height.convert(),
            bitsPerComponent = 8u,
            bytesPerRow = CVPixelBufferGetBytesPerRow(buffer),
            space = colorSpace,
            bitmapInfo = CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst.value or kCGBitmapByteOrder32Little,
        )
        try {
            if (context == null) return
            // Same dark green as the share images.
            CGContextSetRGBFillColor(context, 0x1F / 255.0, 0x2C / 255.0, 0x13 / 255.0, 1.0)
            CGContextFillRect(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()))
            CGContextSetInterpolationQuality(context, kCGInterpolationHigh)
            // UIKit draws top-down, Core Graphics bottom-up.
            CGContextTranslateCTM(context, 0.0, height.toDouble())
            CGContextScaleCTM(context, 1.0, -1.0)
            val (imageWidth, imageHeight) = image.size.useContents { this.width to this.height }
            if (imageWidth <= 0.0 || imageHeight <= 0.0) return
            val scale = minOf(width / imageWidth, height / imageHeight)
            val w = imageWidth * scale
            val h = imageHeight * scale
            UIGraphicsPushContext(context)
            image.drawInRect(CGRectMake((width - w) / 2, (height - h) / 2, w, h))
            UIGraphicsPopContext()
        } finally {
            CGContextRelease(context)
            CGColorSpaceRelease(colorSpace)
            CVPixelBufferUnlockBaseAddress(buffer, 0u)
        }
    }

    /** Roughly 0.15 bits per pixel per frame, enough for photos that change every frame. */
    private fun bitRate(width: Int, height: Int, fps: Float): Long =
        (width.toLong() * height * fps * 0.15).toLong().coerceIn(4_000_000L, 20_000_000L)

    private fun ByteArray.toNSData(): NSData = usePinned { pinned ->
        NSData.create(bytes = pinned.addressOf(0), length = size.convert())
    }

    private fun NSData.toByteArray(): ByteArray {
        val size = length.toInt()
        val bytes = ByteArray(size)
        if (size > 0) bytes.usePinned { pinned -> memcpy(pinned.addressOf(0), this.bytes, length) }
        return bytes
    }
}
