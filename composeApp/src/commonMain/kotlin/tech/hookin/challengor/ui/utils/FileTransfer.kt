package tech.hookin.challengor.ui.utils

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import io.github.vinceglb.filekit.dialogs.FileKitMode
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.readString
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.hookin.challengor.data.ImportLimits

/**
 * Hands a text file to the user: the share sheet on phones, a save dialog on desktop
 * and a download in the browser. [fileName] includes the extension.
 */
@Composable
expect fun rememberFileSender(): (fileName: String, content: String) -> Unit

/** A file the user picked in [rememberFileOpener]. */
sealed interface OpenedFile {
    data class Text(val text: String) : OpenedFile

    /** Read as bytes, for files that may be binary (e.g. PDFs); only from [rememberFilesOpener]. */
    class Bytes(val bytes: ByteArray) : OpenedFile

    /** Bigger than any Challengor file can be; it wasn't read at all. */
    data object TooLarge : OpenedFile

    data object Unreadable : OpenedFile
}

/**
 * Opens a file picker and passes the picked file to [onFile]. Files over [maxBytes] aren't read,
 * so a huge or wrong file can't freeze the app. Nothing happens if the user cancels.
 */
@Composable
fun rememberFileOpener(
    maxBytes: Long = ImportLimits.MAX_FILE_BYTES,
    onFile: (OpenedFile) -> Unit,
): () -> Unit {
    val scope = rememberCoroutineScope()
    val currentOnFile by rememberUpdatedState(onFile)
    // No extension filter: files received via messengers often lose their file type.
    val launcher = rememberFilePickerLauncher { file ->
        if (file != null) scope.launch {
            val size = runCatching { file.size() }.getOrNull()
            val opened = when {
                size != null && size > maxBytes -> OpenedFile.TooLarge
                else -> withContext(Dispatchers.Default) { runCatching { file.readString() }.getOrNull() }
                    ?.let { OpenedFile.Text(it) }
                    ?: OpenedFile.Unreadable
            }
            currentOnFile(opened)
        }
    }
    return { launcher.launch() }
}

/**
 * Like [rememberFileOpener], but the user can pick several files at once and they are read as
 * [OpenedFile.Bytes]; [onFiles] gets them in the order picked. Nothing happens if the user cancels.
 */
@Composable
fun rememberFilesOpener(
    maxBytes: Long = ImportLimits.MAX_FILE_BYTES,
    onFiles: (List<OpenedFile>) -> Unit,
): () -> Unit {
    val scope = rememberCoroutineScope()
    val currentOnFiles by rememberUpdatedState(onFiles)
    val launcher = rememberFilePickerLauncher(mode = FileKitMode.Multiple()) { files ->
        if (!files.isNullOrEmpty()) scope.launch {
            val opened = withContext(Dispatchers.Default) {
                files.map { file ->
                    val size = runCatching { file.size() }.getOrNull()
                    if (size != null && size > maxBytes) {
                        OpenedFile.TooLarge
                    } else {
                        runCatching { file.readBytes() }.getOrNull()?.let { OpenedFile.Bytes(it) } ?: OpenedFile.Unreadable
                    }
                }
            }
            currentOnFiles(opened)
        }
    }
    return { launcher.launch() }
}

/** File name without characters that file systems or messengers don't like. */
fun safeFileName(name: String): String =
    name.replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(' ', '-').ifEmpty { "challenge" }.take(40)

/**
 * For phones: asks whether to save the file on the device or share it, then runs [save] or [share].
 * Shows its own dialog, so call it where the dialog may appear.
 */
@Composable
internal fun rememberSaveOrShare(
    save: suspend (fileName: String, content: String) -> Unit,
    share: suspend (fileName: String, content: String) -> Unit,
): (fileName: String, content: String) -> Unit {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Pair<String, String>?>(null) }

    pending?.let { (fileName, content) ->
        fun run(action: suspend (String, String) -> Unit) {
            pending = null
            scope.launch { runCatching { action(fileName, content) } }
        }
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Export file") },
            text = { Text("Save it on this device or send it to someone?") },
            confirmButton = { TextButton(onClick = { run(share) }) { Text("Share") } },
            dismissButton = { TextButton(onClick = { run(save) }) { Text("Save to device") } },
        )
    }
    return { fileName, content -> pending = fileName to content }
}
