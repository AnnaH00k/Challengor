package tech.hookin.challengor.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.ImageBitmap

/** The image as PNG file bytes. */
expect fun ImageBitmap.encodeToPng(): ByteArray

/**
 * Hands a PNG image to the user: the share sheet on phones (so WhatsApp, Instagram & co. show up),
 * a save dialog on desktop and a download in the browser. [fileName] includes the `.png` extension.
 */
@Composable
expect fun rememberImageSharer(): (fileName: String, png: ByteArray) -> Unit
