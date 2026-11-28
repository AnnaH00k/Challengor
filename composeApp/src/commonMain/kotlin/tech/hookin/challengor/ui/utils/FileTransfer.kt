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
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.readString
import kotlinx.coroutines.launch

/**
 * Hands a text file to the user: the share sheet on phones, a save dialog on desktop
 * and a download in the browser. [fileName] includes the extension.
 */
@Composable
expect fun rememberFileSender(): (fileName: String, content: String) -> Unit

/**
 * Opens a file picker and passes the picked file's text to [onText].
 * [onText] gets `null` if the file couldn't be read; nothing happens if the user cancels.
 */
@Composable
fun rememberFileOpener(onText: (String?) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val currentOnText by rememberUpdatedState(onText)
    // No extension filter: files received via messengers often lose their file type.
    val launcher = rememberFilePickerLauncher { file ->
        if (file != null) scope.launch { currentOnText(runCatching { file.readString() }.getOrNull()) }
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
