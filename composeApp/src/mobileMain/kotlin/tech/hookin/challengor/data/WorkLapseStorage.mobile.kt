package tech.hookin.challengor.data

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.absolutePath
import io.github.vinceglb.filekit.atomicMove
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.filesDir
import io.github.vinceglb.filekit.isDirectory
import io.github.vinceglb.filekit.list
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.write
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

actual fun provideWorkLapseStorage(): WorkLapseStorage = FileKitWorkLapseStorage

/** Work timelapse files in `<app files>/worklapse`, see [WorkLapseStorage]. */
private object FileKitWorkLapseStorage : WorkLapseStorage {
    override val isSupported = true

    /** Writing a frame and renumbering frames must not run at the same time. */
    private val lock = Mutex()

    private val root: PlatformFile
        get() = (FileKit.filesDir / "worklapse").also { if (!it.exists()) it.createDirectories() }

    private fun folder(id: String, create: Boolean = false): PlatformFile? {
        if (!isSafeId(id) || id.startsWith(".")) return null
        return (root / id).also { if (create && !it.exists()) it.createDirectories() }
    }

    private fun video(id: String): PlatformFile? = if (isSafeId(id) && !id.startsWith(".")) root / "$id.mp4" else null

    override suspend fun writeFrame(id: String, index: Int, bytes: ByteArray): Boolean = lock.withLock {
        val dir = folder(id, create = true) ?: return false
        attempt { (dir / workLapseFrameName(index)).write(bytes) } != null
    }

    override suspend fun frames(id: String): List<Int> = lock.withLock { framesUnlocked(id) }

    private fun framesUnlocked(id: String): List<Int> {
        val dir = folder(id)?.takeIf { it.exists() } ?: return emptyList()
        return runCatching { dir.list().mapNotNull { workLapseFrameIndex(it.name) }.sorted() }.getOrDefault(emptyList())
    }

    override suspend fun readFrame(id: String, index: Int): ByteArray? {
        val file = folder(id)?.let { it / workLapseFrameName(index) } ?: return null
        return attempt { file.takeIf { it.exists() }?.readBytes() }
    }

    override suspend fun keepFrames(id: String, keep: List<Int>) = lock.withLock {
        val dir = folder(id) ?: return@withLock
        val wanted = keep.toHashSet()
        val present = framesUnlocked(id)
        present.filter { it !in wanted }.forEach { attempt { (dir / workLapseFrameName(it)).delete(mustExist = false) } }
        // Moving upwards in order never overwrites a frame that is still to be moved.
        keep.filter { it in present }.sorted().forEachIndexed { newIndex, old ->
            if (newIndex != old) attempt { (dir / workLapseFrameName(old)).atomicMove(dir / workLapseFrameName(newIndex)) }
        }
    }

    override suspend fun deleteFrames(id: String) = lock.withLock {
        val dir = folder(id)?.takeIf { it.exists() } ?: return@withLock
        attempt { dir.list().forEach { it.delete(mustExist = false) } }
        attempt { dir.delete(mustExist = false) }
        Unit
    }

    override suspend fun writeVideo(id: String, bytes: ByteArray): Boolean {
        val file = video(id) ?: return false
        return attempt { file.write(bytes) } != null
    }

    override suspend fun readVideo(id: String): ByteArray? = video(id)?.let { file -> attempt { file.takeIf { it.exists() }?.readBytes() } }

    override suspend fun videoPath(id: String): String? = video(id)?.takeIf { it.exists() }?.absolutePath()

    override suspend fun deleteVideo(id: String) {
        video(id)?.let { file -> attempt { file.delete(mustExist = false) } }
    }

    override suspend fun recordingIds(): List<String> =
        runCatching { root.list().filter { it.isDirectory() }.map { it.name }.filter(::isSafeId) }.getOrDefault(emptyList())

    /** Runs [block], `null` on any error except cancellation. */
    private inline fun <T> attempt(block: () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        null
    }
}
