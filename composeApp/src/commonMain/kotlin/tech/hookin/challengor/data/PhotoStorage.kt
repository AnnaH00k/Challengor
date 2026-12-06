package tech.hookin.challengor.data

/** A photo saved by [PhotoStorage]: file names inside the photo folder plus the image size. */
data class StoredPhoto(
    val file: String,
    val thumbnailFile: String,
    val width: Int,
    val height: Int,
)

/**
 * Keeps progress photo files on the device. File names are relative to the app's photo folder,
 * never absolute paths, since app folders can move (e.g. on iOS updates).
 */
interface PhotoStorage {
    /** Photo files can be kept and shown here (on the web only where the browser has private file storage). */
    val isSupported: Boolean

    /**
     * New photos can be taken or picked here. `false` on the web: there photos only come in through
     * media sync, since a browser may clear its storage at any time.
     */
    val canCapture: Boolean get() = isSupported

    /**
     * Compresses [bytes] (any common image format), saves it with a small preview and returns the names.
     * `null` if the image can't be read or [canCapture] is `false`.
     */
    suspend fun save(id: String, bytes: ByteArray): StoredPhoto?

    suspend fun read(file: String): ByteArray?

    suspend fun exists(file: String): Boolean

    /** Does nothing if the file doesn't exist. */
    suspend fun delete(file: String)

    /**
     * Saves [bytes] unchanged as [file] (e.g. an exported timelapse video). Returns `false` if the name
     * isn't a safe photo file name or nothing could be written. Defaults to unsupported.
     */
    suspend fun write(file: String, bytes: ByteArray): Boolean = false
}

/** Platform photo storage: app files folder on phones and desktop, the browser's private files (OPFS) on the web. */
expect fun providePhotoStorage(): PhotoStorage

/** Used where photos aren't supported. */
object NoPhotoStorage : PhotoStorage {
    override val isSupported = false
    override suspend fun save(id: String, bytes: ByteArray): StoredPhoto? = null
    override suspend fun read(file: String): ByteArray? = null
    override suspend fun exists(file: String): Boolean = false
    override suspend fun delete(file: String) = Unit
}
