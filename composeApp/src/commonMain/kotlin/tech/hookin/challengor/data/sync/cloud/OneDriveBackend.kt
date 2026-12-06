package tech.hookin.challengor.data.sync.cloud

import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import io.ktor.http.isSuccess
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import tech.hookin.challengor.data.sync.RemoteEntry
import tech.hookin.challengor.data.sync.SyncBackend
import tech.hookin.challengor.data.sync.SyncException
import tech.hookin.challengor.data.sync.SyncPaths

/**
 * [SyncBackend] on OneDrive through Microsoft Graph. The sync root is the app's own folder
 * ("Apps/Challengor", `special/approot`), the only place scope Files.ReadWrite.AppFolder can see.
 * Files are addressed by path; Graph makes missing folders on upload. Version = eTag.
 */
class OneDriveBackend(private val http: CloudHttp) : SyncBackend {

    override suspend fun list(folder: String): List<RemoteEntry> {
        val out = ArrayList<RemoteEntry>()
        var next: String? = children(folder) + "?\$select=name,size,eTag,file&\$top=200"
        while (next != null) {
            val url = next
            val response = http.send { url(url) }
            if (response.status.value == 404) return emptyList()
            response.ensureOk("list $folder")
            val page = response.body<GraphPage>()
            page.value.filter { it.file != null && !SyncPaths.isTemporary(it.name) }.mapTo(out) { it.toEntry() }
            next = page.nextLink
        }
        return out.sortedBy { it.name }
    }

    override suspend fun read(path: String): ByteArray? {
        val meta = http.send { url(item(path)) }
        if (meta.status.value == 404) return null
        meta.ensureOk("read $path")
        val downloadUrl = meta.body<GraphItem>().downloadUrl ?: return readContent(path)
        // A short-lived link that needs no token (and works from the browser, unlike the /content redirect).
        val file = http.send(authorized = false) { url(downloadUrl) }
        if (file.status.value == 404) return null
        file.ensureOk("download $path")
        return file.readRawBytes()
    }

    /** Fallback when Graph sent no download link: /content answers with a redirect to the file. */
    private suspend fun readContent(path: String): ByteArray? {
        val response = http.send { url("${item(path)}/content") }
        if (response.status.value == 404) return null
        if (response.status.value in 300..399) {
            val location = response.headers[HttpHeaders.Location] ?: throw SyncException.Other("Download failed")
            val file = http.send(authorized = false) { url(location) }
            if (file.status.value == 404) return null
            file.ensureOk("download $path")
            return file.readRawBytes()
        }
        response.ensureOk("read $path")
        return response.readRawBytes()
    }

    override suspend fun write(path: String, bytes: ByteArray): RemoteEntry {
        if (bytes.size <= SIMPLE_UPLOAD_MAX) {
            val response = http.send {
                method = HttpMethod.Put
                url("${item(path)}/content")
                setBody(ByteArrayContent(bytes, ContentType.Application.OctetStream))
            }
            response.ensureOk("upload $path")
            return response.body<GraphItem>().toEntry()
        }
        return uploadInSession(path, bytes)
    }

    /** Big files: an upload session, sent in pieces (multiples of 320 KiB, as Graph wants). */
    private suspend fun uploadInSession(path: String, bytes: ByteArray): RemoteEntry {
        val created = http.send {
            method = HttpMethod.Post
            url("${item(path)}/createUploadSession")
            contentType(ContentType.Application.Json)
            setBody(UploadSessionRequest(UploadSessionItem("replace")))
        }
        created.ensureOk("upload $path")
        val uploadUrl = created.body<UploadSession>().uploadUrl
        var start = 0
        while (start < bytes.size) {
            val end = minOf(start + CHUNK_SIZE, bytes.size)
            val chunk = bytes.copyOfRange(start, end)
            val from = start
            // The upload link carries its own access; sending the token too makes Graph refuse it.
            val response = http.send(authorized = false) {
                method = HttpMethod.Put
                url(uploadUrl)
                header(HttpHeaders.ContentRange, "bytes $from-${end - 1}/${bytes.size}")
                setBody(ByteArrayContent(chunk, ContentType.Application.OctetStream))
            }
            when {
                response.status.value == 202 -> start = end
                response.status.isSuccess() -> return response.body<GraphItem>().toEntry()
                else -> throw SyncException.Other("Upload of $path failed (${response.status.value})")
            }
        }
        throw SyncException.Other("Upload of $path didn't finish")
    }

    override suspend fun delete(path: String) {
        val response = http.send {
            method = HttpMethod.Delete
            url(item(path))
        }
        if (response.status.value == 404) return
        response.ensureOk("delete $path")
    }

    /** The item URL of [path], e.g. ".../special/approot:/devices/a.json:". */
    private fun item(path: String): String {
        val parts = segments(path)
        return if (parts.isEmpty()) ROOT else "$ROOT:/${parts.joinToString("/") { it.encodeURLPathPart() }}:"
    }

    private fun children(folder: String): String =
        if (segments(folder).isEmpty()) "$ROOT/children" else "${item(folder)}/children"

    private fun segments(path: String): List<String> = SyncPaths.segments(path)

    private fun GraphItem.toEntry() = RemoteEntry(name, size, eTag ?: cTag ?: "$size")

    companion object {
        const val GRAPH = "https://graph.microsoft.com/v1.0"
        const val ROOT = "$GRAPH/me/drive/special/approot"

        /** Graph takes simple uploads up to 4 MB. */
        const val SIMPLE_UPLOAD_MAX = 4 * 1024 * 1024

        /** 16 × 320 KiB = 5 MiB per upload session piece. */
        const val CHUNK_SIZE = 16 * 320 * 1024
    }
}

/** Throws a [SyncException] for an unexpected answer. */
internal fun HttpResponse.ensureOk(what: String) {
    if (!status.isSuccess()) throw SyncException.Other("Couldn't $what (${status.value})")
}

@Serializable
internal data class GraphItem(
    val id: String? = null,
    val name: String = "",
    val size: Long = 0,
    val eTag: String? = null,
    val cTag: String? = null,
    val file: JsonObject? = null,
    @SerialName("@microsoft.graph.downloadUrl") val downloadUrl: String? = null,
)

@Serializable
internal data class GraphPage(
    val value: List<GraphItem> = emptyList(),
    @SerialName("@odata.nextLink") val nextLink: String? = null,
)

@Serializable
internal data class UploadSessionItem(@SerialName("@microsoft.graph.conflictBehavior") val conflictBehavior: String)

@Serializable
internal data class UploadSessionRequest(val item: UploadSessionItem)

@Serializable
internal data class UploadSession(val uploadUrl: String)

@Serializable
internal data class GraphUser(
    val id: String,
    val displayName: String? = null,
    val mail: String? = null,
    val userPrincipalName: String? = null,
)
