package tech.hookin.challengor.worklapse

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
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
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import tech.hookin.challengor.R
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.model.CameraFacing
import tech.hookin.challengor.notifications.AndroidNotifications
import java.io.ByteArrayOutputStream
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.max

/**
 * Films a work timelapse: a camera foreground service, so recording goes on while the user is in
 * other apps or the screen is off, until they tap Stop. CameraX analysis frames are handed to the
 * shared [WorkLapseCapture], which decides when a frame is due; while paused, frames are ignored
 * but the camera stays bound, so resuming is instant.
 *
 * It follows the capture's state: it stops itself once the recording is no longer active. While the
 * app's bubble is on screen, [WorkLapseCameraBridge.surfaceProvider] adds a live preview.
 *
 * Android 14+ only lets a camera foreground service start while the app is visible, so it is only
 * started from the app's screens (see [AndroidWorkLapseRecorder.start]).
 */
class WorkLapseService : LifecycleService() {
    private val capture get() = AppContainer.shared.workLapseCapture
    private lateinit var analysisExecutor: ExecutorService
    private var camera: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null
    private var preview: Preview? = null
    private var boundFacing: CameraFacing? = null

    override fun onCreate() {
        super.onCreate()
        analysisExecutor = Executors.newSingleThreadExecutor()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        val state = capture.state.value
        val allowed = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (!state.active || !allowed) {
            stopSelf()
            return START_NOT_STICKY
        }
        val started = runCatching {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                WorkLapseNotification.build(this, state),
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA else 0,
            )
        }.isSuccess
        if (!started) {
            // E.g. started from the background on Android 14+: the camera can't be used now.
            capture.pause(auto = true)
            stopSelf()
            return START_NOT_STICKY
        }
        if (camera == null) startCamera()
        return START_NOT_STICKY
    }

    private fun startCamera() {
        lifecycleScope.launch {
            val provider = runCatching { ProcessCameraProvider.getInstance(this@WorkLapseService).await() }.getOrNull()
                ?: return@launch stopSelf()
            camera = provider
            observe()
        }
    }

    private fun observe() {
        // Ends the service with the recording, and keeps the camera and preview in line with it.
        lifecycleScope.launch {
            combine(
                capture.state.map { it.active to it.camera }.distinctUntilChanged(),
                WorkLapseCameraBridge.surfaceProvider,
            ) { (active, facing), surface -> Triple(active, facing, surface) }
                .collect { (active, facing, surface) ->
                    if (!active) {
                        stopSelf()
                    } else {
                        bind(facing, surface)
                    }
                }
        }
        // The notification follows pause / resume and shows the frame count now and then.
        lifecycleScope.launch {
            capture.state
                .map { it.copy(frameCount = it.frameCount / NOTIFICATION_FRAME_STEP) }
                .distinctUntilChanged()
                .collect { state ->
                    if (state.active) notify(WorkLapseNotification.build(this@WorkLapseService, capture.state.value))
                }
        }
    }

    private fun bind(facing: CameraFacing, surface: Preview.SurfaceProvider?) {
        val provider = camera ?: return
        val selector = if (facing == CameraFacing.FRONT) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        if (boundFacing != facing || analysis == null) {
            provider.unbindAll()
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
            val ok = runCatching { provider.bindToLifecycle(this, selector, useCase) }.isSuccess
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
            provider.unbind(current)
            preview = null
        } else if (surface != null) {
            if (current != null) {
                current.surfaceProvider = surface
            } else {
                val useCase = Preview.Builder().build().also { it.surfaceProvider = surface }
                if (runCatching { provider.bindToLifecycle(this, selector, useCase) }.isSuccess) preview = useCase
            }
        }
    }

    private fun analyze(image: ImageProxy, facing: CameraFacing) {
        image.use {
            if (!capture.frameDue()) return
            val jpeg = runCatching { toJpeg(it, mirror = facing == CameraFacing.FRONT) }.getOrNull()
            // Not the service's scope: once due, the frame must be handed over even if the service ends.
            frameScope.launch { capture.saveFrame(jpeg) }
        }
    }

    override fun onDestroy() {
        runCatching { camera?.unbindAll() }
        analysisExecutor.shutdown()
        NotificationManagerCompat.from(this).cancel(NOTIFICATION_ID)
        super.onDestroy()
    }

    @SuppressLint("MissingPermission") // a foreground service's own notification
    private fun notify(notification: Notification) {
        if (AndroidNotifications.canPost(this)) NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, notification)
    }

    companion object {
        const val NOTIFICATION_ID = 7_302

        /** The notification's frame count changes every this many frames, not on each one. */
        private const val NOTIFICATION_FRAME_STEP = 10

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
}

/** Saves frames; outlives the service, since [WorkLapseCapture.saveFrame] must follow every due frame. */
private val frameScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

/** Hands the bubble's preview surface to the service; both live in the app's process. */
internal object WorkLapseCameraBridge {
    val surfaceProvider = MutableStateFlow<Preview.SurfaceProvider?>(null)
}

/** "Recording work timelapse" with a running clock while recording, and Pause / Resume and Stop. */
internal object WorkLapseNotification {
    private const val ACTION_PAUSE = "tech.hookin.challengor.worklapse.PAUSE"
    private const val ACTION_RESUME = "tech.hookin.challengor.worklapse.RESUME"
    private const val ACTION_STOP = "tech.hookin.challengor.worklapse.STOP"

    fun build(context: Context, state: WorkLapseRecorderState): Notification {
        val paused = state.status == RecorderStatus.PAUSED
        val now = System.currentTimeMillis()
        val builder = NotificationCompat.Builder(context, AndroidNotifications.CHANNEL_WORKLAPSE)
            .setSmallIcon(R.drawable.ic_stat_challengor)
            .setContentTitle(if (paused) "Work timelapse paused" else "Recording work timelapse")
            .setContentText("${state.frameCount} frames")
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(AndroidNotifications.openTodayIntent(context))
            // The clock shows the recorded time; it stands still during a pause.
            .setUsesChronometer(!paused)
            .setShowWhen(!paused)
            .setWhen(now - state.elapsedMs(now))
        if (paused) {
            builder.setSubText(formatRecorded(state.elapsedMs(now)))
            builder.addAction(0, "Resume", action(context, ACTION_RESUME, 1))
        } else {
            builder.addAction(0, "Pause", action(context, ACTION_PAUSE, 1))
        }
        builder.addAction(0, "Stop", action(context, ACTION_STOP, 2))
        return builder.build()
    }

    private fun action(context: Context, action: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        context,
        WorkLapseService.NOTIFICATION_ID + code,
        Intent(context, WorkLapseActionReceiver::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun handle(action: String?) {
        val recorder = AppContainer.shared.workLapseRecorder
        when (action) {
            ACTION_PAUSE -> recorder.pause()
            ACTION_RESUME -> recorder.resume()
            ACTION_STOP -> recorder.stop()
        }
    }

    private fun formatRecorded(millis: Long): String {
        val seconds = millis / 1000
        val clock = "${(seconds / 60 % 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}"
        return if (seconds >= 3600) "${seconds / 3600}:$clock" else clock
    }
}

/** The notification's Pause / Resume and Stop buttons. */
class WorkLapseActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = WorkLapseNotification.handle(intent.action)
}
