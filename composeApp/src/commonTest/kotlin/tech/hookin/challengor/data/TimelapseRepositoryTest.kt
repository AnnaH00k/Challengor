package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.MAX_TIMELAPSE_FPS
import tech.hookin.challengor.model.MIN_TIMELAPSE_FPS
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.Timelapse
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.ui.components.diary.diaryOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Photo storage in memory that, like the real one, only accepts safe file names. */
private class MemoryStorage : PhotoStorage {
    val files = mutableMapOf<String, ByteArray>()
    override val isSupported = true
    override suspend fun save(id: String, bytes: ByteArray): StoredPhoto {
        files["$id.jpg"] = bytes
        files["$id-thumb.jpg"] = bytes
        return StoredPhoto("$id.jpg", "$id-thumb.jpg", width = 3, height = 4)
    }
    override suspend fun read(file: String): ByteArray? = files[file]
    override suspend fun exists(file: String): Boolean = file in files
    override suspend fun delete(file: String) { files.remove(file) }
    override suspend fun write(file: String, bytes: ByteArray): Boolean {
        if (!PhotoFileNames.isSafe(file)) return false
        files[file] = bytes
        return true
    }
}

/** Records what it was asked to encode and returns the frame bytes glued together. */
private class RecordingEncoder : VideoEncoder {
    val calls = mutableListOf<List<Byte>>()
    val watermarks = mutableListOf<Boolean>()
    override val isSupported = true
    override suspend fun encode(
        frameCount: Int,
        frame: suspend (Int) -> ByteArray?,
        fps: Float,
        width: Int,
        height: Int,
        watermark: Boolean,
    ): ByteArray {
        val frames = (0 until frameCount).mapNotNull { frame(it)?.single() }
        calls += frames
        watermarks += watermark
        return frames.toByteArray()
    }
}

class TimelapseRepositoryTest {
    private val clock = FakeClock()
    private val storage = MemoryStorage()
    private val encoder = RecordingEncoder()
    private val app = AppContainer(MapSettings(), clock, photoStorage = storage, seedSamples = false, videoEncoder = encoder)
    private val repo = app.timelapses

    private fun joined(photos: Boolean = true, name: String = "Anna"): Participation {
        val me = assertNotNull(app.auth.createLocalProfile(name))
        val draft = ChallengeDraft(
            title = "Walk", topicsInput = "health", timing = Timing.Relative(10),
            tasks = mapOf(null to listOf(TaskDraft(title = "Walk"))), photosEnabled = photos,
        )
        val challenge = assertNotNull(app.challenges.create(draft, me.id))
        return assertNotNull(app.store.current.activeParticipation(challenge.id, me.id))
    }

    /** Adds a one-byte photo [byte] on day [day] (1-based) of the participation. */
    private suspend fun photo(p: Participation, day: Int, byte: Int): ProgressPhoto {
        val date = p.startDate.plus(day - 1, DateTimeUnit.DAY)
        return assertIs<AddPhotoResult.Added>(app.diary.addPhoto(p.id, date, byteArrayOf(byte.toByte()))).photo
    }

    private fun saved(result: SaveTimelapseResult): Timelapse = assertIs<SaveTimelapseResult.Saved>(result).timelapse

    @Test
    fun framesFollowPhotoDatesNotTheOrderTheyWereAddedOrPicked() = runTest {
        val p = joined()
        clock.advanceDays(3)
        val third = photo(p, 3, 3)
        val first = photo(p, 1, 1)
        val second = photo(p, 2, 2)

        val timelapse = saved(repo.create(p.id, listOf(third.id, second.id, first.id)))
        assertEquals(listOf(first.id, second.id, third.id), timelapse.photoIds)
    }

    @Test
    fun deselectedPhotosAreLeftOut() = runTest {
        val p = joined()
        val a = photo(p, 1, 1)
        photo(p, 1, 2)
        val c = photo(p, 1, 3)
        val timelapse = saved(repo.create(p.id, setOf(a.id, c.id)))
        assertEquals(listOf(a.id, c.id), timelapse.photoIds)
    }

    @Test
    fun deletedPhotosAreSkipped() = runTest {
        val p = joined()
        val a = photo(p, 1, 1)
        val b = photo(p, 1, 2)
        val c = photo(p, 1, 3)
        val timelapse = saved(repo.create(p.id))
        app.diary.deletePhoto(b.id)

        assertEquals(listOf(a.id, c.id), repo.framesOf(timelapse).map { it.id })
        assertEquals(listOf(a.id, c.id), saved(repo.create(p.id)).photoIds, "New timelapses don't use deleted photos")
        assertEquals(listOf(a.id, c.id), saved(repo.create(p.id, listOf(a.id, b.id, c.id))).photoIds)
    }

    @Test
    fun photosOfOtherParticipationsAreIgnored() = runTest {
        val p = joined()
        val mine = listOf(photo(p, 1, 1), photo(p, 1, 2))
        val other = joined(name = "Ben")
        val foreign = photo(other, 1, 9)
        val timelapse = saved(repo.create(p.id, mine.map { it.id } + foreign.id))
        assertEquals(mine.map { it.id }, timelapse.photoIds)
    }

    @Test
    fun needsTwoFramesAndPhotosOn() = runTest {
        val p = joined()
        val only = photo(p, 1, 1)
        assertEquals(TimelapseError.TOO_FEW_FRAMES, assertIs<SaveTimelapseResult.Failed>(repo.create(p.id)).error)
        assertEquals(TimelapseError.TOO_FEW_FRAMES, assertIs<SaveTimelapseResult.Failed>(repo.create(p.id, listOf(only.id))).error)

        val off = joined(photos = false, name = "Ben")
        assertEquals(TimelapseError.PHOTOS_OFF, assertIs<SaveTimelapseResult.Failed>(repo.create(off.id)).error)
        assertEquals(TimelapseError.NOT_FOUND, assertIs<SaveTimelapseResult.Failed>(repo.create("nope")).error)
    }

    @Test
    fun speedStaysInRange() = runTest {
        val p = joined()
        photo(p, 1, 1)
        photo(p, 1, 2)
        val timelapse = saved(repo.create(p.id, fps = 500f))
        assertEquals(MAX_TIMELAPSE_FPS, timelapse.fps)
        assertEquals(MIN_TIMELAPSE_FPS, saved(repo.setSpeed(timelapse.id, 0.1f)).fps)
        assertEquals(24f, saved(repo.setSpeed(timelapse.id, 24f)).fps)
    }

    @Test
    fun attachesToADayOfTheWindowUpToToday() = runTest {
        val p = joined()
        photo(p, 1, 1)
        photo(p, 1, 2)
        val timelapse = saved(repo.create(p.id))

        assertFalse(repo.attach(timelapse.id, clock.today().plus(1, DateTimeUnit.DAY)), "Not in the future")
        assertFalse(repo.attach(timelapse.id, p.startDate.minus(1, DateTimeUnit.DAY)), "Not before the window")
        assertTrue(repo.attach(timelapse.id, clock.today()))
        val day = app.store.current.diaryOf(p, clock.today()).single { it.date == clock.today() }
        assertEquals(timelapse.id, day.timelapses.single().timelapse.id)

        assertTrue(repo.detach(timelapse.id))
        assertNull(repo.timelapse(timelapse.id)?.attachedDate)
    }

    @Test
    fun finishedChallengeDaysStillTakeATimelapse() = runTest {
        val p = joined()
        photo(p, 1, 1)
        photo(p, 1, 2)
        val timelapse = saved(repo.create(p.id))
        clock.advanceDays(30)
        assertTrue(repo.attach(timelapse.id, p.endDate))
    }

    @Test
    fun exportWritesTheVideoAndReusesIt() = runTest {
        val p = joined()
        photo(p, 1, 1)
        photo(p, 1, 2)
        val timelapse = saved(repo.create(p.id, fps = 8f))

        val video = assertNotNull(repo.exportVideo(timelapse.id, 1080, 1920, watermark = false))
        // Two frames at 8 fps loop until the video lasts 3 seconds: 24 frames.
        assertEquals(List(24) { if (it % 2 == 0) 1.toByte() else 2.toByte() }, encoder.calls.single())
        val file = assertNotNull(repo.timelapse(timelapse.id)?.videoFile)
        assertEquals("${timelapse.id}.mp4", file)
        assertEquals(video.toList(), storage.files[file]?.toList())

        repo.exportVideo(timelapse.id, 1080, 1920, watermark = false)
        assertEquals(1, encoder.calls.size, "The saved video is reused")
        repo.exportVideo(timelapse.id, 1080, 1080, watermark = false)
        assertEquals(2, encoder.calls.size, "Another format is encoded again")
    }

    @Test
    fun theWatermarkIsPartOfTheSavedVideo() = runTest {
        val p = joined()
        photo(p, 1, 1)
        photo(p, 1, 2)
        val timelapse = saved(repo.create(p.id))

        repo.exportVideo(timelapse.id, 1080, 1920, watermark = true)
        assertEquals(listOf(true), encoder.watermarks)
        assertEquals("1080x1920@v$VIDEO_ENCODER_VERSION+wm", repo.timelapse(timelapse.id)?.videoFormat)
        repo.exportVideo(timelapse.id, 1080, 1920, watermark = true)
        assertEquals(1, encoder.calls.size, "Reused while the watermark stays")

        repo.exportVideo(timelapse.id, 1080, 1920, watermark = false)
        assertEquals(listOf(true, false), encoder.watermarks, "Going ad-free encodes it again without the watermark")
    }

    @Test
    fun videosOfAnOlderEncoderAreEncodedAgain() = runTest {
        val p = joined()
        photo(p, 1, 1)
        photo(p, 1, 2)
        val timelapse = saved(repo.create(p.id))
        repo.exportVideo(timelapse.id, 1080, 1920, watermark = false)
        // What version 1 saved: just the size.
        app.store.update { s -> s.copy(timelapses = s.timelapses.map { it.copy(videoFormat = "1080x1920") }) }

        repo.exportVideo(timelapse.id, 1080, 1920, watermark = false)
        assertEquals(2, encoder.calls.size)
        assertEquals(videoFormatKey(1080, 1920, watermark = false), repo.timelapse(timelapse.id)?.videoFormat)
    }

    @Test
    fun videoFormatKeysTellSizeVersionAndWatermarkApart() {
        assertEquals("1080x1920@v$VIDEO_ENCODER_VERSION", videoFormatKey(1080, 1920, watermark = false))
        assertEquals("1080x1920@v$VIDEO_ENCODER_VERSION+wm", videoFormatKey(1080, 1920, watermark = true))
        assertTrue(videoFormatKey(1080, 1080, watermark = false) != videoFormatKey(1080, 1920, watermark = false))
    }

    @Test
    fun theWatermarkIsSmallAndInsideTheFrame() {
        val layout = watermarkLayout(1080, 1920)
        assertEquals(43f, layout.logoSize, "About 4 % of the width")
        assertTrue(layout.textSize < layout.logoSize)
        assertTrue(layout.margin > 0f && layout.gap > 0f)
        assertEquals(12f, watermarkLayout(100, 100).logoSize, "Never too small to see")
    }

    @Test
    fun changingSpeedOrDeletingDropsTheVideo() = runTest {
        val p = joined()
        photo(p, 1, 1)
        photo(p, 1, 2)
        val timelapse = saved(repo.create(p.id))
        repo.exportVideo(timelapse.id, 1080, 1080, watermark = false)
        val file = "${timelapse.id}.mp4"

        repo.setSpeed(timelapse.id, 30f)
        assertFalse(file in storage.files)
        assertNull(repo.timelapse(timelapse.id)?.videoFile)

        repo.exportVideo(timelapse.id, 1080, 1080, watermark = false)
        assertTrue(repo.delete(timelapse.id))
        assertFalse(file in storage.files)
        assertNull(repo.timelapse(timelapse.id))
        assertTrue(app.store.current.timelapses.single().deleted, "Soft-deleted so it can sync")
    }

    @Test
    fun aDeletedPhotoDoesNotSurviveInTheVideo() = runTest {
        val p = joined()
        photo(p, 1, 1)
        val b = photo(p, 1, 2)
        photo(p, 1, 3)
        val timelapse = saved(repo.create(p.id))
        repo.exportVideo(timelapse.id, 1080, 1080, watermark = false)

        app.diary.deletePhoto(b.id)
        repo.cleanUpVideos()
        assertFalse("${timelapse.id}.mp4" in storage.files)

        repo.exportVideo(timelapse.id, 1080, 1080, watermark = false)
        assertFalse(2.toByte() in encoder.calls.last())
    }

    @Test
    fun unsafeFileNamesAreRefused() {
        assertTrue(PhotoFileNames.isSafe(TimelapseRepository.videoFileName("0b6c2a4e-1d2f-4a8e-9a65-3c1f0e2d7b10")))
        assertFalse(PhotoFileNames.isSafe("../photos.mp4"))
        assertFalse(PhotoFileNames.isSafe("/data/evil.mp4"))
        assertFalse(PhotoFileNames.isSafe("clip.mov"))
    }

    @Test
    fun frameOrderLoopsShortVideosToThreeSeconds() {
        assertEquals(List(30) { it % 3 }, videoFrameOrder(3, fps = 10f))
        assertEquals(List(100) { it }, videoFrameOrder(100, fps = 10f), "Long enough already")
        assertEquals(emptyList(), videoFrameOrder(0, fps = 10f))
    }

    @Test
    fun backupImportDropsBrokenTimelapses() = runTest {
        val p = joined()
        val a = photo(p, 1, 1)
        val b = photo(p, 1, 2)
        val good = saved(repo.create(p.id))
        fun bad(id: String, participationId: String = p.id) = good.copy(id = id, participationId = participationId)
        app.store.update { state ->
            state.copy(
                timelapses = state.timelapses + listOf(
                    bad("../escape"),
                    bad("unknown-participation", participationId = "nobody"),
                    bad("crafted").copy(
                        photoIds = listOf(a.id, "foreign-photo", b.id, a.id),
                        fps = 1000f,
                        // Deleting the timelapse would delete this photo's file.
                        videoFile = a.localFile,
                        attachedDate = LocalDate(1999, 1, 1),
                    ),
                ),
            )
        }

        val fresh = testContainer()
        val result = assertIs<BackupImport.Restored>(fresh.transfer.importBackup(app.transfer.exportBackup()))
        assertEquals(2, result.skipped)
        val kept = fresh.store.current.timelapses.associateBy { it.id }
        assertEquals(setOf(good.id, "crafted"), kept.keys)
        val crafted = kept.getValue("crafted")
        assertEquals(listOf(a.id, b.id), crafted.photoIds)
        assertEquals(MAX_TIMELAPSE_FPS, crafted.fps)
        assertNull(crafted.videoFile)
        assertNull(crafted.attachedDate)
    }

    @Test
    fun backupWithTooManyTimelapsesIsRefused() = runTest {
        val p = joined()
        photo(p, 1, 1)
        photo(p, 1, 2)
        val one = saved(repo.create(p.id))
        app.store.update { state ->
            state.copy(timelapses = List(ImportLimits.MAX_TIMELAPSES + 1) { one.copy(id = "t$it") })
        }
        assertIs<BackupImport.Invalid>(testContainer().transfer.importBackup(app.transfer.exportBackup()))
    }
}
