package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.CountedSources
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.model.completionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * One task filled by time from several of the creator's own challenges, chosen in the form, and
 * late joiners of a fixed-date challenge whose earlier days fill in from that time.
 */
class CountedFromFormTest {
    private val dec1 = LocalDate(2026, 12, 1)
    private val dec2 = LocalDate(2026, 12, 2)
    private val dec4 = LocalDate(2026, 12, 4)
    private val clock = FakeClock(dec4)
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val repo = container.challenges
    private val state get() = container.store.current

    private val business = assertNotNull(
        repo.create(
            ChallengeDraft(
                title = "Business",
                topicsInput = "work",
                timing = Timing.Ongoing(LocalDate(2026, 1, 1)),
                tasks = mapOf(null to listOf(TaskDraft("Challengor"), TaskDraft("FABapp"), TaskDraft("Steuererklärung"))),
                visibility = Visibility.LINK_ONLY,
                trackingOnly = true,
            ),
            anna.id,
        ),
    )
    private val businessRun = state.activeParticipation(business.id, anna.id)!!
    private fun businessTask(title: String) = state.tasksOf(business.id).single { it.title == title }

    private val hundredDays = assertNotNull(
        repo.create(
            ChallengeDraft(
                title = "100 Days of Code",
                topicsInput = "coding",
                timing = Timing.Relative(100),
                tasks = mapOf(null to listOf(TaskDraft("Code", measured = true, timed = true, target = "60"))),
            ),
            anna.id,
        ),
    )
    private val hundredRun = state.activeParticipation(hundredDays.id, anna.id)!!

    private val sources = CountedSources(
        challengeIds = setOf(hundredDays.id),
        taskIds = setOf(businessTask("Challengor").id, businessTask("FABapp").id),
    )

    private fun advent(task: TaskDraft): Challenge = assertNotNull(
        repo.create(
            ChallengeDraft(
                title = "24 days of code",
                topicsInput = "coding",
                timing = Timing.Fixed(dec1, LocalDate(2026, 12, 24)),
                tasks = mapOf(null to listOf(task)),
            ),
            anna.id,
        ),
    )

    private val codeTask = TaskDraft("Code", measured = true, timed = true, target = "24", ownSources = true, countedFrom = sources)

    private fun minutes(challenge: Challenge, date: LocalDate): Int? {
        val run = state.activeParticipation(challenge.id, anna.id)!!
        val task = state.tasksOf(challenge.id).single()
        return state.completions.find { it.id == completionId(run.id, task.id, date) }?.amount
    }

    @Test
    fun theFormsChoiceIsSavedOnTheCreatorsRun() {
        val code = advent(codeTask)
        val task = state.tasksOf(code.id).single()
        assertTrue(task.ownSources)
        assertEquals(sources, state.activeParticipation(code.id, anna.id)!!.countedFrom[task.id])
    }

    @Test
    fun timeFromAllChosenSourcesAddsUpInOneTask() {
        val code = advent(codeTask)
        assertTrue(repo.addManualMinutes(businessRun.id, businessTask("Challengor").id, dec4, 10))
        assertTrue(repo.addManualMinutes(businessRun.id, businessTask("FABapp").id, dec4, 5))
        assertTrue(repo.addManualMinutes(hundredRun.id, state.tasksOf(hundredDays.id).single().id, dec4, 7))
        // Not chosen: doesn't count.
        assertTrue(repo.addManualMinutes(businessRun.id, businessTask("Steuererklärung").id, dec4, 30))
        assertEquals(22, minutes(code, dec4))
    }

    @Test
    fun editingChangesTheChoice() {
        val code = advent(codeTask)
        val draft = ChallengeDraft.from(code, state.tasksOf(code.id)) { "" }
        val task = draft.tasks.getValue(null).single()
        val fewer = CountedSources(taskIds = setOf(businessTask("Challengor").id))
        assertNotNull(repo.update(code.id, draft.copy(tasks = mapOf(null to listOf(task.copy(countedFrom = fewer)))), anna.id))
        assertEquals(fewer, state.activeParticipation(code.id, anna.id)!!.countedFrom[task.id])
    }

    @Test
    fun aLateJoinStartsOnDayOneAndFillsTheEarlierDays() {
        assertTrue(repo.addManualMinutes(businessRun.id, businessTask("Challengor").id, dec2, 30))
        val code = advent(codeTask)
        assertEquals(dec1, state.activeParticipation(code.id, anna.id)!!.startDate)
        assertEquals(30, minutes(code, dec2))
    }

    @Test
    fun aFixedChallengeWithoutCountedTimeStillStartsOnTheJoinDay() {
        val plain = advent(TaskDraft("Code", measured = true, timed = true, target = "24"))
        assertEquals(dec4, state.activeParticipation(plain.id, anna.id)!!.startDate)
    }

    @Test
    fun choosingSourcesMovesALateRunBackToDayOne() {
        assertTrue(repo.addManualMinutes(businessRun.id, businessTask("Challengor").id, dec2, 30))
        // Created without counted time: the run starts on the join day.
        val code = advent(TaskDraft("Code", measured = true, timed = true, target = "24"))
        val draft = ChallengeDraft.from(code, state.tasksOf(code.id))
        val task = draft.tasks.getValue(null).single()
        assertNotNull(repo.update(code.id, draft.copy(tasks = mapOf(null to listOf(task.copy(ownSources = true)))), anna.id))
        assertEquals(dec4, state.activeParticipation(code.id, anna.id)!!.startDate)
        assertNull(minutes(code, dec2))

        val run = state.activeParticipation(code.id, anna.id)!!
        assertTrue(repo.setCountedFrom(run.id, task.id!!, CountedSources(taskIds = setOf(businessTask("Challengor").id))))
        assertEquals(dec1, state.activeParticipation(code.id, anna.id)!!.startDate)
        assertEquals(30, minutes(code, dec2))
    }
}
