package tech.hookin.challengor.worklapse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.cacheDir
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.write
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.readValue
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.AVFoundation.AVAuthorizationStatusAuthorized
import platform.AVFoundation.AVAuthorizationStatusNotDetermined
import platform.AVFoundation.AVCaptureConnection
import platform.AVFoundation.AVCaptureDevice
import platform.AVFoundation.AVCaptureDeviceInput
import platform.AVFoundation.AVCaptureDevicePositionBack
import platform.AVFoundation.AVCaptureDevicePositionFront
import platform.AVFoundation.AVCaptureDeviceTypeBuiltInWideAngleCamera
import platform.AVFoundation.AVCaptureOutput
import platform.AVFoundation.AVCaptureSession
import platform.AVFoundation.AVCaptureSessionPreset1920x1080
import platform.AVFoundation.AVCaptureVideoDataOutput
import platform.AVFoundation.AVCaptureVideoDataOutputSampleBufferDelegateProtocol
import platform.AVFoundation.AVCaptureVideoOrientationPortrait
import platform.AVFoundation.AVCaptureVideoPreviewLayer
import platform.AVFoundation.AVLayerVideoGravityResizeAspectFill
import platform.AVFoundation.AVMediaTypeVideo
import platform.AVFoundation.AVPlayer
import platform.AVFoundation.AVPlayerItem
import platform.AVFoundation.AVPlayerItemDidPlayToEndTimeNotification
import platform.AVFoundation.AVPlayerLayer
import platform.AVFoundation.authorizationStatusForMediaType
import platform.AVFoundation.currentItem
import platform.AVFoundation.pause
import platform.AVFoundation.defaultDeviceWithDeviceType
import platform.AVFoundation.muted
import platform.AVFoundation.play
import platform.AVFoundation.requestAccessForMediaType
import platform.AVFoundation.seekToTime
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRect
import platform.CoreImage.CIContext
import platform.CoreImage.CIImage
import platform.CoreImage.createCGImage
import platform.CoreMedia.CMSampleBufferGetImageBuffer
import platform.CoreMedia.CMSampleBufferRef
import platform.CoreMedia.kCMTimeZero
import platform.CoreVideo.kCVPixelBufferPixelFormatTypeKey
import platform.CoreVideo.kCVPixelFormatType_32BGRA
import platform.Foundation.NSData
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.Foundation.NSURL
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHPhotoLibrary
import platform.QuartzCore.CALayer
import platform.QuartzCore.CATransaction
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationDidEnterBackgroundNotification
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIImage
import platform.UIKit.UIImageJPEGRepresentation
import platform.UIKit.UIView
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNUserNotificationCenter
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.darwin.dispatch_queue_create
import platform.posix.memcpy
import tech.hookin.challengor.model.CameraFacing
import kotlin.coroutines.resume

actual fun provideWorkLapseRecorder(capture: WorkLapseCapture): WorkLapseRecorder = IosWorkLapseRecorder(capture)

/**
 * The limited iOS recorder: an `AVCaptureSession` that films only while Challengor is on screen.
 * iOS doesn't let apps use the camera in the background, so leaving the app pauses the recording
 * (with a notification to come back) and the user resumes it by hand.
 */
@OptIn(ExperimentalForeignApi::class)
private class IosWorkLapseRecorder(private val capture: WorkLapseCapture) : WorkLapseRecorder {
    private val queue = dispatch_queue_create("tech.hookin.challengor.worklapse", null)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val delegate = FrameDelegate(capture, scope)
    private var facing: CameraFacing? = null

    override val isSupported: Boolean
        get() = AVCaptureDevice.defaultDeviceWithMediaType(AVMediaTypeVideo) != null

    override val state: StateFlow<WorkLapseRecorderState> = capture.state

    init {
        NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIApplicationDidEnterBackgroundNotification,
            `object` = null,
            queue = NSOperationQueue.mainQueue,
        ) { _ ->
            if (capture.state.value.status == RecorderStatus.RECORDING) {
                capture.pause(auto = true)
                remindToResume()
            }
        }
    }

    override fun start(id: String, camera: CameraFacing) {
        capture.start(id, camera)
        open(camera)
    }

    override fun pause() = capture.pause()

    override fun resume() {
        capture.resume()
        capture.state.value.takeIf { it.active }?.let { open(it.camera) }
    }

    override fun stop(): String? {
        val id = capture.stop()
        close()
        return id
    }

    /** Starts the camera session for [camera], or keeps the one that runs already. */
    private fun open(camera: CameraFacing) {
        val running = IosCamera.session.value
        if (running != null && facing == camera) {
            dispatch_async(queue) { if (!running.running) running.startRunning() }
            return
        }
        close()
        val position = if (camera == CameraFacing.FRONT) AVCaptureDevicePositionFront else AVCaptureDevicePositionBack
        val device = AVCaptureDevice.defaultDeviceWithDeviceType(AVCaptureDeviceTypeBuiltInWideAngleCamera, AVMediaTypeVideo, position)
            ?: return capture.pause(auto = true)
        val input = AVCaptureDeviceInput.deviceInputWithDevice(device, error = null) ?: return capture.pause(auto = true)
        val output = AVCaptureVideoDataOutput().apply {
            videoSettings = mapOf<Any?, Any?>(kCVPixelBufferPixelFormatTypeKey to kCVPixelFormatType_32BGRA)
            alwaysDiscardsLateVideoFrames = true
            setSampleBufferDelegate(delegate, queue)
        }
        val session = AVCaptureSession()
        session.beginConfiguration()
        if (session.canSetSessionPreset(AVCaptureSessionPreset1920x1080)) session.sessionPreset = AVCaptureSessionPreset1920x1080
        if (session.canAddInput(input)) session.addInput(input)
        if (session.canAddOutput(output)) session.addOutput(output)
        // Upright portrait frames, mirrored for the front camera like the preview.
        output.connectionWithMediaType(AVMediaTypeVideo)?.let { connection ->
            if (connection.isVideoOrientationSupported()) connection.videoOrientation = AVCaptureVideoOrientationPortrait
            if (connection.isVideoMirroringSupported()) {
                connection.automaticallyAdjustsVideoMirroring = false
                connection.videoMirrored = camera == CameraFacing.FRONT
            }
        }
        session.commitConfiguration()
        facing = camera
        IosCamera.session.value = session
        dispatch_async(queue) { session.startRunning() }
    }

    private fun close() {
        val session = IosCamera.session.value ?: return
        IosCamera.session.value = null
        facing = null
        dispatch_async(queue) { session.stopRunning() }
    }

    /** The app can't film in the background; a notification says how to go on. */
    private fun remindToResume() {
        val content = UNMutableNotificationContent().apply {
            setTitle("Work timelapse paused")
            setBody("Open Challengor to continue recording.")
        }
        val request = UNNotificationRequest.requestWithIdentifier("worklapse-paused", content, trigger = null)
        UNUserNotificationCenter.currentNotificationCenter().addNotificationRequest(request, withCompletionHandler = null)
    }
}

/** The running session, for the preview bubble. */
private object IosCamera {
    val session = MutableStateFlow<AVCaptureSession?>(null)
}

/** Receives the camera frames on the session queue and saves one whenever the capture asks for it. */
@OptIn(ExperimentalForeignApi::class)
private class FrameDelegate(
    private val capture: WorkLapseCapture,
    private val scope: CoroutineScope,
) : NSObject(), AVCaptureVideoDataOutputSampleBufferDelegateProtocol {
    private val context = CIContext()

    @ObjCSignatureOverride
    override fun captureOutput(
        output: AVCaptureOutput,
        didOutputSampleBuffer: CMSampleBufferRef?,
        fromConnection: AVCaptureConnection,
    ) {
        if (!capture.frameDue()) return
        val jpeg = didOutputSampleBuffer?.let { toJpeg(it) }
        scope.launch { capture.saveFrame(jpeg) }
    }

    private fun toJpeg(buffer: CMSampleBufferRef): ByteArray? {
        val pixels = CMSampleBufferGetImageBuffer(buffer) ?: return null
        val image = CIImage.imageWithCVPixelBuffer(pixels)
        val cgImage = context.createCGImage(image, fromRect = image.extent) ?: return null
        val data = UIImageJPEGRepresentation(UIImage.imageWithCGImage(cgImage), FRAME_JPEG_QUALITY)
        CGImageRelease(cgImage)
        return data?.toByteArray()
    }
}

private const val FRAME_JPEG_QUALITY = 0.9

/** A view whose camera or video layer always fills it. */
@OptIn(ExperimentalForeignApi::class)
private class LayerView(private val content: CALayer) : UIView(frame = platform.CoreGraphics.CGRectZero.readValue()) {
    init {
        layer.addSublayer(content)
        clipsToBounds = true
    }

    override fun layoutSubviews() {
        super.layoutSubviews()
        CATransaction.begin()
        CATransaction.setDisableActions(true)
        content.frame = bounds
        CATransaction.commit()
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun WorkLapseCameraPreview(modifier: Modifier) {
    val session by IosCamera.session.collectAsState()
    val current = session ?: return
    val layer = remember(current) {
        AVCaptureVideoPreviewLayer(session = current).apply { videoGravity = AVLayerVideoGravityResizeAspectFill }
    }
    UIKitView(
        factory = { LayerView(layer) },
        modifier = modifier,
        properties = UIKitInteropProperties(interactionMode = null),
    )
}

@Composable
actual fun rememberCameraPermission(): CameraPermission {
    var status by remember { mutableStateOf(AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)) }
    return remember(status) {
        object : CameraPermission {
            override val granted = status == AVAuthorizationStatusAuthorized

            override fun request(onResult: (Boolean) -> Unit) {
                if (granted) return onResult(true)
                if (status == AVAuthorizationStatusNotDetermined) {
                    AVCaptureDevice.requestAccessForMediaType(AVMediaTypeVideo) { ok ->
                        dispatch_async(dispatch_get_main_queue()) {
                            status = AVCaptureDevice.authorizationStatusForMediaType(AVMediaTypeVideo)
                            onResult(ok)
                        }
                    }
                } else {
                    // Said no before: iOS doesn't ask twice, only the settings can change it.
                    NSURL.URLWithString(UIApplicationOpenSettingsURLString)?.let {
                        UIApplication.sharedApplication.openURL(it, options = emptyMap<Any?, Any>(), completionHandler = null)
                    }
                    onResult(false)
                }
            }
        }
    }
}

/**
 * The file URL of [path]. FileKit's `absolutePath()` is already a `file://` URL string on iOS;
 * `fileURLWithPath` would turn that into a path that doesn't exist (nothing played or saved).
 */
private fun fileUrl(path: String): NSURL =
    if (path.startsWith("file:")) NSURL(string = path) else NSURL.fileURLWithPath(path)

/** Saves to Photos (asks for add-only access the first time; `NSPhotoLibraryAddUsageDescription`). */
@Composable
actual fun rememberVideoGallerySaver(): ((fileName: String, mp4: ByteArray, onDone: (saved: Boolean) -> Unit) -> Unit)? {
    val scope = rememberCoroutineScope()
    return remember {
        { fileName, mp4, onDone ->
            scope.launch {
                val file = FileKit.cacheDir / fileName
                val saved = runCatching {
                    file.write(mp4)
                    if (!photosAccess()) return@runCatching false
                    saveToPhotos(fileUrl(file.absolutePath()))
                }.getOrDefault(false)
                runCatching { file.delete(mustExist = false) }
                onDone(saved)
            }
        }
    }
}

private suspend fun photosAccess(): Boolean = suspendCancellableCoroutine { cont ->
    PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { status ->
        cont.resume(status == PHAuthorizationStatusAuthorized || status == PHAuthorizationStatusLimited)
    }
}

private suspend fun saveToPhotos(url: NSURL): Boolean = suspendCancellableCoroutine { cont ->
    PHPhotoLibrary.sharedPhotoLibrary().performChanges(
        { PHAssetChangeRequest.creationRequestForAssetFromVideoAtFileURL(url) },
        completionHandler = { ok, _ -> cont.resume(ok) },
    )
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun LoopingVideoPlayer(path: String, modifier: Modifier) {
    val player = remember(path) {
        AVPlayer(playerItem = AVPlayerItem(uRL = fileUrl(path))).apply { muted = true }
    }
    DisposableEffect(player) {
        // Plays on a loop: back to the start at the end.
        val observer = NSNotificationCenter.defaultCenter.addObserverForName(
            name = AVPlayerItemDidPlayToEndTimeNotification,
            `object` = player.currentItem,
            queue = NSOperationQueue.mainQueue,
        ) { _ ->
            player.seekToTime(kCMTimeZero.readValue())
            player.play()
        }
        player.play()
        onDispose {
            NSNotificationCenter.defaultCenter.removeObserver(observer)
            player.pause()
        }
    }
    val layer = remember(player) { AVPlayerLayer.playerLayerWithPlayer(player) }
    UIKitView(
        factory = { LayerView(layer) },
        modifier = modifier,
        properties = UIKitInteropProperties(interactionMode = null),
    )
}

@OptIn(ExperimentalForeignApi::class)
private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    val bytes = ByteArray(size)
    if (size > 0) bytes.usePinned { pinned -> memcpy(pinned.addressOf(0), this.bytes, length) }
    return bytes
}
