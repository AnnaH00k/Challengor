package tech.hookin.challengor.ui.screens.today

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.data.ChallengeSort
import tech.hookin.challengor.data.badgeFactsOf
import tech.hookin.challengor.data.createdBy
import tech.hookin.challengor.data.latestParticipationsOf
import tech.hookin.challengor.data.searchChallenges
import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.PeriodProgress
import tech.hookin.challengor.domain.RecurrencePeriod
import tech.hookin.challengor.domain.StreakDay
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.domain.RecurrenceDraft
import tech.hookin.challengor.domain.RepeatKind
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.ui.components.label
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TodayStateTest {
    private val jan1 = LocalDate(2026, 1, 1) // a Thursday
    private val clock = FakeClock(jan1)
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val challenge = assertNotNull(
        container.challenges.create(
            ChallengeDraft(title = "Run", topicsInput = "Sport", timing = Timing.Relative(5), tasks = mapOf(null to listOf(TaskDraft("Run")))),
            anna.id,
        ),
    )

    init {
        clock.date = LocalDate(2026, 1, 3)
    }

    private fun stateOn(date: LocalDate) =
        container.store.current.todayUiState(anna.id, clock.today(), date)

    @Test
    fun pastDayIsShownAndCanBeCaughtUp() {
        val day = assertNotNull(stateOn(jan1).active.singleOrNull())
        assertEquals(jan1, day.date)
        assertTrue(day.editable)
        assertTrue(container.challenges.setTaskDone(day.participation.id, day.tasks.single().task.id, jan1, true))
        assertTrue(stateOn(jan1).active.single().allDone)
        assertFalse(stateOn(clock.today()).active.single().allDone, "only the past day was ticked")
    }

    @Test
    fun finishedChecklistsMoveToTheDoneSection() {
        assertNotNull(
            container.challenges.create(
                ChallengeDraft(title = "Read", topicsInput = "Mind", timing = Timing.Relative(5), tasks = mapOf(null to listOf(TaskDraft("Read")))),
                anna.id,
            ),
        )
        val day = clock.today()
        val start = stateOn(day)
        assertEquals(2, start.open.size)
        assertTrue(start.finished.isEmpty())
        assertFalse(start.allDayDone)

        val run = start.active.single { it.challenge.id == challenge.id }
        assertTrue(container.challenges.setTaskDone(run.participation.id, run.tasks.single().task.id, day, true))
        val half = stateOn(day)
        assertEquals(listOf(challenge.id), half.finished.map { it.challenge.id })
        assertEquals(1, half.open.size)
        assertFalse(half.allDayDone)

        val read = half.open.single()
        assertTrue(container.challenges.setTaskDone(read.participation.id, read.tasks.single().task.id, day, true))
        val done = stateOn(day)
        assertTrue(done.open.isEmpty())
        assertEquals(2, done.finished.size)
        assertTrue(done.allDayDone)
    }

    @Test
    fun anotherTreatIsAlwaysDifferent() {
        val first = tech.hookin.challengor.data.randomTreat()
        repeat(50) { assertTrue(tech.hookin.challengor.data.randomTreat(except = first) != first) }
    }

    @Test
    fun futureDayIsShownReadOnly() {
        val day = assertNotNull(stateOn(LocalDate(2026, 1, 5)).active.singleOrNull())
        assertEquals(challenge.id, day.challenge.id)
        assertFalse(day.editable)
    }

    @Test
    fun dayOutsideTheWindowIsEmpty() {
        val state = stateOn(LocalDate(2026, 1, 6))
        assertTrue(state.active.isEmpty())
        assertFalse(state.isEmpty, "still taking part in a challenge")
    }


    @Test
    fun startingSoonOnlyShowsOnToday() {
        val later = assertNotNull(
            container.challenges.create(
                ChallengeDraft(
                    title = "Later",
                    topicsInput = "Sport",
                    timing = Timing.Fixed(LocalDate(2026, 1, 10), LocalDate(2026, 1, 12)),
                    tasks = mapOf(null to listOf(TaskDraft("Go"))),
                ),
                anna.id,
            ),
        )
        assertEquals(listOf(later.id), stateOn(clock.today()).upcoming.map { it.challenge.id })
        assertTrue(stateOn(jan1).upcoming.isEmpty())
    }

    @Test
    fun ownChallengeIsMarkedOwnOthersAreNot() {
        assertTrue(stateOn(clock.today()).active.single().isOwn)

        val ben = assertNotNull(container.auth.register("Ben", "ben@example.com", "secret1"))
        assertNotNull(container.challenges.join(challenge.id, ben.id))
        val bens = container.store.current.todayUiState(ben.id, clock.today(), clock.today())
        assertFalse(bens.active.single().isOwn)
    }

    @Test
    fun leftChallengeDisappears() {
        container.challenges.leave(challenge.id, anna.id)
        val state = stateOn(clock.today())
        assertTrue(state.active.isEmpty())
        assertTrue(state.isEmpty)
    }

    @Test
    fun leftoverEverydayTasksAreNotOnToday() {
        // Only an old personal challenge (before schema 6) could still have them.
        assertNotNull(container.personalTasks.addTask(anna.id, "Read"))
        val state = stateOn(clock.today())
        assertEquals(listOf(challenge.id), state.active.map { it.challenge.id }, "not listed as a challenge")
        assertEquals(1, state.tasksTotal, "nor counted")

        container.challenges.leave(challenge.id, anna.id)
        assertTrue(stateOn(clock.today()).isEmpty, "everyday tasks don't count as taking part")
    }

    @Test
    fun timesPerWeekDisappearsAfterItsQuotaAndComesBackOnMonday() {
        val monday = LocalDate(2026, 1, 5)
        clock.date = monday
        val gymChallenge = assertNotNull(
            container.challenges.create(
                ChallengeDraft(
                    title = "Gym",
                    topicsInput = "Sport",
                    timing = Timing.Relative(30),
                    tasks = mapOf(null to listOf(TaskDraft("Gym", repeat = RecurrenceDraft(RepeatKind.TIMES_PER_WEEK, count = "2")))),
                ),
                anna.id,
            ),
        )
        fun gymOn(date: LocalDate) = stateOn(date).active.find { it.challenge.id == gymChallenge.id }?.tasks?.singleOrNull()
        val participationId = assertNotNull(stateOn(monday).active.find { it.challenge.id == gymChallenge.id }).participation.id
        val gym = assertNotNull(gymOn(monday)).task

        assertEquals("0/2 this week", assertNotNull(gymOn(monday)).period?.label())
        assertTrue(container.challenges.setTaskDone(participationId, gym.id, monday, true))
        clock.advanceDays(1)
        val tuesday = clock.today()
        assertTrue(container.challenges.setTaskDone(participationId, gym.id, tuesday, true))

        val ticked = assertNotNull(gymOn(tuesday), "still shown on the day it was done")
        assertTrue(ticked.isComplete)
        assertEquals(PeriodProgress(RecurrencePeriod.WEEK, DateWindow(monday, LocalDate(2026, 1, 11)), 2, 2), ticked.period)
        clock.advanceDays(1)
        assertNull(gymOn(clock.today()), "quota reached on Wednesday")
        assertNull(gymOn(LocalDate(2026, 1, 11)), "and for the rest of the week")
        clock.date = LocalDate(2026, 1, 12)
        assertEquals("0/2 this week", assertNotNull(gymOn(clock.today()), "back next Monday").period?.label())
    }

    @Test
    fun deletedChallengeDisappears() {
        assertTrue(container.challenges.delete(challenge.id, anna.id))
        val state = stateOn(clock.today())
        assertTrue(state.active.isEmpty())
        assertTrue(state.isEmpty, "a deleted challenge doesn't count as taking part")
    }
}
