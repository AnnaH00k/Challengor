package tech.hookin.challengor.ui.utils

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.cacheDir
import io.github.vinceglb.filekit.dialogs.shareFile
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.launch

/**
 * Writes the video to the cache folder and opens the share sheet with it; "Save Video" there
 * puts it into Photos (needs `NSPhotoLibraryAddUsageDescription` in Info.plist).
 */
@Composable
actual fun rememberVideoSharer(): ((fileName: String, mp4: ByteArray) -> Unit)? {
    val scope = rememberCoroutineScope()
    return remember {
        { fileName, mp4 ->
            scope.launch {
                runCatching {
                    val file = FileKit.cacheDir / fileName
                    file.write(mp4)
                    FileKit.shareFile(file)
                }
            }
        }
    }
}
