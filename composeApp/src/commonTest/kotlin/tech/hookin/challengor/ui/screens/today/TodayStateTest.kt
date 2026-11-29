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
    fun personalTasksShowInTheEverydayGroupOnly() {
        assertNull(stateOn(clock.today()).personal, "nothing until the first task")
        val read = assertNotNull(container.personalTasks.addTask(anna.id, "Read"))

        val state = stateOn(clock.today())
        val everyday = assertNotNull(state.personal)
        assertEquals(listOf(read.id), everyday.tasks.map { it.task.id })
        assertEquals(listOf(challenge.id), state.active.map { it.challenge.id }, "not listed as a challenge")
        assertEquals(listOf(read.id), state.personalTasks.map { it.id })
        assertEquals(2, state.tasksTotal)

        assertTrue(container.challenges.setTaskDone(everyday.participation.id, read.id, clock.today(), true))
        assertTrue(assertNotNull(stateOn(clock.today()).personal).allDone)
        assertEquals(1, stateOn(clock.today()).tasksDone)
        assertTrue(stateOn(jan1).personal?.tasks.isNullOrEmpty(), "added today, so not on earlier days")

        // Hidden everywhere challenges are listed.
        val state2 = container.store.current
        val personalId = everyday.challenge.id
        assertTrue(state2.searchChallenges("", null, ChallengeSort.NEWEST).none { it.id == personalId })
        assertTrue(state2.latestParticipationsOf(anna.id).none { it.challengeId == personalId })
        assertTrue(state2.createdBy(anna.id, anna.id).none { it.id == personalId })
        assertNull(container.transfer.exportChallenge(personalId))
        assertEquals(1, state2.badgeFactsOf(anna.id, clock.today()).joined)
    }

    @Test
    fun personalTasksWithoutChallengesStillShow() {
        container.challenges.leave(challenge.id, anna.id)
        assertTrue(stateOn(clock.today()).isEmpty)
        assertNotNull(container.personalTasks.addTask(anna.id, "Stretch"))
        val state = stateOn(clock.today())
        assertFalse(state.isEmpty)
        assertEquals(1, assertNotNull(state.personal).tasks.size)
    }

    @Test
    fun timesPerWeekDisappearsAfterItsQuotaAndComesBackOnMonday() {
        val monday = LocalDate(2026, 1, 5)
        clock.date = monday
        val gym = assertNotNull(container.personalTasks.addTask(anna.id, "Gym", Recurrence.TimesPerWeek(2)))
        val participationId = assertNotNull(stateOn(monday).personal).participation.id
        fun gymOn(date: LocalDate) = stateOn(date).personal?.tasks?.find { it.task.id == gym.id }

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
    fun removedPersonalTaskStaysOnEarlierDays() {
        val read = assertNotNull(container.personalTasks.addTask(anna.id, "Read"))
        val participationId = assertNotNull(stateOn(clock.today()).personal).participation.id
        val addedOn = clock.today()
        assertTrue(container.challenges.setTaskDone(participationId, read.id, addedOn, true))
        clock.advanceDays(1)
        assertTrue(container.personalTasks.deleteTask(anna.id, read.id))

        assertTrue(stateOn(clock.today()).personal?.tasks.isNullOrEmpty())
        assertTrue(stateOn(clock.today()).personalTasks.isEmpty())
        assertEquals(listOf(read.id), stateOn(addedOn).personal?.tasks?.map { it.task.id })
        assertEquals(StreakDay.DONE, stateOn(clock.today()).streak.days[addedOn], "the everyday task counts for the streak")
    }

    @Test
    fun deletedChallengeDisappears() {
        assertTrue(container.challenges.delete(challenge.id, anna.id))
        val state = stateOn(clock.today())
        assertTrue(state.active.isEmpty())
        assertTrue(state.isEmpty, "a deleted challenge doesn't count as taking part")
    }
}
