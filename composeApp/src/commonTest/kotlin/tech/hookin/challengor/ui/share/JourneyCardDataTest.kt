package tech.hookin.challengor.ui.share

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.FakePhotoStorage
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.tasksOf
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.DayOutcome
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.Timing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JourneyCardDataTest {
    private val clock = FakeClock()
    private val app = AppContainer(MapSettings(), clock, photoStorage = FakePhotoStorage(), seedSamples = false)

    private fun joined(title: String = "Morning walk", days: Int = 5): Participation {
        val me = assertNotNull(app.auth.createLocalProfile("Anna"))
        val draft = ChallengeDraft(
            title = title,
            topicsInput = "health",
            timing = Timing.Relative(days),
            tasks = mapOf(null to listOf(TaskDraft(title = "Walk"))),
        )
        val challenge = assertNotNull(app.challenges.create(draft, me.id))
        return assertNotNull(app.store.current.activeParticipation(challenge.id, me.id))
    }

    private fun tick(p: Participation) {
        val task = app.store.current.tasksOf(p.challengeId).single()
        assertTrue(app.challenges.setTaskDone(p.id, task.id, clock.today(), true))
    }

    private fun photo(id: String, date: LocalDate, createdAt: Long = 0) = ProgressPhoto(
        id = id, participationId = "x", date = date,
        localFile = "$id.jpg", thumbnailFile = null, width = 800, height = 600, createdAt = createdAt, updatedAt = 0,
    )

    @Test
    fun unknownParticipationGivesNull() {
        assertNull(app.store.current.journeyCardData("nope", clock.today()))
    }

    @Test
    fun firstDayWithoutAnything() {
        val p = joined()
        val data = assertNotNull(app.store.current.journeyCardData(p.id, clock.today()))
        assertEquals("Morning walk", data.challengeTitle)
        assertEquals(p.startDate, data.startDate)
        assertEquals(1, data.currentDay)
        assertEquals(5, data.totalDays)
        assertEquals(0, data.percent)
        assertEquals(0, data.streak)
        assertEquals(0, data.onTimeDays)
        assertEquals(listOf(DayOutcome.OPEN) + List(4) { DayOutcome.UPCOMING }, data.outcomes)
        assertNull(data.note)
        assertFalse(data.hasPhotos)
    }

    @Test
    fun progressOutcomesAndOnTimeDaysOverTheRun() {
        val p = joined()
        tick(p)
        clock.advanceDays(1)
        clock.advanceDays(1)
        tick(p)
        val data = assertNotNull(app.store.current.journeyCardData(p.id, clock.today()))
        assertEquals(3, data.currentDay)
        assertEquals(40, data.percent)
        assertEquals(0.4f, data.fraction, 0.001f)
        assertEquals(2, data.onTimeDays)
        // The weekly freeze bridges the missed day.
        assertEquals(2, data.streak)
        assertEquals(
            listOf(DayOutcome.ON_TIME, DayOutcome.MISSED, DayOutcome.ON_TIME, DayOutcome.UPCOMING, DayOutcome.UPCOMING),
            data.outcomes,
        )
    }

    @Test
    fun todayAfterTheWindowIsClampedToTheLastDay() {
        val p = joined()
        val later = p.endDate.plus(10, DateTimeUnit.DAY)
        val data = assertNotNull(app.store.current.journeyCardData(p.id, later))
        assertEquals(5, data.currentDay)
        assertEquals(5, data.outcomes.size)
    }

    @Test
    fun newestNonBlankNoteIsTheQuote() = runTest {
        val p = joined()
        app.diary.setNote(p.id, clock.today(), "  First steps  ")
        clock.advanceDays(1)
        app.diary.setNote(p.id, clock.today(), "Rain all day")
        clock.advanceDays(1)
        app.diary.setNote(p.id, clock.today(), "   ")
        val data = assertNotNull(app.store.current.journeyCardData(p.id, clock.today()))
        assertEquals("Rain all day", data.note)
    }

    @Test
    fun newestPhotoOfEachDay() = runTest {
        val p = joined()
        app.diary.addPhoto(p.id, clock.today(), byteArrayOf(1))
        app.diary.addPhoto(p.id, clock.today(), byteArrayOf(2))
        clock.advanceDays(1)
        clock.advanceDays(1)
        app.diary.addPhoto(p.id, clock.today(), byteArrayOf(3))
        val data = assertNotNull(app.store.current.journeyCardData(p.id, clock.today()))
        assertEquals(2, data.photos.size)
        val firstDay = app.store.current.photos.filter { it.date == p.startDate }.maxBy { it.createdAt }
        assertEquals(firstDay.id, data.photos.first().id)
        assertEquals(clock.today(), data.photos.last().date)
    }

    @Test
    fun manyPhotoDaysAreSampledEvenlyKeepingFirstAndLatest() {
        val start = LocalDate(2026, 1, 1)
        val photos = List(30) { photo("p$it", start.plus(it, DateTimeUnit.DAY), createdAt = it.toLong()) }
        val sampled = samplePhotos(photos)
        assertEquals(MAX_JOURNEY_PHOTOS, sampled.size)
        assertEquals("p0", sampled.first().id)
        assertEquals("p29", sampled.last().id)
        assertEquals(sampled.size, sampled.map { it.date }.distinct().size)
        assertEquals(sampled.sortedBy { it.date }, sampled)
        // Roughly every 29/8 ≈ 3.6 days.
        val gaps = sampled.zipWithNext { a, b -> b.date.toEpochDays() - a.date.toEpochDays() }
        assertTrue(gaps.all { it in 3..4 }, "gaps $gaps")
    }

    @Test
    fun fewPhotoDaysAreAllKept() {
        val day = LocalDate(2026, 1, 1)
        val photos = listOf(
            photo("a", day, 1), photo("b", day, 2),
            photo("c", day.plus(5, DateTimeUnit.DAY), 3),
            photo("d", day.minus(1, DateTimeUnit.DAY), 4),
        )
        assertEquals(listOf("d", "b", "c"), samplePhotos(photos).map { it.id })
    }

    @Test
    fun fileNameIsSafe() {
        val p = joined(title = "Read 20 pages / day!")
        val data = assertNotNull(app.store.current.journeyCardData(p.id, clock.today()))
        assertEquals("challengor-Read-20-pages--day-journey.png", data.fileName())
    }
}
