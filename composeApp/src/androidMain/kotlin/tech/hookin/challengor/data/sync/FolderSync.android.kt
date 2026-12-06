package tech.hookin.challengor.data.sync

import android.content.ActivityNotFoundException
import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.hookin.challengor.data.appContext
import java.io.FileNotFoundException
import java.io.IOException
import java.security.MessageDigest

// Folder sync on Android through the Storage Access Framework: the user picks a folder (on the phone,
// or in the OneDrive or Google Drive app), we keep a lasting permission for it and use
// DocumentsContract on it. SyncLink.token is the folder's tree URI.

/** A folder picked with the system folder picker. */
object AndroidFolderProvider : SyncProvider {
    override val kind = SyncProviderKind.FOLDER
    override val isSupported = true
    override val displayName = "Folder"

    override suspend fun open(link: SyncLink): SyncBackend {
        val tree = Uri.parse(link.token)
        val backend = SafSyncBackend(appContext().contentResolver, tree)
        backend.checkRoot()
        return backend
    }
}

/** "Choose folder": the system folder picker; the permission is kept across restarts. */
object AndroidFolderConnector : SyncConnector {
    override val kind = SyncProviderKind.FOLDER
    override val label = "Choose folder"

    @Composable
    override fun rememberConnect(onLinked: (SyncLink?) -> Unit): () -> Unit {
        val currentOnLinked by rememberUpdatedState(onLinked)
        val scope = rememberCoroutineScope()
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            if (uri == null) {
                currentOnLinked(null)
            } else {
                scope.launch { currentOnLinked(linkFor(appContext().contentResolver, uri)) }
            }
        }
        return {
            try {
                launcher.launch(null)
            } catch (_: ActivityNotFoundException) {
                currentOnLinked(null)
            }
        }
    }

    /** Keeps the read and write permission and names the link after the folder. `null` if that fails. */
    private suspend fun linkFor(resolver: ContentResolver, tree: Uri): SyncLink? = withContext(Dispatchers.IO) {
        try {
            resolver.takePersistableUriPermission(
                tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            val name = SafSyncBackend(resolver, tree).rootName()
            SyncLink(SyncProviderKind.FOLDER, tree.toString(), name ?: tree.lastPathSegment ?: "Folder")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}

/**
 * [SyncBackend] on a SAF folder tree. Writes go to "<name>.tmp" first, then the old file is deleted
 * and the new one renamed, so others never read half a file. Providers that can't rename (some cloud
 * apps) get the content written straight into the file instead.
 *
 * The version is the change time, size and document id. Providers without a change time get a hash
 * of the content for small files, else the size and id.
 */
class SafSyncBackend(private val resolver: ContentResolver, private val tree: Uri) : SyncBackend {

    private val rootId: String by lazy {
        try {
            DocumentsContract.getTreeDocumentId(tree)
        } catch (e: IllegalArgumentException) {
            throw SyncException.NotFound(cause = e)
        }
    }

    /** Throws [SyncException.NoPermission] or [SyncException.NotFound] if the folder can't be used. */
    suspend fun checkRoot() = io { requireRoot() }

    /** The folder's name, for the link label. */
    internal fun rootName(): String? = queryDoc(docUri(rootId))?.name

    override suspend fun list(folder: String): List<RemoteEntry> = io {
        val dirId = findDir(SyncPaths.segments(folder), create = false) ?: return@io emptyList()
        children(dirId)
            .filter { !it.isDir && !SyncPaths.isTemporary(it.name) }
            .groupBy { it.name }
            .map { (_, same) -> same.newest() }
            .sortedBy { it.name }
            .map { entry(it, null) }
    }

    override suspend fun read(path: String): ByteArray? = io {
        val parts = SyncPaths.segments(path)
        if (parts.isEmpty()) return@io null
        val dirId = findDir(parts.dropLast(1), create = false) ?: return@io null
        val doc = findFile(dirId, parts.last()) ?: return@io null
        try {
            readBytes(doc)
        } catch (_: FileNotFoundException) {
            null // deleted since it was listed
        }
    }

    override suspend fun write(path: String, bytes: ByteArray): RemoteEntry = io {
        val parts = SyncPaths.segments(path)
        if (parts.isEmpty()) throw SyncException.Other("Bad path: $path")
        val name = parts.last()
        val dirId = findDir(parts.dropLast(1), create = true) ?: throw SyncException.Other("Can't make the folder for $path")
        val existing = findFile(dirId, name)
        val tmpName = name + SyncPaths.TMP_SUFFIX
        children(dirId).filter { it.name == tmpName }.forEach { deleteQuietly(it.id) }

        val tmp = createFile(dirId, tmpName)
        val canSwap = tmp != null && tmp.name == tmpName && tmp.can(Document.FLAG_SUPPORTS_RENAME) &&
            (existing == null || existing.can(Document.FLAG_SUPPORTS_DELETE))
        if (!canSwap) {
            tmp?.let { deleteQuietly(it.id) }
            return@io writeDirect(dirId, existing, name, bytes)
        }
        val tmpUri = docUri(tmp.id)
        writeBytes(tmpUri, bytes, fresh = true)
        existing?.let { DocumentsContract.deleteDocument(resolver, docUri(it.id)) }
        val renamed = try {
            DocumentsContract.renameDocument(resolver, tmpUri, name) ?: tmpUri
        } catch (_: UnsupportedOperationException) {
            null
        } catch (_: IllegalStateException) {
            null
        }
        val doc = renamed?.let(::queryDoc)
        if (doc == null || doc.name != name) {
            // The rename failed or picked another name: write the file directly instead.
            deleteQuietly(doc?.id ?: tmp.id)
            return@io writeDirect(dirId, findFile(dirId, name), name, bytes)
        }
        entry(doc, bytes)
    }

    override suspend fun delete(path: String) {
        io {
            val parts = SyncPaths.segments(path)
            if (parts.isEmpty()) return@io
            val dirId = findDir(parts.dropLast(1), create = false) ?: return@io
            findFile(dirId, parts.last())?.let { DocumentsContract.deleteDocument(resolver, docUri(it.id)) }
        }
    }

    /** Writes [bytes] into [existing] (truncating it), or into a new file called [name]. */
    private fun writeDirect(dirId: String, existing: Doc?, name: String, bytes: ByteArray): RemoteEntry {
        val target = existing ?: createFile(dirId, name) ?: throw SyncException.Other("Can't create $name")
        if (target.name != name) {
            deleteQuietly(target.id)
            throw SyncException.Other("The folder renamed $name, so it can't be used for sync")
        }
        val uri = docUri(target.id)
        val written = writeBytes(uri, bytes, fresh = existing == null)
        val doc = queryDoc(written) ?: throw SyncException.Other("$name is gone after writing it")
        return entry(doc, bytes)
    }

    /**
     * Writes [bytes] with mode "wt" (write and truncate). If the provider has no "wt", a [fresh] file
     * is written with "w"; an old one is replaced by a new file, since "w" may not cut off old content.
     * Returns the file's URI, which changes in the second case.
     */
    private fun writeBytes(uri: Uri, bytes: ByteArray, fresh: Boolean): Uri {
        if (tryWrite(uri, "wt", bytes)) return uri
        if (fresh) {
            if (tryWrite(uri, "w", bytes)) return uri
            throw SyncException.Other("The folder can't be written")
        }
        val doc = queryDoc(uri) ?: throw SyncException.Other("The file is gone")
        val parentId = parentOf(doc) ?: throw SyncException.Other("The folder can't be written")
        DocumentsContract.deleteDocument(resolver, uri)
        val created = createFile(parentId, doc.name) ?: throw SyncException.Other("Can't create ${doc.name}")
        val createdUri = docUri(created.id)
        if (!tryWrite(createdUri, "w", bytes)) throw SyncException.Other("The folder can't be written")
        return createdUri
    }

    /** `false` if the provider doesn't know [mode]. */
    private fun tryWrite(uri: Uri, mode: String, bytes: ByteArray): Boolean {
        val stream = try {
            resolver.openOutputStream(uri, mode)
        } catch (_: IllegalArgumentException) {
            return false
        } catch (_: UnsupportedOperationException) {
            return false
        } catch (_: FileNotFoundException) {
            return false
        } ?: return false
        stream.use {
            it.write(bytes)
            it.flush()
        }
        return true
    }

    /** The id of the folder that holds [doc], found by searching from the root (SAF has no parent link). */
    private fun parentOf(doc: Doc): String? {
        fun search(dirId: String): String? {
            val kids = children(dirId)
            if (kids.any { it.id == doc.id }) return dirId
            return kids.filter { it.isDir }.firstNotNullOfOrNull { search(it.id) }
        }
        return search(rootId)
    }

    /** Follows [parts] from the root; makes missing folders if [create], else returns `null` for them. */
    private fun findDir(parts: List<String>, create: Boolean): String? {
        var id = rootId
        for (part in parts) {
            val same = children(id).filter { it.name == part }
            val dir = same.filter { it.isDir }.takeIf { it.isNotEmpty() }?.newest()
            id = when {
                dir != null -> dir.id
                same.isNotEmpty() -> throw SyncException.Other("$part is a file, not a folder")
                !create -> return null
                else -> {
                    val uri = DocumentsContract.createDocument(resolver, docUri(id), Document.MIME_TYPE_DIR, part)
                        ?: throw SyncException.Other("Can't make the folder $part")
                    DocumentsContract.getDocumentId(uri)
                }
            }
        }
        return id
    }

    private fun findFile(dirId: String, name: String): Doc? =
        children(dirId).filter { it.name == name && !it.isDir }.takeIf { it.isNotEmpty() }?.newest()

    private fun createFile(dirId: String, name: String): Doc? =
        DocumentsContract.createDocument(resolver, docUri(dirId), MIME_FILE, name)?.let(::queryDoc)

    private fun deleteQuietly(id: String) {
        try {
            DocumentsContract.deleteDocument(resolver, docUri(id))
        } catch (_: Exception) {
            // Only a leftover temporary file; it is never listed.
        }
    }

    private fun readBytes(doc: Doc): ByteArray =
        resolver.openInputStream(docUri(doc.id))?.use { it.readBytes() }
            ?: throw SyncException.Other("${doc.name} can't be read")

    /** [doc] as a [RemoteEntry]; [written] is its content if known, for providers without change times. */
    private fun entry(doc: Doc, written: ByteArray?): RemoteEntry {
        val modified = doc.modified
        if (modified != null && modified > 0) {
            return RemoteEntry(doc.name, doc.size ?: written?.size?.toLong() ?: 0L, "$modified-${doc.size}-${doc.id}")
        }
        val bytes = written ?: if (doc.size == null || doc.size <= HASH_LIMIT_BYTES) readBytes(doc) else null
        return if (bytes != null) {
            RemoteEntry(doc.name, bytes.size.toLong(), "h-${sha256(bytes)}")
        } else {
            RemoteEntry(doc.name, doc.size ?: 0L, "${doc.size}-${doc.id}")
        }
    }

    private fun requireRoot() {
        val granted = resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission && it.isWritePermission }
        if (!granted) throw SyncException.NoPermission("Access to the sync folder was lost, please connect again")
        val root = try {
            queryDoc(docUri(rootId))
        } catch (e: SyncException) {
            throw e
        } catch (e: SecurityException) {
            throw SyncException.NoPermission(cause = e)
        } catch (e: Exception) {
            throw SyncException.NotFound(cause = e)
        }
        if (root == null || !root.isDir) throw SyncException.NotFound()
    }

    private fun children(parentId: String): List<Doc> =
        query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, parentId))
            ?: throw SyncException.Other("The sync folder can't be read")

    private fun queryDoc(uri: Uri): Doc? = query(uri)?.firstOrNull()

    private fun query(uri: Uri): List<Doc>? = resolver.query(uri, COLUMNS, null, null, null)?.use { c ->
        val id = c.getColumnIndex(Document.COLUMN_DOCUMENT_ID)
        val name = c.getColumnIndex(Document.COLUMN_DISPLAY_NAME)
        val mime = c.getColumnIndex(Document.COLUMN_MIME_TYPE)
        val size = c.getColumnIndex(Document.COLUMN_SIZE)
        val modified = c.getColumnIndex(Document.COLUMN_LAST_MODIFIED)
        val flags = c.getColumnIndex(Document.COLUMN_FLAGS)
        buildList {
            while (c.moveToNext()) {
                val docId = if (id >= 0) c.getString(id) else null
                val docName = if (name >= 0) c.getString(name) else null
                if (docId == null || docName == null) continue
                add(
                    Doc(
                        id = docId,
                        name = docName,
                        isDir = mime >= 0 && c.getString(mime) == Document.MIME_TYPE_DIR,
                        size = if (size >= 0 && !c.isNull(size)) c.getLong(size) else null,
                        modified = if (modified >= 0 && !c.isNull(modified)) c.getLong(modified) else null,
                        flags = if (flags >= 0 && !c.isNull(flags)) c.getInt(flags) else 0,
                    ),
                )
            }
        }
    }

    private fun docUri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    /** Runs [block] on the IO threads and turns platform errors into [SyncException]s. */
    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: SyncException) {
            throw e
        } catch (e: SecurityException) {
            throw SyncException.NoPermission(cause = e)
        } catch (e: FileNotFoundException) {
            // Either the folder itself is gone, or one file is.
            requireRoot()
            throw SyncException.Other(e.message ?: "A sync file can't be found", e)
        } catch (e: IOException) {
            throw SyncException.Other(e.message ?: "The sync folder can't be used", e)
        } catch (e: IllegalArgumentException) {
            throw SyncException.Other(e.message ?: "The sync folder can't be used", e)
        } catch (e: IllegalStateException) {
            throw SyncException.Other(e.message ?: "The sync folder can't be used", e)
        } catch (e: UnsupportedOperationException) {
            throw SyncException.Other(e.message ?: "The sync folder can't be used", e)
        }
    }

    private class Doc(
        val id: String,
        val name: String,
        val isDir: Boolean,
        val size: Long?,
        val modified: Long?,
        val flags: Int,
    ) {
        fun can(flag: Int) = flags and flag != 0
    }

    /** Cloud folders may hold two files with one name; the newest one counts. */
    private fun List<Doc>.newest(): Doc = maxBy { it.modified ?: 0L }

    private companion object {
        val COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
        )

        /** A generic type, so providers keep the name as it is and add no extension. */
        const val MIME_FILE = "application/octet-stream"

        /** Files up to this size get a content hash as version if the provider has no change time. */
        const val HASH_LIMIT_BYTES = 4L * 1024 * 1024

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}
