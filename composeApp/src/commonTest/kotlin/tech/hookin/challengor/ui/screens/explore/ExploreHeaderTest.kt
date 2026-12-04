package tech.hookin.challengor.ui.screens.explore

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ExploreHeaderTest {
    @Test
    fun countIsHiddenWithoutAFilter() {
        assertFalse(showsResultCount(query = "", topic = null))
        assertFalse(showsResultCount(query = "   ", topic = null))
    }

    @Test
    fun countShowsWhileSearchingOrFilteringByTopic() {
        assertTrue(showsResultCount(query = "run", topic = null))
        assertTrue(showsResultCount(query = "", topic = "fitness"))
    }
}
