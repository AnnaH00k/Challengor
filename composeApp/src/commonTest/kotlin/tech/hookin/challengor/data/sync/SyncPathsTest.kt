package tech.hookin.challengor.data.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SyncPathsTest {
    @Test
    fun goodPathsSplitIntoParts() {
        assertEquals(emptyList(), SyncPaths.segments(""))
        assertEquals(listOf("sync.json"), SyncPaths.segments("sync.json"))
        assertEquals(listOf("devices", "a.json"), SyncPaths.segments(SyncPaths.device("a")))
        assertEquals(listOf("media", "p1-thumb.jpg"), SyncPaths.segments("media/p1-thumb.jpg"))
    }

    @Test
    fun badPathsAreRefused() {
        listOf(
            "/sync.json", "devices/", "devices//a.json", "..", "../a.json", "devices/../../a.json", "./a.json",
            "C:/a.json", "devices\\a.json", "a\u0000.json", "a\n.json",
        ).forEach { path ->
            assertFailsWith<SyncException.Other>(path) { SyncPaths.segments(path) }
        }
    }

    @Test
    fun halfWrittenFilesAreTemporary() {
        assertTrue(SyncPaths.isTemporary("a.json.tmp"))
        assertTrue(SyncPaths.isTemporary("a.json.crswap"))
        assertFalse(SyncPaths.isTemporary("a.json"))
    }
}
