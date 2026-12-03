package tech.hookin.challengor.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.CountedSources
import tech.hookin.challengor.model.MILLIS_PER_MINUTE
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.model.completionId
import tech.hookin.challengor.ui.screens.today.dayTasksOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A task whose participants choose their own challenges or tasks whose time counts for it. */
class CountedFromTest {
    private val clock = FakeClock(LocalDate(2026, 12, 2))
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val repo = container.challenges
    private val state get() = container.store.current
    private val today get() = clock.today()

    /** Anna's own long-term project, where she tracks her time. */
    private val business = assertNotNull(
        repo.create(
            ChallengeDraft(
                title = "Business",
                topicsInput = "work",
                timing = Timing.Ongoing(LocalDate(2026, 1, 1)),
                tasks = mapOf(null to listOf(TaskDraft("Challengor"), TaskDraft("Website"))),
                visibility = Visibility.LINK_ONLY,
                trackingOnly = true,
            ),
            anna.id,
        ),
    )
    private val businessRun = state.activeParticipation(business.id, anna.id)!!
    private val challengor = state.tasksOf(business.id).single { it.title == "Challengor" }
    private val website = state.tasksOf(business.id).single { it.title == "Website" }

    private val code = createCodeChallenge(ownSources = true)
    private val codeRun = state.activeParticipation(code.id, anna.id)!!
    private val coding = state.tasksOf(code.id).single()

    private fun createCodeChallenge(ownSources: Boolean): Challenge = assertNotNull(
        repo.create(
            ChallengeDraft(
                title = "24 days of code",
                topicsInput = "coding",
                timing = Timing.Fixed(today, today.plus(23, DateTimeUnit.DAY)),
                tasks = mapOf(null to listOf(TaskDraft("Coding", measured = true, timed = true, hours = "1", ownSources = ownSources))),
            ),
            anna.id,
        ),
    )

    private fun coding(date: LocalDate = today): TaskCompletion? =
        state.completions.find { it.id == completionId(codeRun.id, coding.id, date) }

    private fun choose(challengeIds: Set<String> = emptySet(), taskIds: Set<String> = emptySet()) =
        assertTrue(repo.setCountedFrom(codeRun.id, coding.id, CountedSources(challengeIds, taskIds)))

    @Test
    fun aTimerOnAChosenTaskFillsTheTask() {
        choose(taskIds = setOf(challengor.id))
        assertTrue(repo.startTimer(businessRun.id, challengor.id, today))
        clock.advanceMillis(20 * MILLIS_PER_MINUTE)
        assertNotNull(repo.stopTimer(anna.id))

        val result = assertNotNull(coding())
        assertEquals(20, result.amount)
        assertTrue(result.done)
        // Today shows the counted time with the task.
        val dayTask = state.dayTasksOf(state.activeParticipation(code.id, anna.id)!!, code, today, today).single()
        assertEquals(1, dayTask.entries.size)
        // Time on a task that wasn't chosen doesn't count.
        assertTrue(repo.addManualMinutes(businessRun.id, website.id, today, 15))
        assertEquals(20, coding()?.amount)
    }

    @Test
    fun aWholeChallengeCountsAllItsTasks() {
        choose(challengeIds = setOf(business.id))
        assertTrue(repo.addManualMinutes(businessRun.id, challengor.id, today, 10))
        assertTrue(repo.addManualMinutes(businessRun.id, website.id, today, 15))
        // Time tracked on the task itself counts as well.
        assertTrue(repo.addManualMinutes(codeRun.id, coding.id, today, 5))
        assertEquals(30, coding()?.amount)
    }

    @Test
    fun timeOutsideTheRunIsIgnored() {
        choose(challengeIds = setOf(business.id))
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        assertTrue(repo.addManualMinutes(businessRun.id, challengor.id, yesterday, 45))
        assertNull(coding(yesterday))
        assertNull(coding())
    }

    @Test
    fun anEntryChosenTwiceCountsOnce() {
        choose(challengeIds = setOf(business.id), taskIds = setOf(challengor.id))
        assertTrue(repo.addManualMinutes(businessRun.id, challengor.id, today, 30))
        assertEquals(30, coding()?.amount)
    }

    @Test
    fun changingTheChoiceRefillsPastDaysAndRemovingClearsThem() {
        val firstDay = today
        assertTrue(repo.addManualMinutes(businessRun.id, challengor.id, firstDay, 40))
        assertTrue(repo.addManualMinutes(codeRun.id, coding.id, firstDay, 5))
        assertEquals(5, coding(firstDay)?.amount)
        clock.advanceDays(2)

        choose(taskIds = setOf(challengor.id))
        assertEquals(45, coding(firstDay)?.amount)

        choose()
        val cleared = assertNotNull(coding(firstDay))
        // Only the time tracked on the task itself is left.
        assertEquals(5, cleared.amount)
        assertTrue(cleared.done)
        assertTrue(state.activeParticipation(code.id, anna.id)!!.countedFrom.isEmpty())
    }

    @Test
    fun removingTheOnlySourceUnticksTheDay() {
        assertTrue(repo.addManualMinutes(businessRun.id, challengor.id, today, 40))
        choose(challengeIds = setOf(business.id))
        assertEquals(40, coding()?.amount)
        choose()
        val cleared = assertNotNull(coding())
        assertEquals(0, cleared.amount)
        assertFalse(cleared.done)
    }

    @Test
    fun timeTotalsAreNotCountedTwice() {
        choose(challengeIds = setOf(business.id))
        assertTrue(repo.addManualMinutes(businessRun.id, challengor.id, today, 30))
        val entries = state.timeEntriesOfUser(anna.id)
        assertEquals(1, entries.size)
        assertEquals(30 * MILLIS_PER_MINUTE, entries.sumOf { it.durationMillis })
    }

    @Test
    fun onlyATaskThatAllowsItCanCountOwnTime() {
        val plain = createCodeChallenge(ownSources = false)
        val plainRun = state.activeParticipation(plain.id, anna.id)!!
        val task = state.tasksOf(plain.id).single()
        assertFalse(task.ownSources)
        assertFalse(repo.setCountedFrom(plainRun.id, task.id, CountedSources(challengeIds = setOf(business.id))))
        assertTrue(state.activeParticipation(plain.id, anna.id)!!.countedFrom.isEmpty())
    }

    @Test
    fun sourcesInTheSameChallengeAndUnknownIdsAreDropped() {
        choose(challengeIds = setOf(code.id, "nope"), taskIds = setOf(coding.id, challengor.id))
        assertEquals(
            CountedSources(taskIds = setOf(challengor.id)),
            state.activeParticipation(code.id, anna.id)!!.countedFrom[coding.id],
        )
    }

    @Test
    fun ownSourcesSurvivesEditingAndOnlyStaysOnTimedTasks() {
        assertTrue(coding.ownSources)
        val draft = ChallengeDraft.from(code, state.tasksOf(code.id))
        assertTrue(draft.tasks.getValue(null).single().ownSources)
        assertNotNull(repo.update(code.id, draft.copy(title = "25 days of code"), anna.id))
        assertTrue(state.tasksOf(code.id).single().ownSources)

        // A checkbox task can't count time, so the switch isn't kept.
        val checkbox = draft.tasks.getValue(null).single().copy(measured = false, timed = false)
        assertNotNull(repo.update(code.id, draft.copy(tasks = mapOf(null to listOf(checkbox))), anna.id))
        assertFalse(state.tasksOf(code.id).single().ownSources)
    }
}
