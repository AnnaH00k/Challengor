package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.CameraFacing
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.WorkTimelapse
import tech.hookin.challengor.worklapse.RecorderStatus
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Work timelapse files in memory; frame `i` of a recording holds the bytes it was given. Locked,
 * since the container's start-up clean-up runs on another thread.
 */
private class MemoryWorkLapseStorage : WorkLapseStorage {
    private val lock = Mutex()
    private val frames = mutableMapOf<String, MutableMap<Int, ByteArray>>()
    private val videos = mutableMapOf<String, ByteArray>()
    override val isSupported = true
    override suspend fun writeFrame(id: String, index: Int, bytes: ByteArray): Boolean = lock.withLock {
        frames.getOrPut(id) { mutableMapOf() }[index] = bytes
        true
    }
    override suspend fun frames(id: String): List<Int> = lock.withLock { frames[id]?.keys?.sorted().orEmpty() }
    override suspend fun readFrame(id: String, index: Int): ByteArray? = lock.withLock { frames[id]?.get(index) }
    override suspend fun keepFrames(id: String, keep: List<Int>) = lock.withLock {
        val all = frames[id] ?: return@withLock
        frames[id] = keep.sorted().mapNotNull { all[it] }.withIndex().associateTo(mutableMapOf()) { it.index to it.value }
    }
    override suspend fun deleteFrames(id: String) = lock.withLock { frames.remove(id); Unit }
    override suspend fun writeVideo(id: String, bytes: ByteArray): Boolean = lock.withLock { videos[id] = bytes; true }
    override suspend fun readVideo(id: String): ByteArray? = lock.withLock { videos[id] }
    override suspend fun videoPath(id: String): String? = lock.withLock { if (id in videos) "/videos/$id.mp4" else null }
    override suspend fun deleteVideo(id: String) = lock.withLock { videos.remove(id); Unit }
    override suspend fun recordingIds(): List<String> = lock.withLock { frames.keys.toList() }
}

/** Returns the first byte of each frame it was given, and remembers the fps and watermark. */
private class FrameEncoder : VideoEncoder {
    var calls = 0
    var fps = 0f
    var watermark: Boolean? = null
    override val isSupported = true
    override suspend fun encode(
        frameCount: Int,
        frame: suspend (Int) -> ByteArray?,
        fps: Float,
        width: Int,
        height: Int,
        watermark: Boolean,
    ): ByteArray {
        calls++
        this.fps = fps
        this.watermark = watermark
        return (0 until frameCount).mapNotNull { frame(it)?.first() }.toByteArray()
    }
}

class WorkLapseRepositoryTest {
    private val clock = FakeClock()
    private val settings = MapSettings()
    private val storage = MemoryWorkLapseStorage()
    private val encoder = FrameEncoder()
    private val app = newApp()
    private val repo = app.workLapses
    private val capture = app.workLapseCapture

    /** A container on the same device: same saved data and files. */
    private fun newApp() = AppContainer(settings, clock, seedSamples = false, videoEncoder = encoder, workLapseStorage = storage)

    private fun joined(): Pair<Participation, String> {
        val me = assertNotNull(app.auth.createLocalProfile("Anna"))
        val draft = ChallengeDraft(
            title = "Study", topicsInput = "learning", timing = Timing.Relative(10),
            tasks = mapOf(null to listOf(TaskDraft(title = "Read", measured = true, timed = true, target = "30"), TaskDraft(title = "Stretch"))),
        )
        val challenge = assertNotNull(app.challenges.create(draft, me.id))
        val participation = assertNotNull(app.store.current.activeParticipation(challenge.id, me.id))
        val timed = app.store.current.tasksOf(challenge.id).first { it.timed }
        return participation to timed.id
    }

    private fun recording(): WorkTimelapse {
        val (p, taskId) = joined()
        return assertNotNull(repo.create(p.id, taskId, p.startDate, CameraFacing.FRONT))
    }

    /** Lets [seconds] of recording pass, saving every frame that falls due; frame bytes count up from [first]. */
    private suspend fun film(seconds: Int, first: Int = 0): Int {
        var next = first
        repeat(seconds * 4) {
            if (capture.frameDue()) capture.saveFrame(byteArrayOf((next++).toByte()))
            clock.advanceMillis(250)
        }
        return next
    }

    @Test
    fun onlyTimedTasksOfTheParticipationCanBeRecorded() {
        val (p, timedId) = joined()
        val untimed = app.store.current.tasks.first { !it.timed }
        assertNull(repo.create(p.id, untimed.id, p.startDate, CameraFacing.BACK))
        assertNull(repo.create("nope", timedId, p.startDate, CameraFacing.BACK))
        assertNotNull(repo.create(p.id, timedId, p.startDate, CameraFacing.BACK))
    }

    @Test
    fun framesAreSavedOncePerIntervalAndPausesAreSkipped() = runTest {
        val record = recording()
        capture.start(record.id, CameraFacing.FRONT)
        film(10)
        assertEquals(10, capture.state.value.frameCount)

        capture.pause()
        assertEquals(RecorderStatus.PAUSED, capture.state.value.status)
        clock.advanceMillis(60_000)
        assertFalse(capture.frameDue(), "nothing while paused")
        capture.resume()
        film(5)
        assertEquals(15, capture.state.value.frameCount)
        assertEquals((0 until 15).toList(), storage.frames(record.id))

        val id = assertNotNull(capture.stop())
        assertEquals(RecorderStatus.IDLE, capture.state.value.status)
        val saved = assertNotNull(repo.workTimelapse(id))
        assertTrue(saved.finished)
        assertEquals(15, saved.frameCount)
        assertTrue(saved.recordedMs in 14_000..16_000, "pauses don't count: ${saved.recordedMs}")
    }

    @Test
    fun fullFramesAreHalvedAndTheIntervalSaved() = runTest {
        val record = recording()
        capture.start(record.id, CameraFacing.FRONT)
        var next = 0
        while (capture.state.value.intervalMs == 1_000L) {
            if (capture.frameDue()) capture.saveFrame(byteArrayOf((next++).toByte()))
            clock.advanceMillis(250)
        }
        assertEquals(WORK_LAPSE_MAX_FRAMES, next)
        assertEquals(WORK_LAPSE_MAX_FRAMES / 2, capture.state.value.frameCount)
        assertEquals(2_000, capture.state.value.intervalMs)
        // Every second frame was kept, renumbered from 0.
        assertEquals((0 until 450).toList(), storage.frames(record.id))
        assertEquals(2.toByte(), storage.readFrame(record.id, 1)?.single())
        // Halving saves the new interval right away, for finishing after a crash.
        assertEquals(2_000, repo.workTimelapse(record.id)?.captureIntervalMs)
    }

    @Test
    fun videoUsesTheSavedFramesAndIsReusedUntilTheWatermarkChanges() = runTest {
        val record = recording()
        capture.start(record.id, CameraFacing.BACK)
        film(40)
        capture.stop()

        val video = assertNotNull(repo.exportVideo(record.id, watermark = true))
        assertEquals(WORK_LAPSE_MIN_FPS, encoder.fps)
        assertEquals(true, encoder.watermark)
        assertContentEquals((0 until 40).map { it.toByte() }, video.toList())
        assertNotNull(repo.videoPath(record.id))

        repo.exportVideo(record.id, watermark = true)
        assertEquals(1, encoder.calls, "reused")
        repo.exportVideo(record.id, watermark = false)
        assertEquals(2, encoder.calls, "going ad-free encodes it again")
        assertEquals(false, encoder.watermark)
    }

    @Test
    fun aRecordingCutShortCanBeFinishedFromItsFrames() = runTest {
        val record = recording()
        capture.start(record.id, CameraFacing.FRONT)
        film(20)
        // The app is killed: a new process knows only the saved data and the files.
        val restarted = newApp()
        assertEquals(15, restarted.workLapses.workTimelapse(record.id)?.frameCount, "progress is saved now and then")

        val leftovers = restarted.workLapses.leftovers(restarted.workLapseCapture.state.value.id)
        assertEquals(listOf(record.id), leftovers.map { it.id })
        assertTrue(restarted.workLapses.finishLeftover(record.id))
        val finished = assertNotNull(restarted.workLapses.workTimelapse(record.id))
        assertTrue(finished.finished)
        assertEquals(20, finished.frameCount)
        assertTrue(restarted.workLapses.leftovers(null).isEmpty())
        assertNotNull(restarted.workLapses.exportVideo(record.id, watermark = false))
    }

    @Test
    fun theRunningRecordingIsNoLeftoverAndOneWithoutFramesIsDeleted() = runTest {
        val record = recording()
        capture.start(record.id, CameraFacing.FRONT)
        assertTrue(repo.leftovers(capture.state.value.id).isEmpty())
        assertEquals(listOf(record.id), repo.leftovers(null).map { it.id })
        assertFalse(repo.finishLeftover(record.id), "no frames")
        assertNull(repo.workTimelapse(record.id))
    }

    @Test
    fun deletingRemovesFramesAndVideo() = runTest {
        val record = recording()
        capture.start(record.id, CameraFacing.FRONT)
        film(3)
        capture.stop()
        repo.exportVideo(record.id, watermark = false)

        assertTrue(repo.delete(record.id))
        assertNull(repo.workTimelapse(record.id))
        assertTrue(storage.frames(record.id).isEmpty())
        assertNull(storage.readVideo(record.id))
        assertTrue(app.store.current.workTimelapsesOf(record.participationId).isEmpty())
    }

    @Test
    fun cleanUpRemovesFilesNobodyKnowsAndForgetsMissingVideos() = runTest {
        val record = recording()
        capture.start(record.id, CameraFacing.FRONT)
        film(3)
        capture.stop()
        repo.exportVideo(record.id, watermark = false)
        storage.writeFrame("stray", 0, byteArrayOf(1))
        storage.deleteVideo(record.id)

        repo.cleanUp()
        assertTrue(storage.frames("stray").isEmpty())
        assertEquals(3, storage.frames(record.id).size, "known recordings keep their frames")
        assertNull(repo.workTimelapse(record.id)?.videoFile)
    }

    @Test
    fun deleteAllDataStopsTheRecordingAndRemovesItsFiles() = runTest {
        val record = recording()
        capture.start(record.id, CameraFacing.FRONT)
        film(3)
        app.deleteAllData()
        assertFalse(capture.state.value.active)
        assertTrue(app.store.current.workTimelapses.isEmpty())
    }

    @Test
    fun finishingIsANewerChangeThanTheLastProgress() {
        val record = recording()
        repo.saveProgress(record.id, WorkLapseProgress(frameCount = 3), recordedMs = 1_000)
        val saved = assertNotNull(repo.workTimelapse(record.id)).updatedAt
        repo.finish(record.id, WorkLapseProgress(frameCount = 3), recordedMs = 1_000)
        val finished = assertNotNull(repo.workTimelapse(record.id))
        assertTrue(finished.finished)
        assertTrue(finished.updatedAt > saved)
    }
}
