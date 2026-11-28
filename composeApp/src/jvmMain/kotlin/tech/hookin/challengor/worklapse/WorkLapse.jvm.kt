package tech.hookin.challengor.worklapse

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// The desktop app has no camera recorder; work timelapses are hidden there.

actual fun provideWorkLapseRecorder(capture: WorkLapseCapture): WorkLapseRecorder = NoWorkLapseRecorder(capture)

@Composable
actual fun WorkLapseCameraPreview(modifier: Modifier) = Unit

@Composable
actual fun rememberCameraPermission(): CameraPermission = NoCameraPermission

@Composable
actual fun rememberVideoGallerySaver(): ((fileName: String, mp4: ByteArray, onDone: (saved: Boolean) -> Unit) -> Unit)? = null

@Composable
actual fun LoopingVideoPlayer(path: String, modifier: Modifier) = Unit
