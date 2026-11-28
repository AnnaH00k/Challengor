package tech.hookin.challengor.ui.components.diary

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.AddPhotoResult
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.FakePhotoStorage
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Timing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class JourneyTest {
    private val jan1 = LocalDate(2026, 1, 1)
    private val jan3 = LocalDate(2026, 1, 3)
    private val clock = FakeClock(jan1)
    private val app = AppContainer(MapSettings(), clock, photoStorage = FakePhotoStorage(), seedSamples = false)
    private val me = assertNotNull(app.auth.createLocalProfile("Anna"))
    private val participation: Participation = run {
        val draft = ChallengeDraft(title = "Walk", topicsInput = "health", timing = Timing.Relative(5), tasks = mapOf(null to listOf(TaskDraft(title = "Walk"))))
        val challenge = assertNotNull(app.challenges.create(draft, me.id))
        assertNotNull(app.store.current.activeParticipation(challenge.id, me.id))
    }

    private fun journey() = app.store.current.journeyOf(participation, clock.today())

    private suspend fun addPhoto(date: LocalDate, byte: Int) =
        assertIs<AddPhotoResult.Added>(app.diary.addPhoto(participation.id, date, byteArrayOf(byte.toByte()))).photo

    @Test
    fun emptyWithoutPhotos() {
        app.diary.setNote(participation.id, jan1, "Only words")
        val journey = journey()
        assertTrue(journey.isEmpty)
        assertEquals(0, journey.photoCount)
        assertEquals(0, journey.dayCount)
    }

    @Test
    fun photosAreNewestDayFirstWithTheirDayNumber() = runTest {
        clock.date = jan3
        val late = addPhoto(jan3, 1)
        val early = addPhoto(jan1, 2)
        val alsoEarly = addPhoto(jan1, 3)

        val journey = journey()
        assertEquals(listOf(late.id, alsoEarly.id, early.id), journey.photos.map { it.photo.id })
        assertEquals(listOf(3, 1, 1), journey.photos.map { it.dayNumber })
        assertEquals(3, journey.photoCount)
        assertEquals(2, journey.dayCount)
    }

    @Test
    fun deletedPhotosLeaveTheJourney() = runTest {
        val photo = addPhoto(jan1, 1)
        addPhoto(jan1, 2)
        app.diary.deletePhoto(photo.id)

        assertEquals(1, journey().photoCount)
        assertEquals(1, journey().dayCount)
    }

    @Test
    fun photosAfterTheWindowAreReadOnly() = runTest {
        addPhoto(jan1, 1)
        assertTrue(journey().photos.single().editable)
        clock.date = LocalDate(2026, 2, 1)
        assertFalse(journey().photos.single().editable)
    }
}
