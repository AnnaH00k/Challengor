package tech.hookin.challengor.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.model.completionId
import tech.hookin.challengor.ui.screens.today.dayTasksOf
import tech.hookin.challengor.ui.screens.today.tracker.trackerTasksOn
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Tasks of one challenge used in another: the time tracked on the original counts in both. */
class LinkedTaskTest {
    private val clock = FakeClock(LocalDate(2026, 12, 2))
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val repo = container.challenges
    private val state get() = container.store.current
    private val today get() = clock.today()

    /** The long-term project the task comes from. */
    private val business = assertNotNull(
        repo.create(
            ChallengeDraft(
                title = "Business",
                topicsInput = "work",
                timing = Timing.Ongoing(LocalDate(2026, 1, 1)),
                tasks = mapOf(null to listOf(TaskDraft("Challengor"))),
                visibility = Visibility.LINK_ONLY,
                trackingOnly = true,
            ),
            anna.id,
        ),
    )
    private val original = state.tasksOf(business.id).single()
    private val businessRun = state.activeParticipation(business.id, anna.id)!!

    private fun createCodeChallenge(linked: TaskDraft): Challenge = assertNotNull(
        repo.create(
            ChallengeDraft(
                title = "24 days of code",
                topicsInput = "coding",
                timing = Timing.Fixed(today, today.plus(23, DateTimeUnit.DAY)),
                tasks = mapOf(null to listOf(TaskDraft("Puzzle"), linked)),
            ),
            anna.id,
        ),
    )

    /** Shared task with a daily goal of 1 h. */
    private fun timedLink() = TaskDraft("Challengor", measured = true, timed = true, hours = "1", linkedTaskId = original.id)

    private fun linkedTaskOf(challenge: Challenge) = state.tasksOf(challenge.id).single { it.linkedTaskId != null }

    private fun completion(challenge: Challenge, date: LocalDate = today): TaskCompletion? {
        val participation = state.activeParticipation(challenge.id, anna.id)!!
        return state.completions.find { it.id == completionId(participation.id, linkedTaskOf(challenge).id, date) }
    }

    @Test
    fun linkIsSavedAndKeptWhenEditing() {
        val code = createCodeChallenge(timedLink())
        assertEquals(original.id, linkedTaskOf(code).linkedTaskId)
        val draft = ChallengeDraft.from(code, state.tasksOf(code.id)) { "Business" }
        val linked = draft.tasks[null]!!.single { it.isLinked }
        assertEquals("Business", linked.linkedFrom)
        assertNotNull(repo.update(code.id, draft.copy(title = "25 days of code"), anna.id))
        assertEquals(original.id, linkedTaskOf(code).linkedTaskId)
    }

    @Test
    fun timeTrackedBeforeCreatingCounts() {
        assertTrue(repo.addManualMinutes(businessRun.id, original.id, today, 30))
        val code = createCodeChallenge(timedLink())
        assertEquals(30, completion(code)?.amount)
    }

    @Test
    fun timeOnTheOriginalFillsATimedGoal() {
        val code = createCodeChallenge(timedLink())
        assertTrue(repo.addManualMinutes(businessRun.id, original.id, today, 60))
        val result = assertNotNull(completion(code))
        assertEquals(60, result.amount)
        assertTrue(result.done)
    }

    @Test
    fun aCheckboxLinkIsTickedOnceTimeIsTracked() {
        val code = createCodeChallenge(TaskDraft("Challengor", linkedTaskId = original.id))
        assertNull(completion(code))
        assertTrue(repo.addManualMinutes(businessRun.id, original.id, today, 5))
        val result = assertNotNull(completion(code))
        assertTrue(result.done)
        assertNull(result.amount)
    }

    @Test
    fun timingTheLinkedTaskSavesOnTheOriginal() {
        val code = createCodeChallenge(timedLink())
        val codeRun = state.activeParticipation(code.id, anna.id)!!
        val linked = linkedTaskOf(code)
        assertTrue(repo.startTimer(codeRun.id, linked.id, today))
        val running = state.runningTimerOf(anna.id)!!
        assertEquals(original.id, running.taskTemplateId)
        assertEquals(businessRun.id, running.participationId)
        // Today shows the timer running on the linked task.
        assertNotNull(state.dayTasksOf(codeRun, code, today, today).single { it.task.id == linked.id }.runningSince)

        clock.advanceMillis(20 * 60_000L)
        val entry = assertNotNull(repo.stopTimer(anna.id))
        assertEquals(original.id, entry.taskTemplateId)
        assertEquals(20, completion(code)?.amount)
        assertEquals(1, state.dayTasksOf(codeRun, code, today, today).single { it.task.id == linked.id }.entries.size)

        assertTrue(repo.addManualMinutes(codeRun.id, linked.id, today, 10))
        assertTrue(state.timeEntries.none { it.taskTemplateId == linked.id })
        assertEquals(30, completion(code)?.amount)
    }

    @Test
    fun daysOutsideTheRunAreLeftAlone() {
        val code = createCodeChallenge(timedLink())
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        assertTrue(repo.addManualMinutes(businessRun.id, original.id, yesterday, 45))
        assertNull(completion(code, yesterday))
    }

    @Test
    fun theTrackerListsTheTaskOnce() {
        createCodeChallenge(timedLink())
        assertEquals(1, state.trackerTasksOn(anna.id, today, today).count { it.title == "Challengor" })
    }

    @Test
    fun othersGetANormalTask() {
        val code = createCodeChallenge(timedLink())
        val ben = assertNotNull(container.auth.register("Ben", "ben@example.com", "secret1"))
        val benRun = assertNotNull(repo.join(code.id, ben.id))
        val linked = linkedTaskOf(code)
        assertEquals(TrackTarget(benRun.id, linked.id), state.trackTargetOf(benRun.id, linked.id))
        assertTrue(repo.addManualMinutes(benRun.id, linked.id, today, 15))
        assertEquals(15, state.completions.find { it.id == completionId(benRun.id, linked.id, today) }?.amount)
        // Anna's original isn't touched by Ben's time.
        assertTrue(state.timeEntries.none { it.taskTemplateId == original.id })
    }

    @Test
    fun aLinkMustPointToAnotherChallengesOriginal() {
        val code = createCodeChallenge(timedLink())
        val linked = linkedTaskOf(code)
        // Linking to a linked task isn't allowed: time is only ever saved on originals.
        val other = assertNotNull(
            repo.create(
                ChallengeDraft(
                    title = "Other",
                    topicsInput = "x",
                    timing = Timing.Relative(10),
                    tasks = mapOf(null to listOf(TaskDraft("Chain", linkedTaskId = linked.id))),
                ),
                anna.id,
            ),
        )
        assertNull(state.tasksOf(other.id).single().linkedTaskId)
    }
}
