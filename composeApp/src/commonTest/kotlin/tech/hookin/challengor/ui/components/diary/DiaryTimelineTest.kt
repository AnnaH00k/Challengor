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
import tech.hookin.challengor.ui.screens.today.todayUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DiaryTimelineTest {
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

    private fun timeline() = app.store.current.diaryOf(participation, clock.today())

    @Test
    fun emptyWithoutEntries() {
        assertTrue(timeline().isEmpty())
    }

    @Test
    fun daysWithNoteOrPhotoAreListedNewestFirst() = runTest {
        clock.date = jan3
        app.diary.setNote(participation.id, jan1, "First steps")
        assertIs<AddPhotoResult.Added>(app.diary.addPhoto(participation.id, jan3, byteArrayOf(1)))

        val days = timeline()
        assertEquals(listOf(jan3, jan1), days.map { it.date })
        assertEquals(listOf(3, 1), days.map { it.dayNumber })
        assertEquals("", days[0].note)
        assertEquals(1, days[0].photos.size)
        assertEquals("First steps", days[1].note)
        assertTrue(days[1].photos.isEmpty())
    }

    @Test
    fun noteAndPhotosOfOneDayShareAnEntry() = runTest {
        app.diary.setNote(participation.id, jan1, "Sunny")
        app.diary.addPhoto(participation.id, jan1, byteArrayOf(1))
        app.diary.addPhoto(participation.id, jan1, byteArrayOf(2))

        val day = timeline().single()
        assertEquals("Sunny", day.note)
        assertEquals(2, day.photos.size)
        assertTrue(day.editable)
    }

    @Test
    fun clearedNoteAndDeletedPhotoLeaveTheTimeline() = runTest {
        app.diary.setNote(participation.id, jan1, "Oops")
        val photo = assertIs<AddPhotoResult.Added>(app.diary.addPhoto(participation.id, jan1, byteArrayOf(1))).photo
        app.diary.setNote(participation.id, jan1, "")
        app.diary.deletePhoto(photo.id)

        assertTrue(timeline().isEmpty())
    }

    @Test
    fun daysAfterTheWindowAreReadOnly() {
        app.diary.setNote(participation.id, jan1, "Done")
        clock.date = LocalDate(2026, 2, 1)
        assertFalse(timeline().single().editable)
    }

    @Test
    fun todayChecklistCarriesTheDiary() = runTest {
        app.diary.setNote(participation.id, jan1, "Felt good")
        app.diary.addPhoto(participation.id, jan1, byteArrayOf(1))

        val item = app.store.current.todayUiState(me.id, jan1, jan1).active.single()
        assertEquals("Felt good", item.note)
        assertEquals(1, item.photos.size)
    }
}
