package tech.hookin.challengor.data.sync.cloud

import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.Serializable
import tech.hookin.challengor.data.sync.RemoteEntry
import tech.hookin.challengor.data.sync.SyncBackend
import tech.hookin.challengor.data.sync.SyncException
import tech.hookin.challengor.data.sync.SyncPaths
import tech.hookin.challengor.data.sync.auth.TokenStore

/**
 * [SyncBackend] on Google Drive (API v3, scope drive.file: the app only sees files it made). The sync
 * root is a visible folder "Challengor" in My Drive, found by its app property `challengorRoot=1`; its id
 * is kept in the [TokenStore]. Drive addresses files by id, so paths are looked up by name and parent
 * and the ids are cached; a stale id (deleted on another device) is looked up again. Version = `version`.
 */
class GoogleDriveBackend(
    private val http: CloudHttp,
    private val store: TokenStore,
    private val accountKey: String,
) : SyncBackend {
    /** Path → Drive id of files and folders; "" is the root folder. */
    private val ids = HashMap<String, String>()

    override suspend fun list(folder: String): List<RemoteEntry> {
        val path = normalize(folder)
        return listIn(path) ?: run {
            // The folder id may be stale: forget the cached ids and look again once.
            ids.clear()
            listIn(path)
        } ?: emptyList()
    }

    /** The files in [path], or `null` if a cached folder id turned out to be gone. */
    private suspend fun listIn(path: String): List<RemoteEntry>? {
        val folderId = folderId(path, create = false) ?: return emptyList()
        val out = ArrayList<RemoteEntry>()
        var pageToken: String? = null
        do {
            val token = pageToken
            val response = http.send {
                url(FILES)
                parameter("q", "'${folderId.escaped()}' in parents and trashed=false")
                parameter("fields", "nextPageToken,files($FILE_FIELDS)")
                parameter("pageSize", "1000")
                parameter("spaces", "drive")
                if (token != null) parameter("pageToken", token)
            }
            if (response.status.value == 404) return null
            response.ensureOk("list $path")
            val page = response.body<DriveFileList>()
            for (file in page.files) {
                if (file.mimeType == FOLDER_MIME || SyncPaths.isTemporary(file.name)) continue
                ids[child(path, file.name)] = file.id
                out += file.toEntry()
            }
            pageToken = page.nextPageToken
        } while (pageToken != null)
        return out.sortedBy { it.name }
    }

    override suspend fun read(path: String): ByteArray? {
        val clean = normalize(path)
        repeat(2) {
            val id = fileId(clean) ?: return null
            val response = http.send {
                url("$FILES/$id")
                parameter("alt", "media")
            }
            if (response.status.value != 404) {
                response.ensureOk("read $clean")
                return response.readRawBytes()
            }
            // Deleted or replaced on another device: look the name up again.
            ids.remove(clean)
        }
        return null
    }

    override suspend fun write(path: String, bytes: ByteArray): RemoteEntry {
        val clean = normalize(path)
        val name = clean.substringAfterLast('/')
        repeat(2) {
            val parentId = folderId(parentOf(clean), create = true) ?: throw SyncException.Other("Couldn't make the folder for $clean")
            val existing = fileId(clean)
            val response = upload(existing, if (existing == null) DriveNewFile(name = name, parents = listOf(parentId)) else DriveNewFile(), bytes)
            if (response.status.value != 404) {
                response.ensureOk("upload $clean")
                val file = response.body<DriveFile>()
                ids[clean] = file.id
                return file.toEntry()
            }
            // The file or a folder was deleted meanwhile: look everything up again once.
            ids.clear()
        }
        throw SyncException.Other("Couldn't upload $clean")
    }

    override suspend fun delete(path: String) {
        val clean = normalize(path)
        val id = fileId(clean) ?: return
        val response = http.send {
            method = HttpMethod.Delete
            url("$FILES/$id")
        }
        ids.remove(clean)
        if (response.status.value == 404) return
        response.ensureOk("delete $clean")
    }

    /** Creates ([fileId] `null`) or replaces a file's content; replacing keeps its id. */
    private suspend fun upload(fileId: String?, metadata: DriveNewFile, bytes: ByteArray): HttpResponse {
        val target = if (fileId == null) "$UPLOAD_FILES" else "$UPLOAD_FILES/$fileId"
        val verb = if (fileId == null) HttpMethod.Post else HttpMethod.Patch
        if (bytes.size <= MULTIPART_MAX) {
            val boundary = "challengor_" + bytes.size.toString(16) + "_boundary"
            return http.send {
                method = verb
                url(target)
                parameter("uploadType", "multipart")
                parameter("fields", FILE_FIELDS)
                setBody(ByteArrayContent(multipartBody(boundary, metadata, bytes), ContentType.parse("multipart/related; boundary=$boundary")))
            }
        }
        // Big files: a resumable upload, sent in pieces (multiples of 256 KiB, as Drive wants).
        val started = http.send {
            method = verb
            url(target)
            parameter("uploadType", "resumable")
            parameter("fields", FILE_FIELDS)
            header("X-Upload-Content-Type", "application/octet-stream")
            header("X-Upload-Content-Length", bytes.size.toString())
            contentType(ContentType.Application.Json)
            setBody(metadata)
        }
        if (started.status.value == 404) return started
        started.ensureOk("start the upload")
        val session = started.headers[HttpHeaders.Location] ?: throw SyncException.Other("Drive sent no upload link")
        var start = 0
        var stalls = 0
        while (start < bytes.size) {
            val end = minOf(start + CHUNK_SIZE, bytes.size)
            val chunk = bytes.copyOfRange(start, end)
            val from = start
            val response = http.send {
                method = HttpMethod.Put
                url(session)
                header(HttpHeaders.ContentRange, "bytes $from-${end - 1}/${bytes.size}")
                setBody(ByteArrayContent(chunk, ContentType.Application.OctetStream))
            }
            when {
                // "Resume Incomplete": the Range header ("bytes=0-1234") says how much arrived; none = nothing yet.
                response.status.value == 308 -> {
                    start = response.headers[HttpHeaders.Range]?.substringAfterLast('-')?.toIntOrNull()?.plus(1) ?: 0
                    if (start <= from && ++stalls > MAX_STALLS) throw SyncException.Other("Upload didn't move on")
                }
                response.status.isSuccess() -> return response
                else -> throw SyncException.Other("Upload failed (${response.status.value})")
            }
        }
        throw SyncException.Other("Upload didn't finish")
    }

    private fun multipartBody(boundary: String, metadata: DriveNewFile, bytes: ByteArray): ByteArray {
        val head = "--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n" +
            CloudJson.encodeToString(DriveNewFile.serializer(), metadata) +
            "\r\n--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n"
        val tail = "\r\n--$boundary--\r\n"
        return head.encodeToByteArray() + bytes + tail.encodeToByteArray()
    }

    /** The id of the file at [path], from the cache or by name and parent; `null` if there is none. */
    private suspend fun fileId(path: String): String? {
        ids[path]?.let { return it }
        val parentId = folderId(parentOf(path), create = false) ?: return null
        val found = findChild(parentId, path.substringAfterLast('/'), folder = false) ?: return null
        ids[path] = found
        return found
    }

    /** The id of the folder at [path] ("" = the root), made with its parents if [create]. */
    private suspend fun folderId(path: String, create: Boolean): String? {
        if (path.isEmpty()) return rootId()
        ids[path]?.let { return it }
        val parentId = folderId(parentOf(path), create) ?: return null
        val name = path.substringAfterLast('/')
        val id = findChild(parentId, name, folder = true)
            ?: if (create) createFolder(DriveNewFile(name = name, mimeType = FOLDER_MIME, parents = listOf(parentId))) else return null
        ids[path] = id
        return id
    }

    /** The sync root: the cached id if it still works, else the folder with the app property, else a new one. */
    private suspend fun rootId(): String {
        ids[""]?.let { return it }
        val cached = store.extra(accountKey, ROOT_EXTRA)
        val id = cached?.takeIf { isLiveFolder(it) } ?: findRoot() ?: createFolder(
            DriveNewFile(name = ROOT_NAME, mimeType = FOLDER_MIME, appProperties = mapOf(ROOT_PROPERTY to "1")),
        )
        if (id != cached) store.putExtra(accountKey, ROOT_EXTRA, id)
        ids[""] = id
        return id
    }

    private suspend fun isLiveFolder(id: String): Boolean {
        val response = http.send {
            url("$FILES/$id")
            parameter("fields", "id,trashed")
        }
        if (response.status.value == 404) return false
        response.ensureOk("open the sync folder")
        return !response.body<DriveFile>().trashed
    }

    private suspend fun findRoot(): String? = query(
        "appProperties has { key='$ROOT_PROPERTY' and value='1' } and mimeType='$FOLDER_MIME' and trashed=false",
        orderBy = "createdTime",
    )

    private suspend fun findChild(parentId: String, name: String, folder: Boolean): String? = query(
        "name='${name.escaped()}' and '${parentId.escaped()}' in parents and trashed=false and " +
            "mimeType${if (folder) "=" else "!="}'$FOLDER_MIME'",
    )

    /** The first file id matching [q], or `null`. */
    private suspend fun query(q: String, orderBy: String? = null): String? {
        val response = http.send {
            url(FILES)
            parameter("q", q)
            parameter("fields", "files(id)")
            parameter("pageSize", "10")
            parameter("spaces", "drive")
            if (orderBy != null) parameter("orderBy", orderBy)
        }
        if (response.status.value == 404) return null
        response.ensureOk("look up a file")
        return response.body<DriveFileList>().files.firstOrNull()?.id
    }

    private suspend fun createFolder(metadata: DriveNewFile): String {
        val response = http.send {
            method = HttpMethod.Post
            url(FILES)
            parameter("fields", "id")
            contentType(ContentType.Application.Json)
            setBody(metadata)
        }
        response.ensureOk("make a folder")
        return response.body<DriveFile>().id
    }

    private fun DriveFile.toEntry() = RemoteEntry(name, size?.toLongOrNull() ?: 0L, version ?: md5Checksum ?: (size ?: "0"))

    private fun normalize(path: String): String = SyncPaths.segments(path).joinToString("/")

    private fun parentOf(path: String) = path.substringBeforeLast('/', "")

    private fun child(folder: String, name: String) = if (folder.isEmpty()) name else "$folder/$name"

    /** Quotes and backslashes escaped for a Drive query string. */
    private fun String.escaped() = replace("\\", "\\\\").replace("'", "\\'")

    companion object {
        const val FILES = "https://www.googleapis.com/drive/v3/files"
        const val UPLOAD_FILES = "https://www.googleapis.com/upload/drive/v3/files"
        const val ABOUT = "https://www.googleapis.com/drive/v3/about"
        const val FOLDER_MIME = "application/vnd.google-apps.folder"
        const val ROOT_NAME = "Challengor"
        const val ROOT_PROPERTY = "challengorRoot"

        /** [TokenStore] extra that keeps the root folder id. */
        const val ROOT_EXTRA = "drive_root"
        const val FILE_FIELDS = "id,name,size,md5Checksum,version,mimeType"

        /** Multipart uploads up to 5 MB, resumable above. */
        const val MULTIPART_MAX = 5 * 1024 * 1024

        /** 32 × 256 KiB = 8 MiB per resumable piece. */
        const val CHUNK_SIZE = 32 * 256 * 1024

        /** Pieces that may be sent again without progress before the upload gives up. */
        private const val MAX_STALLS = 3
    }
}

@Serializable
internal data class DriveFile(
    val id: String,
    val name: String = "",
    val mimeType: String? = null,
    val size: String? = null,
    val md5Checksum: String? = null,
    val version: String? = null,
    val trashed: Boolean = false,
)

@Serializable
internal data class DriveFileList(val files: List<DriveFile> = emptyList(), val nextPageToken: String? = null)

/** Metadata of a new file or folder; empty for a content update. */
@Serializable
internal data class DriveNewFile(
    val name: String? = null,
    val mimeType: String? = null,
    val parents: List<String>? = null,
    val appProperties: Map<String, String>? = null,
)

@Serializable
internal data class DriveAbout(val user: DriveUser? = null)

@Serializable
internal data class DriveUser(val displayName: String? = null, val emailAddress: String? = null, val permissionId: String? = null)
