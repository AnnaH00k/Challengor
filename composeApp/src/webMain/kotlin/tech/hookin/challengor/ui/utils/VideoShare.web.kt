package tech.hookin.challengor.ui.utils

import androidx.compose.runtime.Composable

/** The web version keeps no photos, so there's never a video to share. */
@Composable
actual fun rememberVideoSharer(): ((fileName: String, mp4: ByteArray) -> Unit)? = null
