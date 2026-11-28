package tech.hookin.challengor.ui.components.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.dialogs.compose.rememberCameraPickerLauncher
import io.github.vinceglb.filekit.readBytes
import kotlinx.coroutines.launch

/** The system camera; the shot lands in the cache folder and is removed once read. */
@Composable
internal actual fun rememberCameraLauncher(onPhoto: (ByteArray?) -> Unit): (() -> Unit)? {
    val scope = rememberCoroutineScope()
    val currentOnPhoto by rememberUpdatedState(onPhoto)
    val launcher = rememberCameraPickerLauncher { file ->
        if (file != null) {
            scope.launch {
                val bytes = runCatching { file.readBytes() }.getOrNull()
                runCatching { file.delete(mustExist = false) }
                currentOnPhoto(bytes)
            }
        }
    }
    return { launcher.launch() }
}
