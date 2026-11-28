package tech.hookin.challengor.worklapse

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Access to the camera for work timelapses. */
interface CameraPermission {
    val granted: Boolean

    /** Asks for access (or opens the settings when the user said no before); [onResult] gets the answer. */
    fun request(onResult: (Boolean) -> Unit)
}

@Composable
expect fun rememberCameraPermission(): CameraPermission

/** Always granted: for platforms without a recorder, where nothing ever asks. */
object NoCameraPermission : CameraPermission {
    override val granted = true
    override fun request(onResult: (Boolean) -> Unit) = onResult(true)
}

/**
 * Saves an MP4 to the phone's gallery: Movies/Challengor on Android, the Photos library on iOS.
 * The returned function reports `true` once the video is saved. `null` where there is no gallery.
 */
@Composable
expect fun rememberVideoGallerySaver(): ((fileName: String, mp4: ByteArray, onDone: (saved: Boolean) -> Unit) -> Unit)?

/** Plays the video at [path] (an absolute file path) on a loop, without sound controls. */
@Composable
expect fun LoopingVideoPlayer(path: String, modifier: Modifier = Modifier)
