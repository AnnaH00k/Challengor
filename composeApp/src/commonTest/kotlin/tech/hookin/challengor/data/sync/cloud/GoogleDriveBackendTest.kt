package tech.hookin.challengor.data.sync.cloud

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import tech.hookin.challengor.data.sync.auth.MemorySecretStore
import tech.hookin.challengor.data.sync.auth.TokenStore
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GoogleDriveBackendTest {
    private val drive = FakeDrive()
    private val secrets = MemorySecretStore()
    private val store = TokenStore { secrets }

    private fun backend() = GoogleDriveBackend(drive.cloud.http(), store, "gdrive-1")

    @Test
    fun theFirstWriteMakesTheRootAndSubFolders() = runTest {
        backend().write("devices/a.json", "hello".encodeToByteArray())

        val root = drive.items.values.single { it.appProperties["challengorRoot"] == "1" }
        assertEquals("Challengor", root.name)
        assertEquals(FOLDER, root.mimeType)
        val devices = drive.items.values.single { it.name == "devices" }
        assertEquals(root.id, devices.parent)
        val file = drive.items.values.single { it.name == "a.json" }
        assertEquals(devices.id, file.parent)
        assertEquals("hello", file.bytes.decodeToString())
        // The root id is kept for the next session.
        assertEquals(root.id, store.extra("gdrive-1", GoogleDriveBackend.ROOT_EXTRA))
    }

    @Test
    fun aNewSessionFindsTheRootByItsAppProperty() = runTest {
        backend().write("sync.json", "{}".encodeToByteArray())
        secrets.values.clear()

        assertEquals("{}", backend().read("sync.json")?.decodeToString())
        assertEquals(1, drive.items.values.count { it.mimeType == FOLDER })
    }

    @Test
    fun cachedIdsSkipTheLookups() = runTest {
        val backend = backend()
        backend.write("devices/a.json", "1".encodeToByteArray())
        val before = drive.cloud.requests.size
        backend.write("devices/a.json", "2".encodeToByteArray())

        val again = drive.cloud.requests.drop(before)
        assertEquals(listOf("PATCH"), again.map { it.method })
        assertEquals("2", drive.items.values.single { it.name == "a.json" }.bytes.decodeToString())
    }

    @Test
    fun aFileDeletedElsewhereIsLookedUpAgain() = runTest {
        val backend = backend()
        backend.write("devices/a.json", "1".encodeToByteArray())
        drive.items.values.removeAll { it.name == "a.json" }

        assertNull(backend.read("devices/a.json"))
        backend.write("devices/a.json", "2".encodeToByteArray())
        assertEquals("2", drive.items.values.single { it.name == "a.json" }.bytes.decodeToString())
    }

    @Test
    fun missingFilesAndFoldersReadNullAndListEmpty() = runTest {
        val backend = backend()
        assertNull(backend.read("devices/none.json"))
        assertEquals(emptyList(), backend.list("media"))
        // Reading makes no folders.
        assertTrue(drive.items.values.none { it.name == "devices" || it.name == "media" })
    }

    @Test
    fun listReadsEveryPage() = runTest {
        val backend = backend()
        for (name in listOf("c", "a", "e", "b", "d")) backend.write("devices/$name.json", name.encodeToByteArray())

        val names = backend().list("devices").map { it.name }
        assertEquals(listOf("a.json", "b.json", "c.json", "d.json", "e.json"), names)
        assertTrue(drive.cloud.requests.count { it.param("pageToken") != null } >= 2)
    }

    @Test
    fun smallFilesAreMultipartAndBigOnesResumable() = runTest {
        val backend = backend()
        backend.write("media/small.jpg", ByteArray(1000) { 7 })
        assertEquals("multipart", drive.cloud.requests.last().param("uploadType"))

        val big = ByteArray(GoogleDriveBackend.CHUNK_SIZE + 1000) { it.toByte() }
        val entry = backend.write("media/big.mp4", big)
        assertTrue(drive.cloud.requests.any { it.param("uploadType") == "resumable" })
        val pieces = drive.cloud.requests.filter { it.data.url.host == "upload.test" }
        assertTrue(pieces.size >= 2)
        val file = assertNotNull(drive.items.values.singleOrNull { it.name == "big.mp4" })
        assertContentEquals(big, file.bytes)
        assertEquals(big.size.toLong(), entry.size)
    }

    @Test
    fun deleteRemovesTheFile() = runTest {
        val backend = backend()
        backend.write("devices/a.json", "1".encodeToByteArray())
        backend.delete("devices/a.json")
        assertTrue(drive.items.values.none { it.name == "a.json" })
        backend.delete("devices/a.json")
    }

    private companion object {
        const val FOLDER = GoogleDriveBackend.FOLDER_MIME
    }
}

/** A tiny Google Drive: enough of files.list/get/create/update and uploads for [GoogleDriveBackend]. */
class FakeDrive {
    class Item(
        val id: String,
        var name: String,
        val mimeType: String,
        val parent: String?,
        val appProperties: Map<String, String>,
        var bytes: ByteArray = ByteArray(0),
        var version: Int = 1,
    )

    val items = LinkedHashMap<String, Item>()
    private var nextId = 1
    private val sessions = HashMap<String, Pair<Item, ByteArray>>()

    /** Small pages, to test paging. */
    private val pageSize = 2

    val cloud = MockCloud { request -> answer(request) }

    private fun MockRequestHandleScope.answer(request: SeenRequest): HttpResponseData {
        val path = request.path
        return when {
            request.data.url.host == "upload.test" -> uploadPiece(request)
            path == "/upload/drive/v3/files" || path.startsWith("/upload/drive/v3/files/") -> upload(request)
            path == "/drive/v3/files" && request.method == "GET" -> query(request)
            path == "/drive/v3/files" && request.method == "POST" -> {
                val meta = Json.parseToJsonElement(request.body.decodeToString()).jsonObject
                val item = newItem(meta)
                json("""{"id":"${item.id}"}""")
            }
            path.startsWith("/drive/v3/files/") -> {
                val item = items[path.substringAfterLast('/')] ?: return status(404)
                when {
                    request.method == "DELETE" -> {
                        items.remove(item.id)
                        status(204)
                    }
                    request.param("alt") == "media" -> respond(item.bytes)
                    else -> json(item.toJson())
                }
            }
            else -> status(400)
        }
    }

    private fun MockRequestHandleScope.query(request: SeenRequest): HttpResponseData {
        val q = request.param("q")!!
        val matches = items.values.filter { item ->
            (Regex("'([^']+)' in parents").find(q)?.let { item.parent == it.groupValues[1] } ?: true) &&
                (Regex("name='([^']+)'").find(q)?.let { item.name == it.groupValues[1] } ?: true) &&
                (if ("challengorRoot" in q) item.appProperties["challengorRoot"] == "1" else true) &&
                (if ("mimeType!=" in q) item.mimeType != GoogleDriveBackend.FOLDER_MIME else true) &&
                (if ("mimeType=" in q && "mimeType!=" !in q) item.mimeType == GoogleDriveBackend.FOLDER_MIME else true)
        }
        val start = request.param("pageToken")?.toInt() ?: 0
        val page = matches.drop(start).take(pageSize)
        val next = if (start + pageSize < matches.size) ""","nextPageToken":"${start + pageSize}"""" else ""
        return json("""{"files":[${page.joinToString(",") { it.toJson() }}]$next}""")
    }

    private fun MockRequestHandleScope.upload(request: SeenRequest): HttpResponseData {
        val existing = if (request.path.startsWith("/upload/drive/v3/files/")) {
            items[request.path.substringAfterLast('/')] ?: return status(404)
        } else {
            null
        }
        return when (request.param("uploadType")) {
            "multipart" -> {
                val (metaText, content) = splitMultipart(request.body)
                val item = existing ?: newItem(Json.parseToJsonElement(metaText).jsonObject)
                item.bytes = content
                item.version++
                json(item.toJson())
            }
            "resumable" -> {
                val item = existing ?: newItem(Json.parseToJsonElement(request.body.decodeToString()).jsonObject)
                val session = "s${sessions.size + 1}"
                sessions[session] = item to ByteArray(0)
                respond("", HttpStatusCode.OK, io.ktor.http.headersOf("Location", "https://upload.test/$session"))
            }
            else -> status(400)
        }
    }

    private fun MockRequestHandleScope.uploadPiece(request: SeenRequest): HttpResponseData {
        val session = request.path.removePrefix("/")
        val (item, sofar) = sessions.getValue(session)
        val total = request.data.headers["Content-Range"]!!.substringAfter('/').toInt()
        val received = sofar + request.body
        sessions[session] = item to received
        if (received.size < total) return status(308, "Range" to "bytes=0-${received.size - 1}")
        item.bytes = received
        item.version++
        return json(item.toJson())
    }

    private fun newItem(meta: kotlinx.serialization.json.JsonObject): Item {
        val id = "id${nextId++}"
        val item = Item(
            id = id,
            name = meta["name"]!!.jsonPrimitive.content,
            mimeType = meta["mimeType"]?.jsonPrimitive?.content ?: "application/octet-stream",
            parent = meta["parents"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.content,
            appProperties = meta["appProperties"]?.jsonObject?.mapValues { it.value.jsonPrimitive.content } ?: emptyMap(),
        )
        items[id] = item
        return item
    }

    private fun Item.toJson() =
        """{"id":"$id","name":"$name","mimeType":"$mimeType","size":"${bytes.size}","version":"$version","trashed":false}"""

    /** The metadata JSON and the content of a multipart/related body. */
    private fun splitMultipart(body: ByteArray): Pair<String, ByteArray> {
        val text = body.decodeToString()
        val boundary = text.substringBefore("\r\n")
        val metaStart = text.indexOf("\r\n\r\n") + 4
        val meta = text.substring(metaStart, text.indexOf("\r\n$boundary", metaStart))
        // Find the content in bytes, since it may not be text.
        val headEnd = indexOf(body, "\r\n\r\n".encodeToByteArray(), indexOf(body, "\r\n$boundary".encodeToByteArray(), 0) + 1) + 4
        val tailStart = indexOf(body, "\r\n$boundary--".encodeToByteArray(), headEnd)
        return meta to body.copyOfRange(headEnd, tailStart)
    }

    private fun indexOf(bytes: ByteArray, part: ByteArray, from: Int): Int {
        outer@ for (i in from..bytes.size - part.size) {
            for (j in part.indices) if (bytes[i + j] != part[j]) continue@outer
            return i
        }
        return -1
    }
}
