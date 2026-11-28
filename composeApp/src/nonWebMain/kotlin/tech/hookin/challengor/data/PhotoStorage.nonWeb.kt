package tech.hookin.challengor.data

import io.github.vinceglb.filekit.FileKit
import kotlinx.coroutines.CancellationException
import io.github.vinceglb.filekit.ImageFormat
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.compressImage
import io.github.vinceglb.filekit.createDirectories
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.filesDir
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.write
import org.jetbrains.compose.resources.decodeToImageBitmap

actual fun providePhotoStorage(): PhotoStorage = FileKitPhotoStorage

/** Stores photos as JPEG files in `<app files>/photos`. */
private object FileKitPhotoStorage : PhotoStorage {
    private const val FULL_SIZE = 1600
    private const val THUMBNAIL_SIZE = 400
    private const val QUALITY = 80

    override val isSupported = true

    private val folder: PlatformFile
        get() = (FileKit.filesDir / "photos").also { if (!it.exists()) it.createDirectories() }

    override suspend fun save(id: String, bytes: ByteArray): StoredPhoto? = runCatchingNonCancel {
        require(PhotoFileNames.isSafe("$id.jpg")) { "Unsafe photo id" }
        val full = compress(bytes, FULL_SIZE)
        val thumbnail = compress(bytes, THUMBNAIL_SIZE)
        val image = full.decodeToImageBitmap()
        val name = "$id.jpg"
        val thumbnailName = "$id-thumb.jpg"
        (folder / name).write(full)
        (folder / thumbnailName).write(thumbnail)
        StoredPhoto(name, thumbnailName, image.width, image.height)
    }.getOrNull()

    override suspend fun read(file: String): ByteArray? = inFolder(file)?.let { path ->
        runCatching { path.takeIf { it.exists() }?.readBytes() }.getOrNull()
    }

    override suspend fun exists(file: String): Boolean =
        inFolder(file)?.let { runCatching { it.exists() }.getOrDefault(false) } ?: false

    override suspend fun delete(file: String) {
        inFolder(file)?.let { runCatching { it.delete(mustExist = false) } }
    }

    override suspend fun write(file: String, bytes: ByteArray): Boolean = inFolder(file)?.let { path ->
        runCatchingNonCancel { path.write(bytes) }.isSuccess
    } ?: false

    /** The file inside the photo folder, or `null` for names that could point elsewhere (`../`, absolute paths). */
    private fun inFolder(file: String): PlatformFile? = if (PhotoFileNames.isSafe(file)) folder / file else null

    /** Like [runCatching], but lets coroutine cancellation through. */
    private inline fun <T> runCatchingNonCancel(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Throwable) {
        Result.failure(e)
    }

    private suspend fun compress(bytes: ByteArray, maxSize: Int): ByteArray = FileKit.compressImage(
        bytes = bytes,
        imageFormat = ImageFormat.JPEG,
        quality = QUALITY,
        maxWidth = maxSize,
        maxHeight = maxSize,
    )
}
