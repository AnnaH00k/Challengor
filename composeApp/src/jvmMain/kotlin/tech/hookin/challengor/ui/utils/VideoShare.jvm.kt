package tech.hookin.challengor.ui.utils

import androidx.compose.runtime.Composable

/** Desktop has no video encoder, so there's never a video to share. */
@Composable
actual fun rememberVideoSharer(): ((fileName: String, mp4: ByteArray) -> Unit)? = null
