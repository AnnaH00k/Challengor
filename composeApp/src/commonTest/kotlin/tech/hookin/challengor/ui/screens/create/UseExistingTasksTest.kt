package tech.hookin.challengor.ui.screens.create

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.tasksOf
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.CountedSources
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** "Use existing tasks" in the form: everything picked fills one task. */
class UseExistingTasksTest {
    private val container = testContainer(clock = FakeClock(LocalDate(2026, 12, 4)))
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val business = assertNotNull(
        container.challenges.create(
            ChallengeDraft(
                title = "Business",
                topicsInput = "work",
                timing = Timing.Ongoing(LocalDate(2026, 1, 1)),
                tasks = mapOf(null to listOf(TaskDraft("Challengor"), TaskDraft("FABapp"))),
                visibility = Visibility.LINK_ONLY,
                trackingOnly = true,
            ),
            anna.id,
        ),
    )
    private val tasks = container.store.current.tasksOf(business.id)
    private val viewModel = CreateChallengeViewModel(container, anna.id)
    private val formTasks get() = viewModel.uiState.value.draft.tasks.getValue(null)

    @Test
    fun theUsersChallengesAreOffered() {
        assertTrue(viewModel.uiState.value.hasCountedOptions)
        assertEquals(listOf("Business"), viewModel.countedChoices(CountedSources()).all.map { it.title })
    }

    @Test
    fun severalPicksMakeOneTimedTask() {
        val sources = CountedSources(taskIds = tasks.mapTo(HashSet()) { it.id })
        viewModel.addExistingTasks(null, sources)

        val task = formTasks.single()
        assertTrue(task.isTimed)
        assertTrue(task.allowsOwnSources)
        assertEquals(sources, task.countedFrom)
        assertEquals("", task.title)
    }

    @Test
    fun oneTaskPickedGivesItsTitle() {
        val challengor = tasks.single { it.title == "Challengor" }
        viewModel.addExistingTasks(null, CountedSources(taskIds = setOf(challengor.id)))
        assertEquals("Challengor", formTasks.single().title)
    }

    @Test
    fun changingTheChoiceOfATaskTurnsCountedTimeOn() {
        viewModel.setTaskKind(null, 0, TaskKind.TIME)
        val sources = CountedSources(challengeIds = setOf(business.id))
        viewModel.setTaskCountedFrom(null, 0, sources)
        assertTrue(formTasks.single().ownSources)
        assertEquals(sources, formTasks.single().countedFrom)
    }
}
