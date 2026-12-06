package tech.hookin.challengor.data.sync

import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FolderSyncBackendTest {
    private val root: File = Files.createTempDirectory("challengor-sync").toFile()
    private val backend = FolderSyncBackend(root)

    @AfterTest
    fun cleanUp() {
        root.deleteRecursively()
    }

    @Test
    fun writeReadListAndDelete() = runBlocking {
        assertTrue(backend.list("devices").isEmpty())
        assertNull(backend.read("devices/a.json"))

        val first = backend.write("devices/a.json", "one".encodeToByteArray())
        assertEquals(RemoteEntry("a.json", 3, first.version), backend.list("devices").single())
        assertContentEquals("one".encodeToByteArray(), backend.read("devices/a.json"))
        // No temporary file is left behind.
        assertEquals(listOf("a.json"), File(root, "devices").list()!!.toList())

        val second = backend.write("devices/a.json", "two".encodeToByteArray())
        assertNotEquals(first.version, second.version)
        assertEquals(second.version, backend.list("devices").single().version)
        assertContentEquals("two".encodeToByteArray(), backend.read("devices/a.json"))

        backend.delete("devices/a.json")
        backend.delete("devices/a.json")
        assertTrue(backend.list("devices").isEmpty())
    }

    @Test
    fun pathsCannotLeaveTheRoot() {
        runBlocking {
            assertFailsWith<SyncException> { backend.read("../outside.json") }
        }
        assertFalse(File(root.parentFile, "outside.json").exists())
    }

    @Test
    fun aMissingRootIsReported() {
        root.deleteRecursively()
        runBlocking {
            assertFailsWith<SyncException.NotFound> { backend.list("devices") }
            assertFailsWith<SyncException.NotFound> { DesktopFolderProvider.open(SyncLink(SyncProviderKind.FOLDER, root.path, "x")) }
        }
    }
}
