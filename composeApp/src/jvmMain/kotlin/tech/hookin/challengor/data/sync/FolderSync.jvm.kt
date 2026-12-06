package tech.hookin.challengor.data.sync

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.dialogs.compose.rememberDirectoryPickerLauncher
import io.github.vinceglb.filekit.name
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** A folder on this computer, e.g. inside a OneDrive or Dropbox folder. [SyncLink.token] is its absolute path. */
object DesktopFolderProvider : SyncProvider {
    override val kind = SyncProviderKind.FOLDER
    override val isSupported = true
    override val displayName = "Folder"

    override suspend fun open(link: SyncLink): SyncBackend {
        val root = File(link.token)
        if (!withContext(Dispatchers.IO) { root.isDirectory }) throw SyncException.NotFound()
        return FolderSyncBackend(root)
    }
}

/** "Choose folder": the system folder picker, giving the absolute path. */
object DesktopFolderConnector : SyncConnector {
    override val kind = SyncProviderKind.FOLDER
    override val label = "Choose folder"

    @Composable
    override fun rememberConnect(onLinked: (SyncLink?) -> Unit): () -> Unit {
        val currentOnLinked by rememberUpdatedState(onLinked)
        val launcher = rememberDirectoryPickerLauncher(title = "Choose a sync folder") { folder ->
            currentOnLinked(folder?.let { SyncLink(SyncProviderKind.FOLDER, it.absolutePath(), it.name) })
        }
        return { launcher.launch() }
    }
}

/**
 * [SyncBackend] on a plain folder. Writes go to "<name>.tmp" first and are then moved over the file
 * (atomically where the file system can), so other devices never read half a file. The version is
 * the change time plus the size.
 */
class FolderSyncBackend(private val root: File) : SyncBackend {

    override suspend fun list(folder: String): List<RemoteEntry> = io {
        val dir = resolve(folder)
        if (!dir.isDirectory) return@io emptyList()
        dir.listFiles().orEmpty()
            .filter { it.isFile && !it.name.endsWith(TMP) }
            .sortedBy { it.name }
            .map { it.entry() }
    }

    override suspend fun read(path: String): ByteArray? = io {
        val file = resolve(path)
        if (file.isFile) file.readBytes() else null
    }

    override suspend fun write(path: String, bytes: ByteArray): RemoteEntry = io {
        val target = resolve(path)
        target.parentFile?.mkdirs()
        val before = if (target.exists()) target.lastModified() else null
        val tmp = File(target.parentFile, target.name + TMP)
        tmp.writeBytes(bytes)
        try {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        // File systems with coarse times (e.g. 2 s on FAT) could keep the old time, so the version wouldn't change.
        if (before != null && target.lastModified() <= before) target.setLastModified(before + 2_000)
        target.entry()
    }

    override suspend fun delete(path: String) {
        io { Files.deleteIfExists(resolve(path).toPath()) }
    }

    /** [path] inside [root]; anything that would leave it is refused. */
    private fun resolve(path: String): File {
        val parts = path.split('/').filter { it.isNotEmpty() }
        if (parts.any { it == "." || it == ".." || '\\' in it || ':' in it }) throw SyncException.Other("Bad path: $path")
        return parts.fold(root) { dir, part -> File(dir, part) }
    }

    private fun File.entry() = RemoteEntry(name, length(), "${lastModified()}-${length()}")

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
        if (!root.isDirectory) throw SyncException.NotFound()
        try {
            block()
        } catch (e: SyncException) {
            throw e
        } catch (e: IOException) {
            throw SyncException.Other(e.message ?: "The sync folder can't be used", e)
        } catch (e: SecurityException) {
            throw SyncException.NoPermission(cause = e)
        }
    }

    private companion object {
        const val TMP = ".tmp"
    }
}
