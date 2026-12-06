package tech.hookin.challengor.data.sync

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.runTest
import tech.hookin.challengor.data.AddPhotoResult
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.NoWorkLapseStorage
import tech.hookin.challengor.data.PhotoError
import tech.hookin.challengor.data.PhotoFileNames
import tech.hookin.challengor.data.PhotoStorage
import tech.hookin.challengor.data.SaveTimelapseResult
import tech.hookin.challengor.data.StoredPhoto
import tech.hookin.challengor.data.VideoEncoder
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.photosOf
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.MAX_PHOTOS_PER_DAY
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.Timelapse
import tech.hookin.challengor.model.Timing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Photo files in memory: the full image is the given bytes, the preview its first byte. Locked for the start-up clean-up thread. */
class MemoryPhotoStorage(override val isSupported: Boolean = true) : PhotoStorage {
    private val lock = Mutex()
    private val files = HashMap<String, ByteArray>()

    override suspend fun save(id: String, bytes: ByteArray): StoredPhoto? = lock.withLock {
        files["$id.jpg"] = bytes
        files["$id-thumb.jpg"] = byteArrayOf(bytes.first())
        StoredPhoto("$id.jpg", "$id-thumb.jpg", width = 3, height = 4)
    }

    override suspend fun read(file: String): ByteArray? = lock.withLock { files[file] }
    override suspend fun exists(file: String): Boolean = lock.withLock { file in files }
    override suspend fun delete(file: String) = lock.withLock { files.remove(file); Unit }
    override suspend fun write(file: String, bytes: ByteArray): Boolean = lock.withLock {
        if (!PhotoFileNames.isSafe(file)) return@withLock false
        files[file] = bytes
        true
    }

    suspend fun names(): Set<String> = lock.withLock { files.keys.toSet() }
    suspend fun clear() = lock.withLock { files.clear() }
}

/** Every video is the same three bytes. */
private object TinyEncoder : VideoEncoder {
    override val isSupported = true
    override suspend fun encode(
        frameCount: Int,
        frame: suspend (Int) -> ByteArray?,
        fps: Float,
        width: Int,
        height: Int,
        watermark: Boolean,
    ): ByteArray = byteArrayOf(7, 7, 7)
}

/** Fails every media write with [failure]; the device files still go through. */
private class MediaFailingBackend(private val inner: FakeSyncBackend, private val failure: () -> SyncException) : SyncBackend by inner {
    override suspend fun write(path: String, bytes: ByteArray): RemoteEntry {
        if (path.startsWith(MediaKeys.PREFIX)) throw failure()
        return inner.write(path, bytes)
    }
}

class MediaSyncTest {
    private val clock = FakeClock()
    private val backend = FakeSyncBackend()

    private class Device(val app: AppContainer, val photos: MemoryPhotoStorage, val media: MediaSync)

    private fun device(
        limits: MediaSyncLimits = MediaSyncLimits(),
        mediaOn: Boolean = true,
        syncBackend: SyncBackend = backend,
    ): Device {
        val settings = MapSettings()
        val photos = MemoryPhotoStorage()
        val media = MediaSync(settings, photos, NoWorkLapseStorage, downloadTimelapseVideos = true, limits = limits)
        val app = AppContainer(
            settings, clock, photoStorage = photos, seedSamples = false, videoEncoder = TinyEncoder,
            syncProviders = listOf(FakeSyncProvider(syncBackend)), syncExtensions = listOf(media),
        )
        if (mediaOn) app.sync.setMediaEnabled(true)
        return Device(app, photos, media)
    }

    /** Anna with a challenge she joined, on [device]. */
    private fun joined(device: Device): Participation {
        val app = device.app
        val anna = assertNotNull(app.auth.register("Anna", "anna@example.com", "secret1"))
        val challenge = assertNotNull(
            app.challenges.create(
                ChallengeDraft(title = "Walk", topicsInput = "health", timing = Timing.Relative(10), tasks = mapOf(null to listOf(TaskDraft("Walk")))),
                anna.id,
            ),
        )
        return assertNotNull(app.store.current.activeParticipation(challenge.id, anna.id))
    }

    private suspend fun Device.addPhoto(p: Participation, vararg bytes: Byte): ProgressPhoto =
        assertIs<AddPhotoResult.Added>(app.diary.addPhoto(p.id, clock.today(), bytes)).photo

    private fun Device.photo(id: String): ProgressPhoto = app.store.current.photos.single { it.id == id }

    private fun mediaFiles() = backend.files.keys.filter { it.startsWith(MediaKeys.PREFIX) }.toSet()

    @Test
    fun uploadSetsTheRemoteKeyOnce() = runTest {
        val a = device()
        val p = joined(a)
        val photo = a.addPhoto(p, 1, 2, 3)
        assertIs<SyncStatus.Idle>(a.app.sync.connect(fakeLink, ConnectChoice.MERGE))

        assertEquals(setOf("media/${photo.id}.jpg", "media/${photo.id}-thumb.jpg"), mediaFiles())
        assertEquals(listOf<Byte>(1, 2, 3), backend.files.getValue("media/${photo.id}.jpg").toList())
        val uploaded = a.photo(photo.id)
        assertEquals("media/${photo.id}.jpg", uploaded.remoteKey)
        assertTrue(uploaded.updatedAt > photo.updatedAt, "bumped, so other devices learn about the file")

        val writes = backend.writes
        a.app.sync.syncNow() // pushes the key
        a.app.sync.syncNow()
        assertEquals(uploaded.updatedAt, a.photo(photo.id).updatedAt, "no second bump")
        assertEquals(writes + 1, backend.writes, "only the device file with the key went up again")
        assertEquals(1, a.media.lastResult?.let { 1 })
    }

    @Test
    fun secondDeviceDownloadsWithoutBumping() = runTest {
        val a = device()
        val p = joined(a)
        val photo = a.addPhoto(p, 5, 6)
        a.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        a.app.sync.syncNow()
        val synced = a.photo(photo.id)

        val b = device()
        b.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        val there = b.photo(photo.id)
        assertEquals("${photo.id}.jpg", there.localFile)
        assertEquals("${photo.id}-thumb.jpg", there.thumbnailFile)
        assertEquals(synced.remoteKey, there.remoteKey, "the key travels with the record")
        assertEquals(synced.updatedAt, there.updatedAt, "file names are device-local: no bump")
        assertEquals(listOf<Byte>(5, 6), b.app.diary.imageOf(there)?.toList())
        assertEquals(listOf(photo.id), b.app.store.current.photosOf(p.id).map { it.id })

        // Nothing changes on the next syncs: no upload back, no new download.
        val writes = backend.writes
        b.app.sync.syncNow()
        a.app.sync.syncNow()
        assertEquals(writes, backend.writes)
        assertEquals(synced, a.photo(photo.id))
    }

    @Test
    fun deletedPhotoLosesItsRemoteFiles() = runTest {
        val a = device()
        val p = joined(a)
        val photo = a.addPhoto(p, 1)
        a.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        assertEquals(2, mediaFiles().size)

        assertTrue(a.app.diary.deletePhoto(photo.id))
        a.app.sync.syncNow()
        assertTrue(mediaFiles().isEmpty())
        val gone = a.photo(photo.id)
        assertTrue(gone.deleted)
        assertNull(gone.remoteKey)

        // Already missing remote files are fine too.
        a.app.sync.syncNow()
        assertEquals(0, a.media.lastResult?.failed)
    }

    @Test
    fun orphanFilesAreRemovedOnlyAfterADay() = runTest {
        val a = device()
        val p = joined(a)
        val photo = a.addPhoto(p, 1)
        a.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        backend.files["media/stray.jpg"] = byteArrayOf(1)

        a.app.sync.syncNow()
        clock.advanceMillis(23 * 3_600_000L)
        a.app.sync.syncNow()
        assertTrue("media/stray.jpg" in mediaFiles(), "younger than a day")

        clock.advanceMillis(2 * 3_600_000L)
        a.app.sync.syncNow()
        assertFalse("media/stray.jpg" in mediaFiles())
        assertEquals(setOf("media/${photo.id}.jpg", "media/${photo.id}-thumb.jpg"), mediaFiles(), "referenced files stay")
    }

    @Test
    fun orphansStayWhileAnotherDeviceCantBeRead() = runTest {
        val a = device()
        joined(a)
        a.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        backend.files["media/stray.jpg"] = byteArrayOf(1)
        backend.files[SyncPaths.device("broken")] = "not json".encodeToByteArray()

        a.app.sync.syncNow()
        clock.advanceDays(2)
        a.app.sync.syncNow()
        assertTrue("media/stray.jpg" in mediaFiles(), "that device's data might point to it")
    }

    @Test
    fun tooLargeFileIsSkipped() = runTest {
        val a = device(MediaSyncLimits(maxFileBytes = 4))
        val p = joined(a)
        val photo = a.addPhoto(p, 1, 2, 3, 4, 5, 6)
        assertIs<SyncStatus.Idle>(a.app.sync.connect(fakeLink, ConnectChoice.MERGE))

        assertEquals(setOf("media/${photo.id}-thumb.jpg"), mediaFiles(), "only the small preview went up")
        assertNull(a.photo(photo.id).remoteKey)
        assertEquals(1, a.media.lastResult?.tooLarge)
    }

    @Test
    fun oneRunMovesABoundedBatch() = runTest {
        val a = device(MediaSyncLimits(maxRunFiles = 3))
        val p = joined(a)
        repeat(4) { a.addPhoto(p, it.toByte()) }
        a.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        assertEquals(3, mediaFiles().size)
        assertEquals(true, a.media.lastResult?.more)

        repeat(2) { a.app.sync.syncNow() }
        assertEquals(8, mediaFiles().size)
        assertTrue(a.app.store.current.photos.all { it.remoteKey != null })
        assertEquals(false, a.media.lastResult?.more)
    }

    @Test
    fun textOnlyMovesNoFiles() = runTest {
        val a = device(mediaOn = false)
        val p = joined(a)
        val photo = a.addPhoto(p, 1)
        a.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        a.app.sync.syncNow()
        assertTrue(mediaFiles().isEmpty())
        assertNull(a.photo(photo.id).remoteKey)
        assertNull(a.media.lastResult)
    }

    @Test
    fun missingFilesWaitForTheDownload() = runTest {
        val a = device()
        val p = joined(a)
        val photo = a.addPhoto(p, 9)
        a.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        a.app.sync.syncNow()
        val b = device()
        b.app.sync.connect(fakeLink, ConnectChoice.MERGE)

        b.photos.clear() // e.g. the browser cleared its storage
        b.app.diary.forgetMissingFiles()
        val waiting = b.photo(photo.id)
        assertFalse(waiting.deleted)
        assertEquals("media/${photo.id}.jpg", waiting.remoteKey, "kept for the download")

        b.app.sync.syncNow()
        assertEquals("${photo.id}.jpg", b.photo(photo.id).localFile)
        assertEquals(listOf<Byte>(9), b.photos.read("${photo.id}.jpg")?.toList())
    }

    @Test
    fun profilePictureSyncsAndWaitsForTheDownload() = runTest {
        val a = device()
        val p = joined(a)
        assertTrue(a.app.profilePictures.setPicture(p.userId, byteArrayOf(4, 2)))
        a.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        a.app.sync.syncNow()
        val picture = assertNotNull(a.app.store.current.accounts.single { it.id == p.userId }.avatar)
        assertEquals("media/${picture.localFile}", picture.remoteKey)

        val b = device()
        b.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        val there = assertNotNull(b.app.store.current.accounts.single { it.id == p.userId }.avatar)
        assertEquals(picture.localFile, there.localFile)
        assertEquals(picture.updatedAt, there.updatedAt, "file names are device-local: no bump")

        b.photos.clear()
        b.app.profilePictures.forgetMissingFiles()
        val waiting = assertNotNull(b.app.store.current.accounts.single { it.id == p.userId }.avatar)
        assertNull(waiting.localFile)
        assertEquals(picture.remoteKey, waiting.remoteKey, "kept for the download")

        b.app.sync.syncNow()
        assertEquals(picture.localFile, b.app.store.current.accounts.single { it.id == p.userId }.avatar?.localFile)
    }

    @Test
    fun photosStillDownloadingCountTowardsTheDayLimit() = runTest {
        val a = device()
        val p = joined(a)
        repeat(MAX_PHOTOS_PER_DAY) { a.addPhoto(p, it.toByte()) }
        a.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        a.app.sync.syncNow()
        val b = device()
        b.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        b.photos.clear()
        b.app.diary.forgetMissingFiles()

        val result = b.app.diary.addPhoto(p.id, clock.today(), byteArrayOf(1))
        assertEquals(AddPhotoResult.Failed(PhotoError.DAY_FULL), result)
    }

    @Test
    fun collageVideoSyncsAndWaitsForItsFrames() = runTest {
        val a = device()
        val p = joined(a)
        a.addPhoto(p, 1)
        a.addPhoto(p, 2)
        val lapse = assertIs<SaveTimelapseResult.Saved>(a.app.timelapses.create(p.id)).timelapse
        assertNotNull(a.app.timelapses.exportVideo(lapse.id, 720, 1280, watermark = false))
        a.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        a.app.sync.syncNow()
        assertEquals("media/${lapse.id}.mp4", a.app.timelapses.timelapse(lapse.id)?.remoteKey)

        val b = device()
        b.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        val there = assertNotNull(b.app.timelapses.timelapse(lapse.id))
        assertEquals("${lapse.id}.mp4", there.videoFile)
        assertEquals(a.app.timelapses.timelapse(lapse.id)?.videoFormat, there.videoFormat, "reusable for export")

        // Frames that are still to come don't make the video stale.
        b.photos.delete(a.app.store.current.photos.first().localFile!!)
        b.photos.delete(a.app.store.current.photos.first().thumbnailFile!!)
        b.app.diary.forgetMissingFiles()
        b.app.timelapses.cleanUpVideos()
        assertEquals("${lapse.id}.mp4", b.app.timelapses.timelapse(lapse.id)?.videoFile)
    }

    @Test
    fun changedCollageDropsTheOldVideoEverywhere() = runTest {
        val a = device()
        val p = joined(a)
        repeat(3) { a.addPhoto(p, it.toByte()) }
        val lapse = assertIs<SaveTimelapseResult.Saved>(a.app.timelapses.create(p.id)).timelapse
        a.app.timelapses.exportVideo(lapse.id, 720, 1280, watermark = false)
        a.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        a.app.sync.syncNow()
        val b = device()
        b.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        assertNotNull(b.app.timelapses.timelapse(lapse.id)?.videoFile)

        clock.advanceMillis(1_000)
        a.app.timelapses.setSpeed(lapse.id, 20f)
        assertNull(a.app.timelapses.timelapse(lapse.id)?.remoteKey, "the uploaded video no longer matches")
        a.app.sync.syncNow()
        b.app.sync.syncNow()
        val changed = assertNotNull(b.app.timelapses.timelapse(lapse.id))
        assertEquals(20f, changed.fps)
        assertNull(changed.videoFile, "the old video isn't used or uploaded again")
    }

    @Test
    fun textSyncGoesOnWhenMediaUploadFails() = runTest {
        val a = device(syncBackend = MediaFailingBackend(backend) { SyncException.Other("Disk full") })
        val p = joined(a)
        val photo = a.addPhoto(p, 1)
        assertIs<SyncStatus.Idle>(a.app.sync.connect(fakeLink, ConnectChoice.MERGE))
        assertTrue(SyncPaths.device(a.app.sync.deviceId) in backend.files)
        assertTrue(mediaFiles().isEmpty())
        assertNull(a.photo(photo.id).remoteKey)
        assertEquals(2, a.media.lastResult?.failed)

        val b = device()
        b.app.sync.connect(fakeLink, ConnectChoice.MERGE)
        assertEquals(setOf("Walk"), b.app.store.current.challenges.map { it.title }.toSet())
    }

    @Test
    fun lostConnectionDuringMediaStillPushedTheText() = runTest {
        val a = device(syncBackend = MediaFailingBackend(backend) { SyncException.Offline() })
        val p = joined(a)
        a.addPhoto(p, 1)
        assertIs<SyncStatus.Offline>(a.app.sync.connect(fakeLink, ConnectChoice.MERGE))
        assertTrue(SyncPaths.device(a.app.sync.deviceId) in backend.files)
    }

    @Test
    fun mergeKeepsTheRemoteKeyAndDropsAStaleVideo() {
        val base = Timelapse(id = "t", participationId = "p", photoIds = listOf("a", "b"), createdAt = 1, updatedAt = 1)
        val local = LocalState(timelapses = listOf(base.copy(videoFile = "t.mp4", videoFormat = "f")))
        val sameFrames = base.copy(updatedAt = 2, remoteKey = "media/t.mp4", remoteVideoFormat = "f")
        val merged = mergeStates(local, listOf(LocalState(timelapses = listOf(sameFrames)))).timelapses.single()
        assertEquals("media/t.mp4", merged.remoteKey)
        assertEquals("t.mp4", merged.videoFile)

        val otherFrames = base.copy(photoIds = listOf("a"), updatedAt = 3)
        val changed = mergeStates(local, listOf(LocalState(timelapses = listOf(otherFrames)))).timelapses.single()
        assertNull(changed.videoFile)
        assertNull(changed.videoFormat)
    }
}
