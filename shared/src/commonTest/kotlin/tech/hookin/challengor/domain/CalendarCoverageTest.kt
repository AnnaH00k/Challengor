package tech.hookin.challengor.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CalendarCoverageTest {
    // An event from minute 0 to minute 100; times in minutes for readability.
    private fun covered(vararg tracked: Pair<Long, Long>) =
        coverage(0, 100, tracked.map { (start, end) -> TimeSpan(start, end) })

    @Test
    fun nothingTrackedCoversNothing() {
        val none = covered()
        assertEquals(emptyList(), none.spans)
        assertEquals(0.0, none.share)
        assertFalse(none.hit)
        assertEquals(0.0, covered(-50L to 0L, 100L to 150L).share, "time just before and after doesn't count")
    }

    @Test
    fun partlyCoveredShowsTheCoveredPartAndShare() {
        val partly = covered(-20L to 30L, 70L to 100L)
        assertEquals(listOf(TimeSpan(0, 30), TimeSpan(70, 100)), partly.spans, "clipped to the event")
        assertEquals(0.6, partly.share, 1e-9)
        assertEquals(60, partly.percent)
        assertFalse(partly.hit)
    }

    @Test
    fun mostlyCoveredIsAHit() {
        assertTrue(covered(0L to 80L).hit, "80 % is enough")
        assertFalse(covered(0L to 79L).hit)
        val full = covered(-10L to 200L)
        assertEquals(listOf(TimeSpan(0, 100)), full.spans)
        assertEquals(1.0, full.share)
        assertTrue(full.hit)
    }

    @Test
    fun overlappingEntriesCountOnce() {
        val twice = covered(10L to 50L, 30L to 60L, 20L to 40L, 60L to 70L)
        assertEquals(listOf(TimeSpan(10, 70)), twice.spans, "overlapping and touching spans merge")
        assertEquals(0.6, twice.share, 1e-9)
    }

    @Test
    fun anEventOfNoLengthIsNeverCovered() {
        assertEquals(0.0, coverage(50, 50, listOf(TimeSpan(0, 100))).share)
    }
}
