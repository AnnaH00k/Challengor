package tech.hookin.challengor.data

import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.RunningTimer
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.completionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Change times that a later sync relies on: accounts, timers and day results. */
class SyncStampsTest {
    private val clock = FakeClock()
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val repo = container.challenges
    private val state get() = container.store.current
    private val today = clock.today()

    private val challenge = assertNotNull(
        repo.create(
            ChallengeDraft(
                title = "Write daily",
                topicsInput = "writing",
                timing = Timing.Relative(10),
                tasks = mapOf(null to listOf(TaskDraft("Journal", measured = true, timed = true, target = "10"), TaskDraft("Read"))),
            ),
            anna.id,
        ),
    )
    private val participation = assertNotNull(state.activeParticipation(challenge.id, anna.id))
    private val journal = state.tasksOf(challenge.id).single { it.title == "Journal" }
    private val read = state.tasksOf(challenge.id).single { it.title == "Read" }

    private fun timerStamp() = state.timerUpdatedAt[anna.id]

    @Test
    fun newAccountsAndRenamesHaveAChangeTime() {
        val created = assertNotNull(state.account(anna.id)).updatedAt
        assertTrue(created > 0)
        clock.advanceMillis(1_000)
        assertTrue(container.auth.rename("Anna B"))
        val renamed = assertNotNull(state.account(anna.id))
        assertEquals("Anna B", renamed.name)
        assertTrue(renamed.updatedAt > created)
    }

    @Test
    fun startStopAndRetargetStampTheUsersTimer() {
        assertNull(timerStamp())
        assertTrue(repo.startTimer(participation.id, journal.id, today))
        val started = assertNotNull(timerStamp())

        clock.advanceMillis(60_000)
        assertTrue(repo.retargetTimer(anna.id, participation.id, read.id))
        val retargeted = assertNotNull(timerStamp())
        assertTrue(retargeted > started)

        clock.advanceMillis(60_000)
        assertNotNull(repo.stopTimer(anna.id))
        assertTrue(assertNotNull(timerStamp()) > retargeted)
        assertNull(state.runningTimerOf(anna.id))
    }

    @Test
    fun startingTheSameTimerAgainChangesNothing() {
        repo.startTimer(participation.id, journal.id, today)
        val before = state
        assertTrue(repo.startTimer(participation.id, journal.id, today))
        assertEquals(before, state)
    }

    @Test
    fun unassignedTimersAreStampedToo() {
        assertTrue(repo.startUnassignedTimer(anna.id, "Emails"))
        assertNotNull(timerStamp())
    }

    @Test
    fun timeThatDoesNotChangeTheMinutesLeavesTheDayResultAlone() {
        repo.startTimer(participation.id, journal.id, today)
        clock.advanceMillis(5 * 60_000L)
        repo.stopTimer(anna.id)
        val id = completionId(participation.id, journal.id, today)
        val before = state.completions.single { it.id == id }
        assertEquals(5, before.amount)

        // Ten more seconds: still 5 whole minutes.
        repo.startTimer(participation.id, journal.id, today)
        clock.advanceMillis(10_000)
        repo.stopTimer(anna.id)

        assertEquals(before, state.completions.single { it.id == id })
    }

    @Test
    fun timerHelperStampsOnlyUsersWhoseTimerChanged() {
        val s = LocalState(timerUpdatedAt = mapOf("ben" to 5L))
        val timer = RunningTimer(date = today, startedAt = 1, userId = "anna", description = "x")
        val started = s.withRunningTimers(listOf(timer), now = 10)
        assertEquals(mapOf("ben" to 5L, "anna" to 10L), started.timerUpdatedAt)
        assertEquals(started, started.withRunningTimers(listOf(timer), now = 20))
        assertEquals(mapOf("ben" to 5L, "anna" to 30L), started.withRunningTimers(emptyList(), now = 30).timerUpdatedAt)
    }
}
