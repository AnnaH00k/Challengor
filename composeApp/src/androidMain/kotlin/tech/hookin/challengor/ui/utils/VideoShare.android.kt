package tech.hookin.challengor.ui.utils

import android.content.ClipData
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Writes the video to `cache/share` (readable through [ShareFileProvider]) and opens the share
 * sheet with it as `video/mp4`, so Instagram, TikTok and messengers offer to post it.
 */
@Composable
actual fun rememberVideoSharer(): ((fileName: String, mp4: ByteArray) -> Unit)? {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(context) {
        { fileName, mp4 ->
            scope.launch {
                val uri = runCatching {
                    withContext(Dispatchers.IO) {
                        val folder = File(context.cacheDir, "share").apply { mkdirs() }
                        val file = File(folder, fileName).apply { writeBytes(mp4) }
                        FileProvider.getUriForFile(context, "${context.packageName}.share.fileprovider", file)
                    }
                }.getOrNull() ?: return@launch
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "video/mp4"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    // ClipData makes the chooser show a preview and passes the read permission on.
                    clipData = ClipData.newRawUri(null, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Share collage video"))
            }
        }
    }
}
