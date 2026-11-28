package tech.hookin.challengor.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.openFileSaver
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.launch
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

actual fun ImageBitmap.encodeToPng(): ByteArray =
    Image.makeFromBitmap(asSkiaBitmap()).encodeToData(EncodedImageFormat.PNG)?.bytes
        ?: error("Couldn't encode the image as PNG")

/** Desktop has no share sheet, so the image is saved where the user picks. */
@Composable
actual fun rememberImageSharer(): (fileName: String, png: ByteArray) -> Unit {
    val scope = rememberCoroutineScope()
    return remember {
        { fileName, png ->
            scope.launch {
                runCatching {
                    FileKit.openFileSaver(suggestedName = fileName.removeSuffix(".png"), extension = "png")?.write(png)
                }
            }
        }
    }
}
