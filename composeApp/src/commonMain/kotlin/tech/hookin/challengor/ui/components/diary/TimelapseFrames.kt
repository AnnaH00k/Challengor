package tech.hookin.challengor.ui.components.diary

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import tech.hookin.challengor.data.DiaryRepository
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.LocalAppContainer

/**
 * The frames of a collage video for playing in the app.
 *
 * Small players use the previews (about 400 px), which decode fast enough for 60 fps. Their bytes are
 * all kept in memory, so short videos are fully decoded up front and long ones decode as they play.
 *
 * With [fullSize] (the full-screen player) the frames are the full photos, sharp on any screen. Those
 * are read from storage as they play instead of all kept, since hundreds of them would not fit in
 * memory; a slow decode just holds the frame a little longer.
 *
 * Decoded frames take far more memory than their JPEG bytes, so only up to [MAX_DECODED_PIXELS]
 * pixels of decoded frames are kept, the most recently shown first.
 */
class TimelapseFrames internal constructor(
    val photos: List<ProgressPhoto>,
    private val diary: DiaryRepository,
    private val fullSize: Boolean = false,
) {
    private val bytes = arrayOfNulls<ByteArray>(photos.size)
    private val decoded = LinkedHashMap<Int, ImageBitmap>()
    private var decodedPixels = 0L
    private val lock = Mutex()

    /** How many frames have been read so far; the player shows progress until all are there. */
    var loadedCount by mutableIntStateOf(0)
        private set

    val size: Int get() = photos.size
    val isLoaded: Boolean get() = loadedCount >= photos.size

    /** Reads every preview's bytes and decodes the first ones; full-size frames are only read when shown. */
    internal suspend fun preload() = withContext(Dispatchers.Default) {
        if (fullSize) {
            frame(0)
            loadedCount = photos.size
            return@withContext
        }
        photos.forEachIndexed { index, photo ->
            bytes[index] = runCatching { diary.imageOf(photo, thumbnail = true) }.getOrNull()
            if (decodedPixels < MAX_DECODED_PIXELS) frame(index)
            loadedCount = index + 1
        }
    }

    /** Frame [index] decoded, or `null` if its file is unreadable or not read yet. */
    suspend fun frame(index: Int): ImageBitmap? = lock.withLock {
        decoded[index]?.let { bitmap ->
            // Most recently used goes last, so the eldest entry is dropped first.
            decoded.remove(index)
            decoded[index] = bitmap
            return@withLock bitmap
        }
        val data = if (fullSize) {
            val photo = photos.getOrNull(index) ?: return@withLock null
            runCatching { diary.imageOf(photo) }.getOrNull()
        } else {
            bytes.getOrNull(index)
        } ?: return@withLock null
        val bitmap = withContext(Dispatchers.Default) { runCatching { data.decodeToImageBitmap() }.getOrNull() }
            ?: return@withLock null
        decoded[index] = bitmap
        decodedPixels += bitmap.pixels()
        // Always keeps the frame just decoded, however big.
        while (decodedPixels > MAX_DECODED_PIXELS && decoded.size > 1) {
            val eldest = decoded.keys.first()
            decodedPixels -= decoded.remove(eldest)?.pixels() ?: 0
        }
        bitmap
    }

    private fun ImageBitmap.pixels(): Long = width.toLong() * height

    private companion object {
        /** About 60 MB: 120 previews of 400 x 300, or a few full photos. */
        const val MAX_DECODED_PIXELS = 15_000_000L
    }
}

/**
 * Frames of [photos], loading in the background; a new list of photos starts over.
 * [fullSize] plays the full photos instead of the previews, for the full-screen player.
 */
@Composable
fun rememberTimelapseFrames(photos: List<ProgressPhoto>, fullSize: Boolean = false): TimelapseFrames {
    val diary = LocalAppContainer.current.diary
    val frames = remember(photos.map { it.id }, fullSize) { TimelapseFrames(photos, diary, fullSize) }
    LaunchedEffect(frames) { frames.preload() }
    return frames
}
