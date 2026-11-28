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
    /** `false` where photos can't be stored safely (the web version). */
    val isSupported: Boolean

    /** Compresses [bytes] (any common image format), saves it with a small preview and returns the names. */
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

/** Platform photo storage: app files folder on phones and desktop, none on the web. */
expect fun providePhotoStorage(): PhotoStorage

/** Used where photos aren't supported. */
object NoPhotoStorage : PhotoStorage {
    override val isSupported = false
    override suspend fun save(id: String, bytes: ByteArray): StoredPhoto? = null
    override suspend fun read(file: String): ByteArray? = null
    override suspend fun exists(file: String): Boolean = false
    override suspend fun delete(file: String) = Unit
}
