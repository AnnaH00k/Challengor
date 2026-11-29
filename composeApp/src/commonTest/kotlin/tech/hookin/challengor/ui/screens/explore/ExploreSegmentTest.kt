package tech.hookin.challengor.ui.screens.explore

import kotlin.test.Test
import kotlin.test.assertEquals

class ExploreSegmentTest {
    @Test
    fun exploreOpensOnChallengesFirst() {
        assertEquals(ExploreSegment.CHALLENGES, ExploreSegment.Default)
        assertEquals(listOf("Challenges", "Mine", "People"), ExploreSegment.entries.map { it.label })
    }
}
