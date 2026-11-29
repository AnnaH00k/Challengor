package tech.hookin.challengor.demo

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.div
import io.github.vinceglb.filekit.exists
import io.github.vinceglb.filekit.filesDir
import io.github.vinceglb.filekit.list
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.readBytes
import kotlinx.datetime.TimeZone
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.DemoData
import tech.hookin.challengor.data.badgesOf
import tech.hookin.challengor.data.providePhotoStorage
import tech.hookin.challengor.data.provideWorkLapseStorage
import tech.hookin.challengor.model.ProfileImage
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.Timelapse
import tech.hookin.challengor.ui.share.ShareFormat
import tech.hookin.challengor.ui.share.samplePhotos
import kotlin.random.Random

/**
 * Debug only: replaces all app data with [DemoData]'s year of "Mia", including drawn progress
 * photos, a profile picture, a collage video and a work timelapse with its frames and video.
 * The pictures are real photos when the capture scripts have copied `store-screenshots/demo-media`
 * to `<app files>/demo-media` (see [DemoMedia]), and drawn by [DemoPainter] otherwise.
 * Android: `adb shell am start ... --ez seed_demo true`; iOS: the `-seed_demo YES` launch argument.
 */
object DemoSeeder {
    /** Frame size of the drawn work timelapse; the video is scaled up to 1080 x 1920. */
    private const val FRAME_WIDTH = 720
    private const val FRAME_HEIGHT = 1280

    suspend fun seed() {
        val container = AppContainer.shared
        val clock = container.clock
        val store = container.store
        val storage = providePhotoStorage()
        val workLapseStorage = provideWorkLapseStorage()
        val before = store.current

        // Remove the files of whatever was stored before.
        if (container.workLapseCapture.state.value.active) container.workLapseRecorder.stop()
        before.photos.forEach { photo -> listOfNotNull(photo.localFile, photo.thumbnailFile).forEach { storage.delete(it) } }
        before.accounts.mapNotNull { it.avatar?.localFile }.forEach { storage.delete(it) }
        container.timelapses.deleteFiles(before.timelapses)
        container.workLapses.deleteFiles(before.workTimelapses)

        val timeZone = TimeZone.currentSystemDefault()
        val today = clock.today()
        val now = clock.nowMillis()
        val result = DemoData.build(today, timeZone, now)
        val random = Random(7)
        val media = DemoMedia.find()
        val picks = media?.let { pickMedia(it, result.photos) }.orEmpty()

        val photos = result.photos.mapIndexedNotNull { index, wish ->
            val portrait = random.nextInt(3) == 0
            val bytes = picks[index]?.let { media?.read(it) } ?: DemoPainter.photo(wish.theme, random, portrait)
            val id = "demo-photo-$index"
            val stored = storage.save(id, bytes) ?: return@mapIndexedNotNull null
            ProgressPhoto(
                id = id,
                participationId = wish.participationId,
                date = wish.date,
                localFile = stored.file,
                thumbnailFile = stored.thumbnailFile,
                width = stored.width,
                height = stored.height,
                createdAt = wish.takenAt,
                updatedAt = wish.takenAt,
            )
        }

        val avatarStored = storage.save("demo-avatar", media?.avatar() ?: DemoPainter.avatar())
        val avatar = avatarStored?.let {
            storage.delete(it.file) // only the small version is used, like ProfilePictureRepository
            ProfileImage(id = "demo-avatar", localFile = it.thumbnailFile, updatedAt = now)
        }

        // A collage video of the journey's photos, oldest first.
        val journeyPhotos = photos.filter { it.participationId == DemoData.JOURNEY_RUN_ID }.sortedWith(compareBy({ it.date }, { it.createdAt }))
        val collage = journeyPhotos.takeIf { it.size >= 2 }?.let {
            Timelapse(
                id = DemoData.COLLAGE_ID,
                participationId = DemoData.JOURNEY_RUN_ID,
                photoIds = it.map { photo -> photo.id },
                fps = 6f,
                createdAt = now - 3 * 24 * 3_600_000L,
                updatedAt = now - 3 * 24 * 3_600_000L,
            )
        }

        val state = result.state.copy(
            photos = photos,
            accounts = result.state.accounts.map { if (it.id == DemoData.USER_ID) it.copy(avatar = avatar) else it },
            timelapses = listOfNotNull(collage),
        )
        store.update { state }

        // Badges earned "over the year" shouldn't all pop up as new celebrations.
        val earned = state.badgesOf(DemoData.USER_ID, today, timeZone).filter { it.earned }.map { it.badge.id }
        container.preferences.initSeenBadges(DemoData.USER_ID, earned)

        // The work timelapse's frames: Mia at her desk, from the demo media's clip or drawn frame by frame.
        state.workTimelapses.find { it.id == DemoData.WORK_LAPSE_ID }?.let { record ->
            repeat(record.frameCount) { i ->
                val frame = media?.workFrame(i, record.frameCount)
                    ?: DemoPainter.workFrame(i, record.frameCount, FRAME_WIDTH, FRAME_HEIGHT)
                workLapseStorage.writeFrame(record.id, i, frame)
            }
        }

        // Both videos made already, with the watermark when the user sees ads (like the app does).
        val watermark = !container.entitlements.entitlements.value.adFree
        if (collage != null) container.timelapses.exportVideo(collage.id, ShareFormat.STORY.widthPx, ShareFormat.STORY.heightPx, watermark)
        container.workLapses.exportVideo(DemoData.WORK_LAPSE_ID, watermark)
    }

    /**
     * A stock photo for each of [wishes], by index. The photos the journey share cards show
     * ([samplePhotos]) get theirs first, so no picture shows up twice on a card.
     */
    private fun pickMedia(media: DemoMedia, wishes: List<DemoData.PhotoWish>): Map<Int, PlatformFile> {
        val drafts = wishes.mapIndexed { i, wish ->
            ProgressPhoto("$i", wish.participationId, wish.date, null, null, 0, 0, wish.takenAt, wish.takenAt)
        }
        val shown = drafts.groupBy { it.participationId }.values
            .flatMap { run -> samplePhotos(run.sortedWith(compareBy({ it.date }, { it.createdAt }))) }
            .map { it.id.toInt() }
        return (shown + (wishes.indices - shown.toSet()))
            .mapNotNull { i -> media.pick(wishes[i].theme)?.let { i to it } }
            .toMap()
    }
}

/**
 * Stock media for the demo (debug builds only), in `<app files>/demo-media`: JPEGs in `photos/<theme>/`
 * (theme = [DemoData.PhotoTheme] in lower case), `avatar.jpg`, and in `worklapse/` the frames of
 * a clip in their order. `store-screenshots/demo-media` has these files and their credits.
 */
private class DemoMedia(private val root: PlatformFile) {
    private val shuffle = Random(11)
    private val pools = mutableMapOf<DemoData.PhotoTheme, List<PlatformFile>>()
    private val used = mutableMapOf<DemoData.PhotoTheme, Int>()
    private val frames by lazy { jpegs(root / "worklapse") }

    /** The theme's photos in turn, in a shuffled order; null if it has none. */
    fun pick(theme: DemoData.PhotoTheme): PlatformFile? {
        val pool = pools.getOrPut(theme) { jpegs(root / "photos" / theme.name.lowercase()).shuffled(shuffle) }
        if (pool.isEmpty()) return null
        val n = used[theme] ?: 0
        used[theme] = n + 1
        return pool[n % pool.size]
    }

    suspend fun avatar(): ByteArray? = read(root / "avatar.jpg")

    /** Frame [index] of [count], spread over the clip whatever its number of frames. */
    suspend fun workFrame(index: Int, count: Int): ByteArray? {
        if (frames.isEmpty()) return null
        return read(frames[(index.toLong() * frames.size / count.coerceAtLeast(1)).toInt().coerceIn(frames.indices)])
    }

    private fun jpegs(dir: PlatformFile): List<PlatformFile> =
        runCatching { if (dir.exists()) dir.list().filter { it.name.endsWith(".jpg") }.sortedBy { it.name } else emptyList() }
            .getOrDefault(emptyList())

    suspend fun read(file: PlatformFile): ByteArray? = runCatching { if (file.exists()) file.readBytes() else null }.getOrNull()

    companion object {
        fun find(): DemoMedia? = (FileKit.filesDir / "demo-media").takeIf { it.exists() }?.let(::DemoMedia)
    }
}
