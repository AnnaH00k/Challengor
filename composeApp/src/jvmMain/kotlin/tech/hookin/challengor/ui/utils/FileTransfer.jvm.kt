package tech.hookin.challengor.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.openFileSaver
import io.github.vinceglb.filekit.writeString
import kotlinx.coroutines.launch

/** Desktop has no share sheet, so the file is saved where the user picks. */
@Composable
actual fun rememberFileSender(): (fileName: String, content: String) -> Unit {
    val scope = rememberCoroutineScope()
    return remember {
        { fileName, content ->
            scope.launch {
                val file = FileKit.openFileSaver(
                    suggestedName = fileName.substringBeforeLast('.'),
                    extension = fileName.substringAfterLast('.', "json"),
                )
                file?.writeString(content)
            }
        }
    }
}
