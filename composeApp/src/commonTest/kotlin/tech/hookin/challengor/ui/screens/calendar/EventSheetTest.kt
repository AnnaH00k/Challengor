package tech.hookin.challengor.ui.screens.calendar

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import tech.hookin.challengor.data.EventInput
import tech.hookin.challengor.model.TaskLink
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The event sheet's task search and length preview. */
class EventSheetTest {
    private fun task(id: String, title: String, group: String) =
        LinkableTask(TaskLink("p-$group", id), title, group, timed = false, targetMinutes = null)

    private val tasks = listOf(
        task("1", "Challengor", "Business"),
        task("2", "Invoices", "Business"),
        task("3", "Read 10 pages", "Reading"),
    )

    private fun ids(query: String) = tasks.matching(query).values.flatten().map { it.link.taskTemplateId }

    @Test
    fun emptySearchShowsEveryTaskByChallenge() {
        assertEquals(mapOf("Business" to tasks.take(2), "Reading" to tasks.drop(2)), tasks.matching("  "))
    }

    @Test
    fun findsTasksByTitleIgnoringCaseAndSpaces() {
        assertEquals(listOf("1"), ids("challeng"))
        assertEquals(listOf("1"), ids("  CHALLENGOR "))
    }

    @Test
    fun aMatchingChallengeShowsAllItsTasks() {
        assertEquals(listOf("1", "2"), ids("busi"))
    }

    @Test
    fun nothingMatches() {
        assertEquals(emptyMap(), tasks.matching("xyz"))
    }

    @Test
    fun lengthPreviewFollowsStartAndEnd() {
        val day = LocalDate(2026, 12, 3)
        val input = EventInput(title = "", date = day, startTime = LocalTime(9, 0), endTime = LocalTime(10, 30))
        assertEquals("Lasts 1 h 30 min", input.lengthText())
        assertEquals("Lasts 45 min", input.copy(endTime = LocalTime(9, 45)).lengthText())
        assertEquals("Lasts 2 h", input.copy(endDate = LocalDate(2026, 12, 4), startTime = LocalTime(23, 0), endTime = LocalTime(1, 0)).lengthText())
        assertNull(input.copy(endTime = LocalTime(9, 0)).lengthText())
        assertNull(input.copy(endTime = LocalTime(8, 0)).lengthText())
    }
}
