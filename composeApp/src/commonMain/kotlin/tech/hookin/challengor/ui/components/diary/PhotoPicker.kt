package tech.hookin.challengor.ui.components.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.readBytes
import kotlinx.coroutines.launch

/** Ways to get a new photo. [takePhoto] is `null` where there's no camera to open (desktop, web). */
class PhotoPicker(
    val chooseFromGallery: () -> Unit,
    val takePhoto: (() -> Unit)?,
)

/**
 * The gallery picker plus, on phones, the camera. [onPicked] gets the image bytes,
 * or `null` if the picked file couldn't be read; nothing happens if the user cancels.
 */
@Composable
fun rememberPhotoPicker(onPicked: (ByteArray?) -> Unit): PhotoPicker {
    val scope = rememberCoroutineScope()
    val currentOnPicked by rememberUpdatedState(onPicked)
    val gallery = rememberFilePickerLauncher(type = FileKitType.Image) { file ->
        if (file != null) scope.launch { currentOnPicked(runCatching { file.readBytes() }.getOrNull()) }
    }
    val camera = rememberCameraLauncher { currentOnPicked(it) }
    return remember(gallery, camera) { PhotoPicker(chooseFromGallery = gallery::launch, takePhoto = camera) }
}

/**
 * Opens the camera and passes the photo's bytes to [onPhoto] (`null` if unreadable; not called on cancel).
 * Returns `null` where there is no camera picker.
 */
@Composable
internal expect fun rememberCameraLauncher(onPhoto: (ByteArray?) -> Unit): (() -> Unit)?
