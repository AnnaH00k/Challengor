package tech.hookin.challengor.ui.utils

import androidx.compose.runtime.Composable

/**
 * Hands an MP4 video to the share sheet, so it can be posted to Instagram, TikTok, WhatsApp & co.
 * or saved to the gallery. `null` where videos can't be made (desktop, web).
 * [fileName] includes the `.mp4` extension.
 */
@Composable
expect fun rememberVideoSharer(): ((fileName: String, mp4: ByteArray) -> Unit)?
