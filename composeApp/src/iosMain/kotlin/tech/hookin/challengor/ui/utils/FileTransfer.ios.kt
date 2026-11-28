package tech.hookin.challengor.ui.utils

import androidx.compose.runtime.Composable
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.cacheDir
import io.github.vinceglb.filekit.dialogs.openFileSaver
import io.github.vinceglb.filekit.dialogs.shareFile
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.writeString

/** Asks first: save it in Files or send it via the share sheet. */
@Composable
actual fun rememberFileSender(): (fileName: String, content: String) -> Unit =
    rememberSaveOrShare(
        save = { fileName, content ->
            FileKit.openFileSaver(
                suggestedName = fileName.substringBeforeLast('.'),
                extension = fileName.substringAfterLast('.', "json"),
            )?.writeString(content)
        },
        share = { fileName, content ->
            val file = FileKit.cacheDir / fileName
            file.writeString(content)
            FileKit.shareFile(file)
        },
    )
