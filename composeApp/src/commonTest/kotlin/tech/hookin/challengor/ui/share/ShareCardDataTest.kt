package tech.hookin.challengor.ui.share

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.FakePhotoStorage
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.tasksOf
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Timing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareCardDataTest {
    private val clock = FakeClock()
    private val app = AppContainer(MapSettings(), clock, photoStorage = FakePhotoStorage(), seedSamples = false)

    private fun joined(title: String = "Morning walk"): Participation {
        val me = assertNotNull(app.auth.createLocalProfile("Anna"))
        val draft = ChallengeDraft(
            title = title,
            topicsInput = "health",
            timing = Timing.Relative(5),
            tasks = mapOf(null to listOf(TaskDraft(title = "Walk"))),
        )
        val challenge = assertNotNull(app.challenges.create(draft, me.id))
        return assertNotNull(app.store.current.activeParticipation(challenge.id, me.id))
    }

    private fun tick(p: Participation) {
        val task = app.store.current.tasksOf(p.challengeId).single()
        assertTrue(app.challenges.setTaskDone(p.id, task.id, clock.today(), true))
    }

    @Test
    fun unknownParticipationGivesNull() {
        assertNull(app.store.current.shareCardData("nope", clock.today(), clock.today()))
    }

    @Test
    fun firstDayWithoutAnything() {
        val p = joined()
        val data = assertNotNull(app.store.current.shareCardData(p.id, clock.today(), clock.today()))
        assertEquals("Morning walk", data.challengeTitle)
        assertEquals(1, data.dayNumber)
        assertEquals(5, data.totalDays)
        assertEquals(0, data.percent)
        assertEquals(0, data.streak)
        assertFalse(data.dayComplete)
        assertNull(data.note)
        assertFalse(data.hasPhotos)
        assertEquals(SHARE_LINK, data.link)
        assertFalse(data.link.startsWith("https://"))
    }

    @Test
    fun progressAndStreakFollowTickedDays() {
        val p = joined()
        tick(p)
        clock.advanceDays(1)
        tick(p)
        val data = assertNotNull(app.store.current.shareCardData(p.id, clock.today(), clock.today()))
        assertEquals(2, data.dayNumber)
        assertEquals(40, data.percent)
        assertEquals(0.4f, data.fraction, 0.001f)
        assertEquals(2, data.streak)
        assertTrue(data.dayComplete)
    }

    @Test
    fun noteAndPhotosOfThatDayOnly() = runTest {
        val p = joined()
        app.diary.setNote(p.id, clock.today(), "  Sunrise over the lake  ")
        app.diary.addPhoto(p.id, clock.today(), byteArrayOf(1))
        app.diary.addPhoto(p.id, clock.today(), byteArrayOf(2))
        clock.advanceDays(1)

        val today = assertNotNull(app.store.current.shareCardData(p.id, clock.today(), clock.today()))
        assertNull(today.note)
        assertFalse(today.hasPhotos)

        val yesterday = clock.today().minus(1, DateTimeUnit.DAY)
        val earlier = assertNotNull(app.store.current.shareCardData(p.id, yesterday, clock.today()))
        assertEquals("Sunrise over the lake", earlier.note)
        assertEquals(2, earlier.photos.size)
        assertEquals(1, earlier.dayNumber)
    }

    @Test
    fun dateOutsideTheWindowIsClamped() {
        val p = joined()
        val before = assertNotNull(app.store.current.shareCardData(p.id, p.startDate.minus(3, DateTimeUnit.DAY), clock.today()))
        assertEquals(1, before.dayNumber)
        assertEquals(p.startDate, before.date)
        val after = assertNotNull(app.store.current.shareCardData(p.id, p.endDate.plus(10, DateTimeUnit.DAY), clock.today()))
        assertEquals(5, after.dayNumber)
        assertEquals(p.endDate, after.date)
    }

    @Test
    fun fileNameIsSafe() {
        val p = joined(title = "Read 20 pages / day!")
        val data = assertNotNull(app.store.current.shareCardData(p.id, clock.today(), clock.today()))
        assertEquals("challengor-Read-20-pages--day-day-1.png", data.fileName())
    }
}
