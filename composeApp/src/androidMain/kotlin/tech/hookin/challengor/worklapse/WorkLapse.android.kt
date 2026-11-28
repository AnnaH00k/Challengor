package tech.hookin.challengor.worklapse

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.hookin.challengor.data.appContext
import tech.hookin.challengor.model.CameraFacing
import java.io.File

actual fun provideWorkLapseRecorder(capture: WorkLapseCapture): WorkLapseRecorder = AndroidWorkLapseRecorder(capture)

/** Runs the recording in [WorkLapseService]; the shared [capture] holds the state. */
private class AndroidWorkLapseRecorder(private val capture: WorkLapseCapture) : WorkLapseRecorder {
    private val context: Context get() = appContext()

    override val isSupported: Boolean
        get() = context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

    override val state: StateFlow<WorkLapseRecorderState> = capture.state

    override fun start(id: String, camera: CameraFacing) {
        capture.start(id, camera)
        startService()
    }

    override fun pause() = capture.pause()

    override fun resume() {
        capture.resume()
        // The service may have ended without its camera (e.g. it was started from the background).
        startService()
    }

    override fun stop(): String? = capture.stop()

    private fun startService() {
        runCatching { ContextCompat.startForegroundService(context, Intent(context, WorkLapseService::class.java)) }
            .onFailure { capture.pause(auto = true) }
    }
}

@Composable
actual fun WorkLapseCameraPreview(modifier: Modifier) {
    val context = LocalContext.current
    // A TextureView, so the preview can be clipped to the bubble's rounded shape.
    val view = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    // Only while the app is on screen: in the background, the camera only feeds the recording.
    LifecycleStartEffect(view) {
        WorkLapseCameraBridge.surfaceProvider.value = view.surfaceProvider
        onStopOrDispose {
            if (WorkLapseCameraBridge.surfaceProvider.value === view.surfaceProvider) WorkLapseCameraBridge.surfaceProvider.value = null
        }
    }
    AndroidView(factory = { view }, modifier = modifier)
}

@Composable
actual fun rememberCameraPermission(): CameraPermission {
    val context = LocalContext.current
    fun check() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(check()) }
    var pendingResult by remember { mutableStateOf<((Boolean) -> Unit)?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        granted = ok
        pendingResult?.invoke(ok)
        pendingResult = null
    }
    // The user may change it in the system settings meanwhile.
    LifecycleResumeEffect(Unit) {
        granted = check()
        onPauseOrDispose { }
    }
    return remember(granted) {
        object : CameraPermission {
            override val granted = granted

            override fun request(onResult: (Boolean) -> Unit) {
                if (granted) return onResult(true)
                val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                if (!prefs.getBoolean(KEY_ASKED, false)) {
                    prefs.edit().putBoolean(KEY_ASKED, true).apply()
                    pendingResult = onResult
                    launcher.launch(Manifest.permission.CAMERA)
                    return
                }
                // Android stops asking after the user said no twice; ask once more, the settings are the fallback.
                pendingResult = { ok ->
                    if (!ok) openAppSettings(context)
                    onResult(ok)
                }
                launcher.launch(Manifest.permission.CAMERA)
            }
        }
    }
}

private fun openAppSettings(context: Context) {
    context.startActivity(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

private const val PREFS = "worklapse"
private const val KEY_ASKED = "camera_permission_asked"

@Composable
actual fun rememberVideoGallerySaver(): ((fileName: String, mp4: ByteArray, onDone: (saved: Boolean) -> Unit) -> Unit)? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    // Android 9 and older need the storage permission to write to the public Movies folder.
    val storage = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val action = pending
        pending = null
        if (ok) action?.invoke()
    }
    return remember(context) {
        { fileName, mp4, onDone ->
            val save = {
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { runCatching { saveToMovies(context, fileName, mp4) }.getOrDefault(false) }
                    onDone(ok)
                }
                Unit
            }
            val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
            if (needsPermission) {
                pending = save
                storage.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
            } else {
                save()
            }
        }
    }
}

/** Writes the video to `Movies/Challengor`, where the gallery apps find it. */
private fun saveToMovies(context: Context, fileName: String, mp4: ByteArray): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/Challengor")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: return false
        val written = runCatching { resolver.openOutputStream(uri)?.use { it.write(mp4) } != null }.getOrDefault(false)
        if (!written) {
            resolver.delete(uri, null, null)
            return false
        }
        values.clear()
        values.put(MediaStore.Video.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return true
    }
    @Suppress("DEPRECATION")
    val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "Challengor").apply { mkdirs() }
    val file = File(folder, fileName)
    file.writeBytes(mp4)
    MediaScannerConnection.scanFile(context, arrayOf(file.absolutePath), arrayOf("video/mp4"), null)
    return true
}

@Composable
actual fun LoopingVideoPlayer(path: String, modifier: Modifier) {
    AndroidView(
        factory = { context ->
            VideoView(context).apply {
                setOnPreparedListener { player ->
                    player.isLooping = true
                    player.setVolume(0f, 0f)
                    start()
                }
            }
        },
        update = { view ->
            if (view.tag != path) {
                view.tag = path
                view.setVideoPath(path)
            }
        },
        onRelease = { it.stopPlayback() },
        modifier = modifier,
    )
}
