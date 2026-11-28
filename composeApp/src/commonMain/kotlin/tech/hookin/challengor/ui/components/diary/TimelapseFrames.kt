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
 * The frames of a timelapse for playing in the app. Uses the small previews (about 400 px), which
 * are plenty on a phone screen and decode fast enough for 60 fps.
 *
 * Decoded frames take far more memory than their JPEG bytes, so only the bytes of all frames are
 * kept, plus up to [DECODED_FRAMES] decoded ones. Short timelapses are therefore fully decoded
 * up front; long ones decode just ahead of the playhead.
 */
class TimelapseFrames internal constructor(
    val photos: List<ProgressPhoto>,
    private val diary: DiaryRepository,
) {
    private val bytes = arrayOfNulls<ByteArray>(photos.size)
    private val decoded = LinkedHashMap<Int, ImageBitmap>()
    private val lock = Mutex()

    /** How many frames have been read so far; the player shows progress until all are there. */
    var loadedCount by mutableIntStateOf(0)
        private set

    val size: Int get() = photos.size
    val isLoaded: Boolean get() = loadedCount >= photos.size

    /** Reads every frame's bytes and decodes the first [DECODED_FRAMES]. */
    internal suspend fun preload() = withContext(Dispatchers.Default) {
        photos.forEachIndexed { index, photo ->
            bytes[index] = runCatching { diary.imageOf(photo, thumbnail = true) }.getOrNull()
            if (index < DECODED_FRAMES) frame(index)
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
        val data = bytes.getOrNull(index) ?: return@withLock null
        val bitmap = withContext(Dispatchers.Default) { runCatching { data.decodeToImageBitmap() }.getOrNull() }
            ?: return@withLock null
        decoded[index] = bitmap
        while (decoded.size > DECODED_FRAMES) decoded.remove(decoded.keys.first())
        bitmap
    }

    private companion object {
        /** About 60 MB of 400 x 300 previews. */
        const val DECODED_FRAMES = 120
    }
}

/** Frames of [photos], loading in the background; a new list of photos starts over. */
@Composable
fun rememberTimelapseFrames(photos: List<ProgressPhoto>): TimelapseFrames {
    val diary = LocalAppContainer.current.diary
    val frames = remember(photos.map { it.id }) { TimelapseFrames(photos, diary) }
    LaunchedEffect(frames) { frames.preload() }
    return frames
}
