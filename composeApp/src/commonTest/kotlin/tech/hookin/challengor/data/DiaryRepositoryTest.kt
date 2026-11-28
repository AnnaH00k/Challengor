package tech.hookin.challengor.data

import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.MAX_NOTE_LENGTH
import tech.hookin.challengor.model.MAX_PHOTOS_PER_DAY
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Timing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Keeps photo files in memory. */
class FakePhotoStorage(override val isSupported: Boolean = true) : PhotoStorage {
    val files = mutableMapOf<String, ByteArray>()
    override suspend fun save(id: String, bytes: ByteArray): StoredPhoto? {
        if (bytes.isEmpty()) return null
        files["$id.jpg"] = bytes
        files["$id-thumb.jpg"] = bytes
        return StoredPhoto("$id.jpg", "$id-thumb.jpg", width = 3, height = 4)
    }
    override suspend fun read(file: String): ByteArray? = files[file]
    override suspend fun exists(file: String): Boolean = file in files
    override suspend fun delete(file: String) { files.remove(file) }
}

class DiaryRepositoryTest {
    private val clock = FakeClock()
    private val photos = FakePhotoStorage()
    private val app = AppContainer(com.russhwolf.settings.MapSettings(), clock, photoStorage = photos, seedSamples = false)

    private fun joined(notes: Boolean = true, photos: Boolean = true): Participation {
        val me = assertNotNull(app.auth.createLocalProfile("Anna"))
        val draft = ChallengeDraft(
            title = "Walk", topicsInput = "health", timing = Timing.Relative(5),
            tasks = mapOf(null to listOf(TaskDraft(title = "Walk"))), notesEnabled = notes, photosEnabled = photos,
        )
        val challenge = assertNotNull(app.challenges.create(draft, me.id))
        return assertNotNull(app.store.current.activeParticipation(challenge.id, me.id))
    }

    @Test
    fun noteIsSavedTrimmedAndCut() {
        val p = joined()
        assertTrue(app.diary.setNote(p.id, clock.today(), "  " + "a".repeat(MAX_NOTE_LENGTH + 10) + " "))
        assertEquals(MAX_NOTE_LENGTH, app.store.current.noteOf(p.id, clock.today())?.text?.length)
    }

    @Test
    fun blankNoteDeletesSoftly() {
        val p = joined()
        app.diary.setNote(p.id, clock.today(), "Felt great")
        app.diary.setNote(p.id, clock.today(), "  ")
        assertNull(app.store.current.noteOf(p.id, clock.today()))
        assertTrue(app.store.current.notes.single().deleted)
    }

    @Test
    fun futureDayCannotBeWritten() {
        val p = joined()
        assertFalse(app.diary.setNote(p.id, clock.today().plus(1, DateTimeUnit.DAY), "Later"))
    }

    @Test
    fun photoIsStoredAndReadable() = runTest {
        val p = joined()
        val added = assertIs<AddPhotoResult.Added>(app.diary.addPhoto(p.id, clock.today(), byteArrayOf(1, 2)))
        assertEquals(added.photo, app.store.current.coverPhotoOf(p.id))
        assertNull(added.photo.remoteKey, "Not uploaded yet")
        assertEquals(listOf<Byte>(1, 2), app.diary.imageOf(added.photo)?.toList())
    }

    @Test
    fun dayHoldsLimitedPhotos() = runTest {
        val p = joined()
        repeat(MAX_PHOTOS_PER_DAY) { app.diary.addPhoto(p.id, clock.today(), byteArrayOf(1)) }
        val result = assertIs<AddPhotoResult.Failed>(app.diary.addPhoto(p.id, clock.today(), byteArrayOf(1)))
        assertEquals(PhotoError.DAY_FULL, result.error)
    }

    @Test
    fun deletedPhotoLosesItsFiles() = runTest {
        val p = joined()
        val added = assertIs<AddPhotoResult.Added>(app.diary.addPhoto(p.id, clock.today(), byteArrayOf(1)))
        assertTrue(app.diary.deletePhoto(added.photo.id))
        assertTrue(photos.files.isEmpty())
        assertTrue(app.store.current.photosOf(p.id).isEmpty())
    }

    @Test
    fun unsupportedPlatformRefusesPhotos() = runTest {
        val web = AppContainer(com.russhwolf.settings.MapSettings(), clock, photoStorage = NoPhotoStorage, seedSamples = false)
        val result = assertIs<AddPhotoResult.Failed>(web.diary.addPhoto("x", clock.today(), byteArrayOf(1)))
        assertEquals(PhotoError.NOT_SUPPORTED, result.error)
    }

    @Test
    fun stateWithoutDiaryFieldsStillLoads() {
        val old = """{"accounts":[],"challenges":[],"currentUserId":null}"""
        val state = AppJson.decodeFromString<LocalState>(old)
        assertTrue(state.notes.isEmpty() && state.photos.isEmpty())
    }

    @Test
    fun photosWithoutFilesAreHiddenButKept() = runTest {
        val p = joined()
        assertIs<AddPhotoResult.Added>(app.diary.addPhoto(p.id, clock.today(), byteArrayOf(1)))
        photos.files.clear() // e.g. a backup restored on a new device
        app.diary.forgetMissingFiles()
        assertTrue(app.store.current.photosOf(p.id).isEmpty())
        assertNull(app.store.current.photos.single().localFile)
        assertFalse(app.store.current.photos.single().deleted, "metadata stays for a later sync")
    }

    @Test
    fun creatorCanSwitchOffNotesAndPhotos() = runTest {
        val p = joined(notes = false, photos = false)
        assertFalse(app.diary.setNote(p.id, clock.today(), "Slept well"))
        assertNull(app.store.current.noteOf(p.id, clock.today()))
        val result = assertIs<AddPhotoResult.Failed>(app.diary.addPhoto(p.id, clock.today(), byteArrayOf(1)))
        assertEquals(PhotoError.NOT_ALLOWED, result.error)
        assertTrue(photos.files.isEmpty())
    }

    @Test
    fun notesOnlyChallengeStillTakesNotes() = runTest {
        val p = joined(photos = false)
        assertTrue(app.diary.setNote(p.id, clock.today(), "Slept well"))
        assertIs<AddPhotoResult.Failed>(app.diary.addPhoto(p.id, clock.today(), byteArrayOf(1)))
    }
}
