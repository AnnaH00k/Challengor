package tech.hookin.challengor.ui.screens.today.tracker

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.PersonalTaskRepository
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.personalParticipationOf
import tech.hookin.challengor.data.personalTasksOf
import tech.hookin.challengor.data.runningTimerOf
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Timing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackerStateTest {
    private val clock = FakeClock(LocalDate(2026, 1, 1))
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val state get() = container.store.current
    private val challenge = assertNotNull(
        container.challenges.create(
            ChallengeDraft(
                title = "Write daily",
                topicsInput = "writing",
                timing = Timing.Relative(10),
                tasks = mapOf(null to listOf(TaskDraft("Journal", measured = true, timed = true, target = "10"), TaskDraft("Stretch"))),
            ),
            anna.id,
        ),
    )
    private val participation = assertNotNull(state.activeParticipation(challenge.id, anna.id))

    private fun tracker() = state.trackerUiState(anna.id, clock.today())

    @Test
    fun freeTextCreatesAnEverydayTaskAndStartsIt() {
        clock.advanceMillis(3_600_000)
        val task = assertNotNull(container.startTrackingByTitle(anna.id, "  Tax return "))

        val created = state.personalTasksOf(anna.id, clock.today()).single()
        assertEquals("Tax return", created.title)
        assertNull(created.recurrence)
        assertNull(created.target)
        assertFalse(created.timed)
        assertEquals(created.id, task.taskId)
        assertTrue(task.personal)
        assertEquals(PersonalTaskRepository.PERSONAL_TITLE, task.challengeTitle)

        val running = assertNotNull(state.runningTimerOf(anna.id))
        assertEquals(state.personalParticipationOf(anna.id)?.id, running.participationId)
        assertEquals(created.id, running.taskTemplateId)
        assertEquals(task, tracker().running?.task)
    }

    @Test
    fun freeTextMatchingATaskStartsThatTask() {
        val task = assertNotNull(container.startTrackingByTitle(anna.id, "journal"))
        assertEquals(participation.id, task.participationId)
        assertEquals("Journal", task.title)
        assertTrue(state.personalTasksOf(anna.id, clock.today()).isEmpty(), "no everyday task added")
        assertNull(container.startTrackingByTitle(anna.id, "   "))
    }

    @Test
    fun pickerOffersTodaysTasksThenEverydayTasks() {
        container.personalTasks.addTask(anna.id, "Water plants")
        val tasks = tracker().tasks
        assertEquals(listOf("Journal", "Stretch", "Water plants"), tasks.map { it.title })
        assertEquals(listOf(false, false, true), tasks.map { it.personal })
        assertEquals(listOf(true, false, false), tasks.map { it.timed })
        // Colours follow the statistics' order: challenges by when they were joined.
        assertEquals(0, tasks.first().colorIndex)
        assertEquals(1, tasks.last().colorIndex)
        assertEquals(listOf("Journal"), tracker().suggestionsFor("jour").map { it.title })
        assertEquals("Stretch", tracker().exactMatch(" stretch")?.title)
    }

    @Test
    fun entriesAreListedByDayWithTheWeekTotal() {
        val dayStart = clock.today().toEpochDays() * 86_400_000L
        val minute = 60_000L
        clock.advanceMillis(600 * minute)
        val journal = tracker().tasks.first()
        container.challenges.addManualEntry(anna.id, participation.id, journal.taskId, clock.today(), dayStart + 60 * minute, 30 * minute)
        clock.advanceDays(1)
        container.challenges.addManualEntry(anna.id, participation.id, journal.taskId, clock.today(), dayStart + 1500 * minute, 15 * minute)

        val ui = tracker()
        assertEquals(listOf(clock.today(), LocalDate(2026, 1, 1)), ui.days.map { it.date })
        assertEquals(listOf(15 * minute, 30 * minute), ui.days.map { it.totalMillis })
        assertEquals(45 * minute, ui.weekSavedMillis)
        assertTrue(ui.days.all { day -> day.items.all { it.editable && it.canContinue } })
    }

    @Test
    fun parsesTypedTimes() {
        assertEquals(LocalTime(9, 5), parseClockTime("9:05"))
        assertEquals(LocalTime(9, 5), parseClockTime("905"))
        assertEquals(LocalTime(17, 0), parseClockTime("17"))
        assertNull(parseClockTime("25:00"))
        assertNull(parseClockTime("9:5x"))
        assertEquals(90 * 60_000L, parseDurationText("1:30"))
        assertEquals(90 * 60_000L, parseDurationText("90"))
        assertNull(parseDurationText("1:75"))
        assertEquals("1:05", durationText(65 * 60_000L))
        assertEquals("01:04:12", formatHms((3600 + 4 * 60 + 12) * 1000L))
    }

    @Test
    fun anEndBeforeTheStartIsOnTheNextDay() {
        val day = LocalDate(2026, 1, 1)
        val (start, length) = entryTimes(day, LocalTime(23, 30), LocalTime(0, 15), TimeZone.UTC)
        assertEquals(epochMillisAt(day, LocalTime(23, 30), TimeZone.UTC), start)
        assertEquals(45 * 60_000L, length)
    }
}
