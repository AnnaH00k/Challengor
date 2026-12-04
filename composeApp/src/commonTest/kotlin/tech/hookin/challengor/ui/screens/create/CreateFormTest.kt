package tech.hookin.challengor.ui.screens.create

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.Timing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The create form: task order and kind, topics, timing rules and the window summary. */
class CreateFormTest {
    private val container = testContainer(clock = FakeClock(LocalDate(2026, 12, 4)))
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val viewModel = CreateChallengeViewModel(container, anna.id)
    private val state get() = viewModel.uiState.value
    private val titles get() = state.draft.tasks.getValue(null).map { it.title }

    private fun threeTasks() {
        viewModel.setTaskTitle(null, 0, "A")
        viewModel.addTask(null)
        viewModel.setTaskTitle(null, 1, "B")
        viewModel.addTask(null)
        viewModel.setTaskTitle(null, 2, "C")
    }

    @Test
    fun tasksMoveUpAndDownButNotPastTheEnds() {
        threeTasks()
        viewModel.moveTaskBy(null, 2, -1)
        assertEquals(listOf("A", "C", "B"), titles)
        viewModel.moveTaskBy(null, 0, 1)
        assertEquals(listOf("C", "A", "B"), titles)
        viewModel.moveTaskBy(null, 0, -1)
        viewModel.moveTaskBy(null, 2, 1)
        assertEquals(listOf("C", "A", "B"), titles)
    }

    @Test
    fun aTaskSwitchesKindAndKeepsWhatWasTyped() {
        viewModel.setTaskKind(null, 0, TaskKind.AMOUNT)
        viewModel.setTaskTarget(null, 0, "1000")
        viewModel.setTaskUnit(null, 0, "words")
        viewModel.setTaskKind(null, 0, TaskKind.TIME)
        assertTrue(state.draft.tasks.getValue(null).single().isTimed)
        viewModel.setTaskKind(null, 0, TaskKind.CHECK)
        assertEquals(TaskKind.CHECK, state.draft.tasks.getValue(null).single().kind)
        viewModel.setTaskKind(null, 0, TaskKind.AMOUNT)
        val task = state.draft.tasks.getValue(null).single()
        assertEquals("1000" to "words", task.target to task.unit)
    }

    @Test
    fun kindFollowsTheFlags() {
        assertEquals(TaskKind.CHECK, TaskDraft("x").kind)
        assertEquals(TaskKind.AMOUNT, TaskDraft("x", measured = true).kind)
        assertEquals(TaskKind.TIME, TaskDraft("x", measured = true, timed = true).kind)
    }

    @Test
    fun topicsAreAddedAndRemoved() {
        viewModel.setTopics("sport, he")
        viewModel.addTopic("health")
        assertEquals("sport, health, ", state.draft.topicsInput)
        viewModel.addTopic("Coding")
        assertEquals(listOf("sport", "health", "coding"), state.draft.topics)
        viewModel.removeTopic("health")
        assertEquals("sport, coding, ", state.draft.topicsInput)
    }

    @Test
    fun suggestionsMatchWhatIsTypedAndSkipChosenOnes() {
        val known = listOf("coding", "sport", "health", "code review")
        assertEquals(known, suggestedTopics(known, ""))
        assertEquals(listOf("coding", "code review"), suggestedTopics(known, "sport, cod"))
        assertEquals(listOf("health", "code review"), suggestedTopics(known, "coding, sport, "))
        assertEquals(MAX_TOPIC_SUGGESTIONS, suggestedTopics((1..20).map { "t$it" }, "").size)
    }

    @Test
    fun aDayPlanNeverRunsWithoutAnEnd() {
        viewModel.setTimingKind(TimingKind.ONGOING)
        viewModel.setScheduleMode(ScheduleMode.DAY_PLAN)
        assertEquals(TimingKind.RELATIVE, state.timingKind)
        assertTrue(state.draft.timing is Timing.Relative)
    }

    @Test
    fun theWindowIsSummedUpInOneLine() {
        val dec1 = LocalDate(2026, 12, 1)
        assertEquals("24 days from the day someone joins", timingSummary(Timing.Relative(24), valid = true))
        assertEquals("1 day from the day someone joins", timingSummary(Timing.Relative(1), valid = true))
        assertTrue(timingSummary(Timing.Fixed(dec1, LocalDate(2026, 12, 24)), valid = true)!!.startsWith("24 days · "))
        assertTrue(timingSummary(Timing.Ongoing(dec1), valid = true)!!.endsWith("no end"))
        assertNull(timingSummary(Timing.Relative(0), valid = false))
    }
}
