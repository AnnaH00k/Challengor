package tech.hookin.challengor.ui.screens.challenge

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.recentlyTrackedTaskIds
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

/** The "what counts" choice offers tasks used in the last month first, everything else on demand. */
class CountedChoicesTest {
    private val today = LocalDate(2026, 12, 4)
    private val container = testContainer(clock = FakeClock(today))
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val state get() = container.store.current

    private fun project(title: String, vararg tasks: String) = assertNotNull(
        container.challenges.create(
            ChallengeDraft(
                title = title,
                topicsInput = "work",
                timing = Timing.Ongoing(LocalDate(2026, 1, 1)),
                tasks = mapOf(null to tasks.map { TaskDraft(it) }),
                visibility = Visibility.LINK_ONLY,
                trackingOnly = true,
            ),
            anna.id,
        ),
    )

    private val business = project("Business", "Challengor", "FABapp")
    private val old = project("Old project", "Archive")
    private fun task(title: String) = state.tasks.single { it.title == title }

    init {
        val run = state.activeParticipation(business.id, anna.id)!!
        assertTrue(container.challenges.addManualMinutes(run.id, task("Challengor").id, today.minus(10, DateTimeUnit.DAY), 30))
        assertTrue(container.challenges.addManualMinutes(run.id, task("FABapp").id, today.minus(40, DateTimeUnit.DAY), 30))
        val oldRun = state.activeParticipation(old.id, anna.id)!!
        assertTrue(container.challenges.addManualMinutes(oldRun.id, task("Archive").id, today.minus(200, DateTimeUnit.DAY), 30))
    }

    @Test
    fun onlyTimeOfTheLastMonthCountsAsRecent() {
        assertEquals(setOf(task("Challengor").id), state.recentlyTrackedTaskIds(anna.id, today.minus(30, DateTimeUnit.DAY)))
    }

    @Test
    fun recentShowsUsedTasksAndAllShowsEverything() {
        val choices = state.countedChoicesFor(anna.id, exceptChallengeId = null, today = today)
        assertEquals(listOf("Business" to listOf("Challengor")), choices.recent.map { o -> o.title to o.tasks.map { it.title } })
        assertEquals(listOf("Business", "Old project"), choices.all.map { it.title })
        assertEquals(2, choices.all.first().tasks.size)
    }

    @Test
    fun whatIsChosenStaysInView() {
        val chosen = CountedSources(challengeIds = setOf(old.id), taskIds = setOf(task("FABapp").id))
        val recent = state.countedChoicesFor(anna.id, exceptChallengeId = null, today = today, chosen = chosen).recent
        assertEquals(
            listOf("Business" to listOf("Challengor", "FABapp"), "Old project" to listOf("Archive")),
            recent.map { o -> o.title to o.tasks.map { it.title } },
        )
        assertEquals(state.tasksOf(old.id).size, recent.last().tasks.size)
    }
}
