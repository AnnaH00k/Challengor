package tech.hookin.challengor.ui.utils

import android.content.ClipData
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File

actual fun ImageBitmap.encodeToPng(): ByteArray {
    val bitmap = asAndroidBitmap().let {
        // Captured layers can be hardware bitmaps, whose pixels can't be read directly.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && it.config == Bitmap.Config.HARDWARE) {
            it.copy(Bitmap.Config.ARGB_8888, false)
        } else {
            it
        }
    }
    return ByteArrayOutputStream().use { out ->
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
    }
}

/**
 * Writes the image to `cache/share` and opens the share sheet with it as `image/png`, so
 * messengers and Instagram offer to post it. The file provider is declared in the manifest.
 */
@Composable
actual fun rememberImageSharer(): (fileName: String, png: ByteArray) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    return remember(context) {
        { fileName, png ->
            scope.launch {
                val uri = runCatching {
                    withContext(Dispatchers.IO) {
                        val folder = File(context.cacheDir, SHARE_FOLDER).apply { mkdirs() }
                        val file = File(folder, fileName).apply { writeBytes(png) }
                        FileProvider.getUriForFile(context, "${context.packageName}.share.fileprovider", file)
                    }
                }.getOrNull() ?: return@launch
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    // ClipData makes the chooser show a preview and passes the read permission on.
                    clipData = ClipData.newRawUri(null, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Share image"))
            }
        }
    }
}

private const val SHARE_FOLDER = "share"
