package tech.hookin.challengor.data

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.MAX_TIMED_TARGET_MINUTES
import tech.hookin.challengor.domain.ONGOING_END
import tech.hookin.challengor.domain.TIME_UNIT
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.Timing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A user's own everyday tasks, kept in one hidden personal challenge. */
class PersonalTaskRepositoryTest {
    private val clock = FakeClock(LocalDate(2026, 3, 10))
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val bob = assertNotNull(container.auth.register("Bob", "bob@example.com", "secret1"))
    private val repo = container.personalTasks
    private val state get() = container.store.current

    @Test
    fun firstTaskCreatesTheHiddenChallengeAndLaterTasksReuseIt() {
        assertNull(state.personalChallengeOf(anna.id))

        val read = assertNotNull(repo.addTask(anna.id, "  Read  "))
        val walk = assertNotNull(repo.addTask(anna.id, "Walk"))

        val challenge = assertNotNull(state.personalChallengeOf(anna.id))
        assertTrue(challenge.personal)
        assertEquals(PersonalTaskRepository.PERSONAL_TITLE, challenge.title)
        assertEquals(Timing.Ongoing(clock.today()), challenge.timing)
        assertEquals(1, state.challenges.count { it.personal && it.creatorId == anna.id })
        val participation = assertNotNull(state.personalParticipationOf(anna.id))
        assertEquals(ONGOING_END, participation.endDate)

        assertEquals("Read", read.title, "the title is trimmed")
        assertEquals(listOf(0, 1), listOf(read.position, walk.position))
        assertEquals(clock.today(), read.activeFrom)
        assertEquals(listOf("Read", "Walk"), repo.tasksOf(anna.id).map { it.title })
        // The hidden challenge never shows among the challenges a user created.
        assertTrue(state.createdBy(anna.id, anna.id).none { it.personal })
    }

    @Test
    fun invalidInputAddsNothingNotEvenTheChallenge() {
        assertNull(repo.addTask(anna.id, "   "))
        assertNull(repo.addTask(anna.id, "Read", recurrence = Recurrence.Weekdays(emptySet())))
        assertNull(repo.addTask(anna.id, "Read", measure = TaskMeasure.Amount(0, "pages")))
        assertNull(repo.addTask(anna.id, "Read", measure = TaskMeasure.Amount(20, "  ")))
        assertNull(repo.addTask("nobody", "Read"))

        assertNull(state.personalChallengeOf(anna.id))
        assertTrue(state.tasks.isEmpty())
    }

    @Test
    fun timeMeasureMustFitIntoOneDay() {
        assertNull(repo.addTask(anna.id, "Nothing", measure = TaskMeasure.Time(0)))
        assertNull(repo.addTask(anna.id, "Too long", measure = TaskMeasure.Time(MAX_TIMED_TARGET_MINUTES + 1)))

        val allDay = assertNotNull(repo.addTask(anna.id, "All day", measure = TaskMeasure.Time(MAX_TIMED_TARGET_MINUTES)))
        assertTrue(allDay.timed)
        assertEquals(MAX_TIMED_TARGET_MINUTES, allDay.target)
        assertEquals(TIME_UNIT, allDay.unit)
    }

    @Test
    fun everyDayIsStoredAsNoRuleAndAmountsKeepATrimmedUnit() {
        val daily = assertNotNull(repo.addTask(anna.id, "Stretch", recurrence = Recurrence.Daily))
        assertNull(daily.recurrence)

        val weekdays = Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.THURSDAY))
        val pages = assertNotNull(repo.addTask(anna.id, "Read", weekdays, TaskMeasure.Amount(20, " pages ")))
        assertEquals(weekdays, pages.recurrence)
        assertEquals(20, pages.target)
        assertEquals("pages", pages.unit)
        assertFalse(pages.timed)
    }

    @Test
    fun editingChangesTheTaskAndClearsAnOldMeasure() {
        val task = assertNotNull(repo.addTask(anna.id, "Read", measure = TaskMeasure.Time(30)))

        assertTrue(repo.editTask(anna.id, task.id, " Read a book ", Recurrence.TimesPerWeek(3), TaskMeasure.None))

        val edited = state.tasks.single { it.id == task.id }
        assertEquals("Read a book", edited.title)
        assertEquals(Recurrence.TimesPerWeek(3), edited.recurrence)
        assertNull(edited.target)
        assertNull(edited.unit)
        assertFalse(edited.timed)
        assertEquals(task.activeFrom, edited.activeFrom, "the start day is kept")
    }

    @Test
    fun othersCannotEditOrDeleteYourTasksAndInvalidEditsChangeNothing() {
        val task = assertNotNull(repo.addTask(anna.id, "Read"))
        repo.addTask(bob.id, "Run")

        assertFalse(repo.editTask(bob.id, task.id, "Hacked", null))
        assertFalse(repo.deleteTask(bob.id, task.id))
        assertFalse(repo.editTask(anna.id, task.id, "", null))
        assertFalse(repo.editTask(anna.id, task.id, "Read", Recurrence.EveryNDays(0, clock.today())))
        assertFalse(repo.editTask(anna.id, "missing", "Read", null))

        assertEquals(task, state.tasks.single { it.id == task.id })
    }

    @Test
    fun aTaskAddedTodayIsRemovedCompletely() {
        val task = assertNotNull(repo.addTask(anna.id, "Read"))

        assertTrue(repo.deleteTask(anna.id, task.id))

        assertTrue(state.tasks.single { it.id == task.id }.deleted)
        assertTrue(repo.tasksOf(anna.id).isEmpty())
        assertFalse(repo.deleteTask(anna.id, task.id), "a deleted task can't be deleted again")
    }

    @Test
    fun anOlderTaskEndsYesterdaySoEarlierDaysKeepIt() {
        val task = assertNotNull(repo.addTask(anna.id, "Read"))
        clock.advanceDays(5)

        assertTrue(repo.deleteTask(anna.id, task.id))

        val ended = state.tasks.single { it.id == task.id }
        assertFalse(ended.deleted)
        assertEquals(LocalDate(2026, 3, 14), ended.activeUntil)
        assertTrue(repo.tasksOf(anna.id).isEmpty())
    }

    @Test
    fun ensuringThePersonalChallengeTwiceCreatesItOnce() {
        val (first, firstRun) = repo.ensurePersonalChallenge(anna.id)
        val (second, secondRun) = repo.ensurePersonalChallenge(anna.id)

        assertEquals(first.id, second.id)
        assertEquals(firstRun.id, secondRun.id)
        assertEquals(1, state.challenges.count { it.personal })
        assertEquals(1, state.participations.count { it.challengeId == first.id })
        assertNull(state.personalChallengeOf(bob.id), "each user has their own")
    }
}
