package tech.hookin.challengor.demo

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
import kotlin.random.Random

/**
 * Debug only: replaces all app data with [DemoData]'s year of "Mia", including drawn progress
 * photos, a profile picture, a collage video and a work timelapse with its frames and video.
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

        val photos = result.photos.mapIndexedNotNull { index, wish ->
            val portrait = random.nextInt(3) == 0
            val bytes = DemoPainter.photo(wish.theme, random, portrait)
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

        val avatarStored = storage.save("demo-avatar", DemoPainter.avatar())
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

        // The work timelapse's frames: Mia at her desk, drawn frame by frame.
        state.workTimelapses.find { it.id == DemoData.WORK_LAPSE_ID }?.let { record ->
            repeat(record.frameCount) { i ->
                workLapseStorage.writeFrame(record.id, i, DemoPainter.workFrame(i, record.frameCount, FRAME_WIDTH, FRAME_HEIGHT))
            }
        }

        // Both videos made already, with the watermark when the user sees ads (like the app does).
        val watermark = !container.entitlements.entitlements.value.adFree
        if (collage != null) container.timelapses.exportVideo(collage.id, ShareFormat.STORY.widthPx, ShareFormat.STORY.heightPx, watermark)
        container.workLapses.exportVideo(DemoData.WORK_LAPSE_ID, watermark)
    }
}
