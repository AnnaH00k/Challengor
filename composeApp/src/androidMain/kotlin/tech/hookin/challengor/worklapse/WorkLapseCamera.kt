package tech.hookin.challengor.worklapse

import android.Manifest
import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.concurrent.futures.await
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tech.hookin.challengor.R
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.appContext
import tech.hookin.challengor.model.CameraFacing
import tech.hookin.challengor.notifications.AndroidNotifications
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Films a work timelapse while Challengor is on screen. Like on iOS, the camera never runs in the
 * background: it is bound to the app's process lifecycle, so CameraX closes it when the app leaves the
 * screen. The recording then pauses itself ([WorkLapseCapture.pause] with `auto`), a notification says
 * how to go on, and the user resumes with ▶ in the bubble.
 *
 * CameraX analysis frames are handed to the shared [WorkLapseCapture], which decides when a frame is due;
 * while paused, frames are ignored but the camera stays bound, so resuming is instant. While the bubble
 * is on screen, [WorkLapseCameraBridge.surfaceProvider] adds a live preview.
 */
internal object WorkLapseCamera {
    private val capture get() = AppContainer.shared.workLapseCapture
    private val owner: LifecycleOwner get() = ProcessLifecycleOwner.get()
    private val main = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val analysisExecutor = Executors.newSingleThreadExecutor()

    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var preview: Preview? = null
    private var boundFacing: CameraFacing? = null
    private var job: Job? = null
    private var watchingApp = false

    /** Opens the camera for the running recording, if it isn't open yet. It closes itself when the recording ends. */
    fun open(context: Context) {
        main.launch {
            watchApp(context)
            if (job != null) return@launch
            val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
            if (!capture.state.value.active || !allowed) {
                if (!allowed) capture.pause(auto = true)
                return@launch
            }
            job = launch { run(context) }
        }
    }

    private suspend fun run(context: Context) {
        val cameraProvider = runCatching { ProcessCameraProvider.getInstance(context).await() }.getOrNull()
        if (cameraProvider == null) {
            capture.pause(auto = true)
            job = null
            return
        }
        provider = cameraProvider
        combine(
            capture.state.map { it.active to it.camera }.distinctUntilChanged(),
            WorkLapseCameraBridge.surfaceProvider,
        ) { (active, facing), surface -> Triple(active, facing, surface) }
            .collect { (active, facing, surface) ->
                if (active) bind(facing, surface) else close()
            }
    }

    private fun close() {
        runCatching { provider?.unbindAll() }
        analysis = null
        preview = null
        boundFacing = null
        NotificationManagerCompat.from(appContext()).cancel(NOTIFICATION_ID)
        val running = job
        job = null
        running?.cancel()
    }

    /** Leaving the app pauses a running recording: Android doesn't let the camera film in the background. */
    private fun watchApp(context: Context) {
        if (watchingApp) return
        watchingApp = true
        owner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStop(owner: LifecycleOwner) {
                if (capture.state.value.status == RecorderStatus.RECORDING) {
                    capture.pause(auto = true)
                    remindToResume(context)
                }
            }

            override fun onStart(owner: LifecycleOwner) {
                NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
            }
        })
    }

    private fun bind(facing: CameraFacing, surface: Preview.SurfaceProvider?) {
        val cameraProvider = provider ?: return
        val selector = if (facing == CameraFacing.FRONT) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        if (boundFacing != facing || analysis == null) {
            cameraProvider.unbindAll()
            preview = null
            val useCase = ImageAnalysis.Builder()
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER),
                        )
                        .build(),
                )
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            useCase.setAnalyzer(analysisExecutor) { image -> analyze(image, facing) }
            val ok = runCatching { cameraProvider.bindToLifecycle(owner, selector, useCase) }.isSuccess
            if (!ok) {
                // No such camera, or it's in use by another app.
                capture.pause(auto = true)
                return
            }
            analysis = useCase
            boundFacing = facing
        }
        val current = preview
        if (surface == null && current != null) {
            cameraProvider.unbind(current)
            preview = null
        } else if (surface != null) {
            if (current != null) {
                current.surfaceProvider = surface
            } else {
                val useCase = Preview.Builder().build().also { it.surfaceProvider = surface }
                if (runCatching { cameraProvider.bindToLifecycle(owner, selector, useCase) }.isSuccess) preview = useCase
            }
        }
    }

    private fun analyze(image: ImageProxy, facing: CameraFacing) {
        image.use {
            if (!capture.frameDue()) return
            val jpeg = runCatching { toJpeg(it, mirror = facing == CameraFacing.FRONT) }.getOrNull()
            // Not tied to the camera: once due, the frame must be handed over even if the recording ends now.
            frameScope.launch { capture.saveFrame(jpeg) }
        }
    }

    /** "Work timelapse paused": tapping it brings Challengor back where the user left it. */
    @SuppressLint("MissingPermission") // checked by AndroidNotifications.canPost
    private fun remindToResume(context: Context) {
        if (!AndroidNotifications.canPost(context)) return
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
        val open = PendingIntent.getActivity(context, NOTIFICATION_ID, launch, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val notification = NotificationCompat.Builder(context, AndroidNotifications.CHANNEL_WORKLAPSE)
            .setSmallIcon(R.drawable.ic_stat_challengor)
            .setContentTitle("Work timelapse paused")
            .setContentText("Open Challengor to continue recording.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    private const val NOTIFICATION_ID = 7_302

    /** Longer side of the saved frames: 1080p, as the video. */
    private const val FRAME_SIZE = 1920
    private const val JPEG_QUALITY = 90

    /** The frame upright as the user saw it, mirrored for the front camera like a mirror, as JPEG. */
    internal fun toJpeg(image: ImageProxy, mirror: Boolean): ByteArray {
        val source = image.toBitmap()
        val scale = (FRAME_SIZE.toFloat() / max(source.width, source.height)).coerceAtMost(1f)
        val matrix = Matrix().apply {
            postRotate(image.imageInfo.rotationDegrees.toFloat())
            if (mirror) postScale(-1f, 1f)
            if (scale < 1f) postScale(scale, scale)
        }
        val upright = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        return ByteArrayOutputStream().use { out ->
            upright.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            if (upright !== source) upright.recycle()
            source.recycle()
            out.toByteArray()
        }
    }
}

/** Saves frames; outlives the camera, since [WorkLapseCapture.saveFrame] must follow every due frame. */
private val frameScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Hands the bubble's preview surface to the camera; both live in the app's process. */
internal object WorkLapseCameraBridge {
    val surfaceProvider = MutableStateFlow<Preview.SurfaceProvider?>(null)
}
