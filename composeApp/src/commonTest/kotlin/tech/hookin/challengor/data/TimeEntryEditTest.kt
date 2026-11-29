package tech.hookin.challengor.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.completionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Editing and adding time entries from the tracker, and timing tasks that aren't timed. */
class TimeEntryEditTest {
    private val clock = FakeClock(LocalDate(2026, 1, 1))
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val bob = assertNotNull(container.auth.register("Bob", "bob@example.com", "secret1"))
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
                        TaskDraft("Journal", measured = true, timed = true, target = "10"),
                        TaskDraft("Read", measured = true, timed = true, target = "20"),
                        TaskDraft("Stretch"),
                        TaskDraft("Pages", measured = true, target = "5", unit = "pages"),
                    ),
                ),
            ),
            anna.id,
        ),
    )
    private val participation = assertNotNull(state.activeParticipation(challenge.id, anna.id))
    private fun task(title: String) = state.tasksOf(challenge.id).single { it.title == title }
    private val journal = task("Journal")
    private val read = task("Read")
    private val stretch = task("Stretch")
    private val pages = task("Pages")

    private val otherChallenge = assertNotNull(
        repo.create(
            ChallengeDraft(title = "Run", topicsInput = "sport", timing = Timing.Relative(10), tasks = mapOf(null to listOf(TaskDraft("Run")))),
            bob.id,
        ),
    )

    private fun minutes(n: Long) = n * 60_000L
    private val dayStart = clock.today().toEpochDays() * 86_400_000L

    init {
        // It's 10:00 on the first day.
        clock.advanceMillis(minutes(600))
    }

    private fun amountOf(taskId: String, date: LocalDate = clock.today()) =
        state.completions.find { it.id == completionId(participation.id, taskId, date) }?.amount

    @Test
    fun manualEntryAddsItsMinutes() {
        val entry = assertNotNull(
            repo.addManualEntry(anna.id, participation.id, journal.id, clock.today(), dayStart + minutes(60), minutes(25)),
        )
        assertTrue(entry.manual)
        assertEquals(dayStart + minutes(60), entry.startedAt)
        assertEquals(25, amountOf(journal.id))

        repo.addManualEntry(anna.id, participation.id, journal.id, clock.today(), dayStart + minutes(120), minutes(10))
        assertEquals(35, amountOf(journal.id))
    }

    @Test
    fun manualEntryIsValidated() {
        val today = clock.today()
        // Not negative or empty, not ending in the future.
        assertNull(repo.addManualEntry(anna.id, participation.id, journal.id, today, dayStart, -1))
        assertNull(repo.addManualEntry(anna.id, participation.id, journal.id, today, dayStart, 0))
        assertNull(repo.addManualEntry(anna.id, participation.id, journal.id, today, dayStart + minutes(590), minutes(30)))
        // Only for your own participation and a task of its challenge.
        assertNull(repo.addManualEntry(bob.id, participation.id, journal.id, today, dayStart, minutes(5)))
        val run = state.tasksOf(otherChallenge.id).single()
        assertNull(repo.addManualEntry(anna.id, participation.id, run.id, today, dayStart, minutes(5)))
        // Not before joining.
        assertNull(repo.addManualEntry(anna.id, participation.id, journal.id, today.minus(1, DateTimeUnit.DAY), dayStart, minutes(5)))
        assertTrue(state.timeEntries.isEmpty())
    }

    @Test
    fun updatingAnEntryRecomputesTheOldAndTheNewTask() {
        val entry = assertNotNull(
            repo.addManualEntry(anna.id, participation.id, journal.id, clock.today(), dayStart + minutes(60), minutes(25)),
        )
        repo.addManualEntry(anna.id, participation.id, read.id, clock.today(), dayStart + minutes(200), minutes(5))
        assertEquals(25, amountOf(journal.id))
        assertEquals(5, amountOf(read.id))

        val updated = assertNotNull(
            repo.updateTimeEntry(anna.id, entry.id, startedAt = dayStart + minutes(90), durationMillis = minutes(40), taskTemplateId = read.id),
        )
        assertEquals(read.id, updated.taskTemplateId)
        assertEquals(dayStart + minutes(90), updated.startedAt)
        assertEquals(0, amountOf(journal.id))
        assertEquals(45, amountOf(read.id))
    }

    @Test
    fun updatingTheTimesOnlyRecomputesTheSameTask() {
        val entry = assertNotNull(
            repo.addManualEntry(anna.id, participation.id, journal.id, clock.today(), dayStart + minutes(60), minutes(25)),
        )
        assertNotNull(repo.updateTimeEntry(anna.id, entry.id, dayStart + minutes(60), minutes(12)))
        assertEquals(12, amountOf(journal.id))
        assertEquals(1, state.timeEntries.size)
    }

    @Test
    fun updatingIsValidated() {
        val entry = assertNotNull(
            repo.addManualEntry(anna.id, participation.id, journal.id, clock.today(), dayStart + minutes(60), minutes(25)),
        )
        assertNull(repo.updateTimeEntry(anna.id, entry.id, dayStart, -minutes(1)))
        assertNull(repo.updateTimeEntry(anna.id, entry.id, dayStart + minutes(590), minutes(20)), "ends in the future")
        assertNull(repo.updateTimeEntry(bob.id, entry.id, dayStart, minutes(5)), "someone else's entry")
        val run = state.tasksOf(otherChallenge.id).single()
        assertNull(repo.updateTimeEntry(anna.id, entry.id, dayStart, minutes(5), taskTemplateId = run.id))
        assertNull(repo.updateTimeEntry(anna.id, entry.id, dayStart, minutes(5), date = clock.today().minus(1, DateTimeUnit.DAY)))
        assertEquals(25, amountOf(journal.id))
        assertEquals(entry, state.timeEntries.single())
    }

    @Test
    fun movingAnEntryToAnotherDayRecomputesBothDays() {
        clock.advanceDays(1)
        val yesterday = clock.today().minus(1, DateTimeUnit.DAY)
        val entry = assertNotNull(
            repo.addManualEntry(anna.id, participation.id, journal.id, clock.today(), dayStart + minutes(60), minutes(15)),
        )
        assertNotNull(repo.updateTimeEntry(anna.id, entry.id, dayStart + minutes(60), minutes(15), date = yesterday))
        assertEquals(0, amountOf(journal.id))
        assertEquals(15, amountOf(journal.id, yesterday))
    }

    @Test
    fun timingAnUntimedTaskRecordsTimeWithoutAnAmount() {
        assertTrue(repo.startTimer(participation.id, stretch.id, clock.today()))
        clock.advanceMillis(minutes(7))
        val entry = assertNotNull(repo.stopTimer(anna.id))
        assertEquals(stretch.id, entry.taskTemplateId)
        assertTrue(entry.durationMillis >= minutes(7))
        // No completion is written: the task stays unticked and has no amount.
        assertNull(state.completions.find { it.id == completionId(participation.id, stretch.id, clock.today()) })
        assertEquals(1, state.timeEntriesOf(participation.id, stretch.id, clock.today()).size)
    }

    @Test
    fun timingKeepsTheTickAndAmountOfUntimedTasks() {
        repo.setTaskDone(participation.id, stretch.id, clock.today(), true)
        repo.logAmount(participation.id, pages.id, clock.today(), 3)
        repo.addManualEntry(anna.id, participation.id, stretch.id, clock.today(), dayStart, minutes(30))
        repo.addManualEntry(anna.id, participation.id, pages.id, clock.today(), dayStart, minutes(30))
        val entry = state.timeEntries.first { it.taskTemplateId == pages.id }
        assertTrue(repo.deleteTimeEntry(entry.id))

        val ticked = state.completions.single { it.id == completionId(participation.id, stretch.id, clock.today()) }
        assertTrue(ticked.done)
        assertEquals(3, amountOf(pages.id))
    }

    @Test
    fun timerOnlyStartsForTasksOfTheChallenge() {
        val run = state.tasksOf(otherChallenge.id).single()
        assertFalse(repo.startTimer(participation.id, run.id, clock.today()))
        assertFalse(repo.startTimer(participation.id, "missing", clock.today()))
        assertNull(state.runningTimerOf(anna.id))
    }
}
