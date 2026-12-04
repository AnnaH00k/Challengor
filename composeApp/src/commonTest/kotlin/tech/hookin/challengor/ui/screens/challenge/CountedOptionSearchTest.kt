package tech.hookin.challengor.ui.screens.challenge

import kotlin.test.Test
import kotlin.test.assertEquals

/** Searching the challenges and tasks offered by the "what counts" choice. */
class CountedOptionSearchTest {
    private val options = listOf(
        CountedOption("b", "Business", listOf(CountedOptionTask("1", "Challengor"), CountedOptionTask("2", "Invoices"))),
        CountedOption("r", "Reading", listOf(CountedOptionTask("3", "Read 10 pages"))),
    )

    private fun ids(query: String) = options.matching(query).flatMap { option -> option.tasks.map { it.id } }

    @Test
    fun emptySearchShowsEverything() {
        assertEquals(options, options.matching("  "))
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
        assertEquals(emptyList(), options.matching("xyz"))
    }
}
