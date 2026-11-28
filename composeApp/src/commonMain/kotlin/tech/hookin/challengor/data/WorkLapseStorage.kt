package tech.hookin.challengor.data

/**
 * Keeps the files of work timelapses on the device: the frames of each recording as numbered JPEGs
 * (`<app files>/worklapse/<id>/00001.jpg`, …) and the encoded video (`<app files>/worklapse/<id>.mp4`).
 * Only [isSafeId] ids are accepted, so an id from an imported file can never point elsewhere.
 */
interface WorkLapseStorage {
    /** `false` where nothing can be recorded (desktop, web). */
    val isSupported: Boolean

    /** Saves [bytes] as frame number [index] (0-based), replacing one that was there. */
    suspend fun writeFrame(id: String, index: Int, bytes: ByteArray): Boolean

    /** The frame numbers saved for [id], in order. After a crash they may have gaps. */
    suspend fun frames(id: String): List<Int>

    suspend fun readFrame(id: String, index: Int): ByteArray?

    /** Deletes the frames that aren't [keep] and numbers the rest from 0 again, in their order. */
    suspend fun keepFrames(id: String, keep: List<Int>)

    /** Deletes all frames of [id], the video stays. */
    suspend fun deleteFrames(id: String)

    suspend fun writeVideo(id: String, bytes: ByteArray): Boolean

    suspend fun readVideo(id: String): ByteArray?

    /** The video's absolute path for a platform player, or `null` if there is none. */
    suspend fun videoPath(id: String): String?

    suspend fun deleteVideo(id: String)

    /** Ids that still have frames on the device, e.g. to remove what belongs to nothing any more. */
    suspend fun recordingIds(): List<String>
}

/** Platform storage: the app's files folder on phones, none elsewhere. */
expect fun provideWorkLapseStorage(): WorkLapseStorage

/** Used where work timelapses can't be recorded. */
object NoWorkLapseStorage : WorkLapseStorage {
    override val isSupported = false
    override suspend fun writeFrame(id: String, index: Int, bytes: ByteArray) = false
    override suspend fun frames(id: String): List<Int> = emptyList()
    override suspend fun readFrame(id: String, index: Int): ByteArray? = null
    override suspend fun keepFrames(id: String, keep: List<Int>) = Unit
    override suspend fun deleteFrames(id: String) = Unit
    override suspend fun writeVideo(id: String, bytes: ByteArray) = false
    override suspend fun readVideo(id: String): ByteArray? = null
    override suspend fun videoPath(id: String): String? = null
    override suspend fun deleteVideo(id: String) = Unit
    override suspend fun recordingIds(): List<String> = emptyList()
}

/** `00042.jpg` for frame 42: names sort in frame order. */
internal fun workLapseFrameName(index: Int): String = "${index.toString().padStart(5, '0')}.jpg"

/** The frame number of a name written by [workLapseFrameName], `null` for anything else. */
internal fun workLapseFrameIndex(name: String): Int? =
    name.takeIf { it.length == 9 && it.endsWith(".jpg") }?.substring(0, 5)?.takeIf { s -> s.all { it.isDigit() } }?.toInt()
