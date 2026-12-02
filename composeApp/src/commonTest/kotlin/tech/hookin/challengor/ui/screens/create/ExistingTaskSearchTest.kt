package tech.hookin.challengor.ui.screens.create

import kotlin.test.Test
import kotlin.test.assertEquals

/** Searching the tasks offered by "Use existing task". */
class ExistingTaskSearchTest {
    private val groups = listOf(
        ExistingTaskGroup("Business", listOf(ExistingTask("1", "Challengor"), ExistingTask("2", "Invoices"))),
        ExistingTaskGroup("Reading", listOf(ExistingTask("3", "Read 10 pages"))),
    )

    private fun ids(query: String) = groups.matching(query).flatMap { group -> group.tasks.map { it.id } }

    @Test
    fun emptySearchShowsEverything() {
        assertEquals(groups, groups.matching("  "))
    }

    @Test
    fun findsTasksByTitleIgnoringCase() {
        assertEquals(listOf("1"), ids("challeng"))
        assertEquals(listOf("1"), ids("  CHALLENGOR "))
    }

    @Test
    fun aMatchingChallengeShowsAllItsTasks() {
        assertEquals(listOf("1", "2"), ids("busi"))
    }

    @Test
    fun nothingMatches() {
        assertEquals(emptyList(), groups.matching("xyz"))
    }
}
