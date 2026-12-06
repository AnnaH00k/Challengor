@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package tech.hookin.challengor.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.await
import tech.hookin.challengor.WebDemo
import kotlin.js.Promise

/**
 * The browser's private files (Origin Private File System, folder "photos") where the browser has
 * them, else none. The demo (`app/?demo`) never touches them. New photos are taken in the apps
 * ([PhotoStorage.canCapture] is `false`); synced photos and timelapse frames show here.
 */
actual fun providePhotoStorage(): PhotoStorage = if (!WebDemo.enabled && opfsAvailable()) OpfsPhotoStorage else NoPhotoStorage

/**
 * Photo files in OPFS. Browsers may clear this storage, but media sync then downloads the files again.
 * If the browser refuses the folder at runtime (e.g. some private windows), it behaves like [NoPhotoStorage].
 */
private object OpfsPhotoStorage : PhotoStorage {
    private var folder: OpfsDirectory? = null
    private var refused = false

    override val isSupported: Boolean get() = !refused
    override val canCapture: Boolean = false

    override suspend fun save(id: String, bytes: ByteArray): StoredPhoto? = null

    override suspend fun read(file: String): ByteArray? {
        val dir = folderFor(file) ?: return null
        return attempt<ByteArray> {
            val handle: OpfsFile = getFileHandle(dir, file, create = false).await()
            val blob: OpfsBlob = getFile(handle).await()
            val buffer: JsArrayBuffer = arrayBuffer(blob).await()
            int8View(buffer).toKotlinBytes()
        }
    }

    override suspend fun exists(file: String): Boolean {
        val dir = folderFor(file) ?: return false
        return attempt<OpfsFile> { getFileHandle(dir, file, create = false).await() } != null
    }

    override suspend fun delete(file: String) {
        val dir = folderFor(file) ?: return
        attempt<Unit> { removeEntry(dir, file).await<JsAny?>() }
    }

    override suspend fun write(file: String, bytes: ByteArray): Boolean {
        val dir = folderFor(file) ?: return false
        return attempt<Boolean> {
            val handle: OpfsFile = getFileHandle(dir, file, create = true).await()
            // The new content only replaces the file when the stream is closed, so readers never see half a file.
            val stream: OpfsStream = createWritable(handle).await()
            writeBytes(stream, bytes.toJsBytes()).await<JsAny?>()
            closeStream(stream).await<JsAny?>()
            true
        } ?: false
    }

    /** The photo folder, or `null` if [file] isn't a safe photo file name or OPFS refused. */
    private suspend fun folderFor(file: String): OpfsDirectory? {
        if (!PhotoFileNames.isSafe(file) || refused) return null
        folder?.let { return it }
        val dir = attempt<OpfsDirectory> {
            val root: OpfsDirectory = storageRoot().await()
            getDirectoryHandle(root, "photos").await()
        }
        if (dir == null) refused = true
        folder = dir
        return dir
    }

    /** Runs [block], `null` on any error except cancellation (a missing file rejects with NotFoundError). */
    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        null
    }
}

// The few OPFS calls used above, as plain JavaScript so they work for both js and wasmJs.

private external interface OpfsDirectory : JsAny

private external interface OpfsFile : JsAny

private external interface OpfsBlob : JsAny

private external interface OpfsStream : JsAny

private external interface JsArrayBuffer : JsAny

/** OPFS with writable streams: Chrome, Edge, Firefox and recent Safari. Older browsers keep no photos. */
private fun opfsAvailable(): Boolean = js(
    "typeof navigator !== 'undefined' && !!navigator.storage && typeof navigator.storage.getDirectory === 'function' && " +
        "typeof FileSystemFileHandle !== 'undefined' && typeof FileSystemFileHandle.prototype.createWritable === 'function'",
)

private fun storageRoot(): Promise<OpfsDirectory> = js("navigator.storage.getDirectory()")

private fun getDirectoryHandle(dir: OpfsDirectory, name: String): Promise<OpfsDirectory> =
    js("dir.getDirectoryHandle(name, { create: true })")

private fun getFileHandle(dir: OpfsDirectory, name: String, create: Boolean): Promise<OpfsFile> =
    js("dir.getFileHandle(name, { create: create })")

private fun removeEntry(dir: OpfsDirectory, name: String): Promise<JsAny?> = js("dir.removeEntry(name)")

private fun getFile(handle: OpfsFile): Promise<OpfsBlob> = js("handle.getFile()")

private fun arrayBuffer(blob: OpfsBlob): Promise<JsArrayBuffer> = js("blob.arrayBuffer()")

private fun int8View(buffer: JsArrayBuffer): JsBytes = js("new Int8Array(buffer)")

private fun createWritable(handle: OpfsFile): Promise<OpfsStream> = js("handle.createWritable()")

private fun writeBytes(stream: OpfsStream, bytes: JsBytes): Promise<JsAny?> = js("stream.write(bytes)")

private fun closeStream(stream: OpfsStream): Promise<JsAny?> = js("stream.close()")
