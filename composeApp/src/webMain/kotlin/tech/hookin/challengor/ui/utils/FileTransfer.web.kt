package tech.hookin.challengor.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.download
import kotlinx.coroutines.launch

/** The browser downloads the file. */
@Composable
actual fun rememberFileSender(): (fileName: String, content: String) -> Unit {
    val scope = rememberCoroutineScope()
    return remember {
        { fileName, content ->
            scope.launch { FileKit.download(content.encodeToByteArray(), fileName) }
        }
    }
}
