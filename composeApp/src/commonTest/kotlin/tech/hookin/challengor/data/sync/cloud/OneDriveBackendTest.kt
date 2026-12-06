package tech.hookin.challengor.data.sync.cloud

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OneDriveBackendTest {
    private val approot = "/v1.0/me/drive/special/approot"

    @Test
    fun listFollowsNextLinksAndSkipsFolders() = runTest {
        val cloud = MockCloud { request ->
            when (request.param("page")) {
                null -> json(
                    """{"value":[
                        {"name":"b.json","size":2,"eTag":"e-b","file":{}},
                        {"name":"sub","size":0,"folder":{}}
                    ],"@odata.nextLink":"https://graph.microsoft.com$approot:/devices:/children?page=2"}""",
                )
                else -> json("""{"value":[{"name":"a.json","size":1,"eTag":"e-a","file":{}}]}""")
            }
        }
        val entries = OneDriveBackend(cloud.http()).list("devices")
        assertEquals(listOf("a.json", "b.json"), entries.map { it.name })
        assertEquals("e-a", entries.first().version)
        assertEquals(2, cloud.requests.size)
        assertEquals("$approot:/devices:/children", cloud.requests.first().path)
    }

    @Test
    fun aMissingFolderListsEmptyAndAMissingFileReadsNull() = runTest {
        val cloud = MockCloud { status(404) }
        val backend = OneDriveBackend(cloud.http())
        assertEquals(emptyList(), backend.list("media"))
        assertNull(backend.read("devices/x.json"))
    }

    @Test
    fun readUsesTheDownloadLinkWithoutTheToken() = runTest {
        val cloud = MockCloud { request ->
            if (request.data.url.host == "download.test") respond(byteArrayOf(1, 2, 3))
            else json("""{"name":"x.json","@microsoft.graph.downloadUrl":"https://download.test/x"}""")
        }
        assertContentEquals(byteArrayOf(1, 2, 3), OneDriveBackend(cloud.http()).read("devices/x.json"))
        assertEquals("Bearer token-1", cloud.requests[0].auth)
        assertNull(cloud.requests[1].auth)
    }

    @Test
    fun smallFilesAreOnePut() = runTest {
        val cloud = MockCloud { json("""{"name":"x.json","size":3,"eTag":"e1"}""") }
        val entry = OneDriveBackend(cloud.http()).write("devices/x.json", byteArrayOf(1, 2, 3))
        assertEquals("e1", entry.version)
        val put = cloud.requests.single()
        assertEquals("PUT", put.method)
        assertEquals("$approot:/devices/x.json:/content", put.path)
        assertContentEquals(byteArrayOf(1, 2, 3), put.body)
    }

    @Test
    fun bigFilesGoThroughAnUploadSessionInPieces() = runTest {
        val size = OneDriveBackend.CHUNK_SIZE + 1000
        val cloud = MockCloud { request ->
            when {
                request.path.endsWith("/createUploadSession") -> json("""{"uploadUrl":"https://upload.test/session"}""")
                request.data.url.host == "upload.test" && request.data.headers["Content-Range"]!!.endsWith("-${size - 1}/$size") ->
                    json("""{"name":"big.mp4","size":$size,"eTag":"done"}""", HttpStatusCode.Created)
                else -> json("{}", HttpStatusCode.Accepted)
            }
        }
        val bytes = ByteArray(size) { it.toByte() }
        val entry = OneDriveBackend(cloud.http()).write("media/big.mp4", bytes)
        assertEquals("done", entry.version)
        val pieces = cloud.requests.filter { it.data.url.host == "upload.test" }
        assertEquals(listOf("bytes 0-${OneDriveBackend.CHUNK_SIZE - 1}/$size", "bytes ${OneDriveBackend.CHUNK_SIZE}-${size - 1}/$size"),
            pieces.map { it.data.headers["Content-Range"] })
        // The upload link carries its own access.
        assertTrue(pieces.all { it.auth == null })
        assertContentEquals(bytes, pieces.flatMap { it.body.toList() }.toByteArray())
    }

    @Test
    fun deletingAMissingFileIsFine() = runTest {
        val cloud = MockCloud { status(404) }
        OneDriveBackend(cloud.http()).delete("devices/x.json")
        assertEquals("DELETE", cloud.requests.single().method)
    }
}
