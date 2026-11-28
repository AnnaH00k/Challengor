package tech.hookin.challengor.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TIME_UNIT
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.completionId
import tech.hookin.challengor.ui.screens.today.todayUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TimerTest {
    private val clock = FakeClock()
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val repo = container.challenges
    private val state get() = container.store.current

    private val challenge = assertNotNull(
        repo.create(
            ChallengeDraft(
                title = "Write daily",
                topicsInput = "writing",
                timing = Timing.Relative(10),
                tasks = mapOf(
                    null to listOf(
                        TaskDraft("Journal", measured = true, timed = true, target = "10", unit = "ignored"),
                        TaskDraft("Read", measured = true, timed = true, target = "20"),
                    ),
                ),
            ),
            anna.id,
        ),
    )
    private val participation = assertNotNull(state.activeParticipation(challenge.id, anna.id))
    private val journal = state.tasksOf(challenge.id).single { it.title == "Journal" }
    private val read = state.tasksOf(challenge.id).single { it.title == "Read" }
    private val today = clock.today()

    private fun minutes(n: Long) = n * 60_000L
    private fun amountOf(taskId: String) =
        state.completions.find { it.id == completionId(participation.id, taskId, today) }?.amount

    @Test
    fun timedTaskIsSavedInMinutes() {
        assertTrue(journal.timed)
        assertEquals(10, journal.target)
        assertEquals(TIME_UNIT, journal.unit)
    }

    @Test
    fun startAndStopCreatesAnEntryAndLogsTheMinutes() {
        assertTrue(repo.startTimer(participation.id, journal.id, today))
        assertNotNull(state.runningTimerOf(anna.id))
        clock.advanceMillis(minutes(5))
        val entry = assertNotNull(repo.stopTimer(anna.id))

        assertNull(state.runningTimerOf(anna.id))
        assertEquals(journal.id, entry.taskTemplateId)
        assertTrue(entry.durationMillis >= minutes(5))
        assertEquals(5, amountOf(journal.id))
    }

    @Test
    fun segmentsAddUpBeforeRoundingDown() {
        repeat(6) {
            repo.startTimer(participation.id, journal.id, today)
            clock.advanceMillis(30_000)
            repo.stopTimer(anna.id)
        }
        assertEquals(6, state.timeEntriesOf(participation.id, journal.id, today).size)
        assertEquals(3, amountOf(journal.id))
    }

    @Test
    fun reachingTheTargetCompletesTheTask() {
        repo.startTimer(participation.id, journal.id, today)
        clock.advanceMillis(minutes(4))
        repo.stopTimer(anna.id)
        repo.startTimer(participation.id, journal.id, today)
        clock.advanceMillis(minutes(6))
        repo.stopTimer(anna.id)

        val task = state.todayUiState(anna.id, today, today).active.single().tasks.single { it.task.id == journal.id }
        assertEquals(2, task.entries.size)
        assertTrue(task.isComplete)
    }

    @Test
    fun startingAnotherTimerStopsTheRunningOne() {
        repo.startTimer(participation.id, journal.id, today)
        clock.advanceMillis(minutes(2))
        repo.startTimer(participation.id, read.id, today)

        assertEquals(read.id, state.runningTimerOf(anna.id)?.taskTemplateId)
        assertEquals(2, amountOf(journal.id))
        assertEquals(1, state.runningTimers.size)
    }

    @Test
    fun runningTimerShowsOnItsTask() {
        repo.startTimer(participation.id, journal.id, today)
        val tasks = state.todayUiState(anna.id, today, today).active.single().tasks
        assertNotNull(tasks.single { it.task.id == journal.id }.runningSince)
        assertNull(tasks.single { it.task.id == read.id }.runningSince)
    }

    @Test
    fun manualMinutesAndDeletingRecalculate() {
        assertTrue(repo.addManualMinutes(participation.id, journal.id, today, 7))
        repo.startTimer(participation.id, journal.id, today)
        clock.advanceMillis(minutes(3))
        val timed = assertNotNull(repo.stopTimer(anna.id))
        assertEquals(10, amountOf(journal.id))

        assertTrue(repo.deleteTimeEntry(timed.id))
        assertEquals(7, amountOf(journal.id))
        assertEquals(1, state.timeEntriesOf(participation.id, journal.id, today).size)
        assertFalse(repo.addManualMinutes(participation.id, journal.id, today, 0))
    }

    @Test
    fun noTimerOnFutureDays() {
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        assertFalse(repo.startTimer(participation.id, journal.id, tomorrow))
        assertFalse(repo.addManualMinutes(participation.id, journal.id, tomorrow, 5))
        assertNull(state.runningTimerOf(anna.id))
    }

    @Test
    fun timerPastMidnightCountsForTheDayItStarted() {
        repo.startTimer(participation.id, journal.id, today)
        clock.advanceDays(1)
        repo.stopTimer(anna.id)
        assertEquals(today, state.timeEntries.single().date)
    }

    @Test
    fun editingKeepsTheTimedFlag() {
        val draft = ChallengeDraft.from(state.challenge(challenge.id)!!, state.tasks)
        assertTrue(draft.tasks.getValue(null).first().isTimed)
        assertNotNull(repo.update(challenge.id, draft, anna.id))
        assertTrue(state.tasksOf(challenge.id).single { it.id == journal.id }.timed)
    }
}
