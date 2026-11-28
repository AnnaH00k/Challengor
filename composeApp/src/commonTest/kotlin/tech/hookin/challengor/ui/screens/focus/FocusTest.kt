package tech.hookin.challengor.ui.screens.focus

import kotlin.test.Test
import kotlin.test.assertEquals

class FocusTest {
    private val minute = 60_000L

    @Test
    fun clockAlwaysShowsHoursMinutesAndSeconds() {
        assertEquals("00:00:00", clockText(0))
        assertEquals("00:24:07", clockText(24 * minute + 7_000))
        assertEquals("02:00:00", clockText(120 * minute))
        assertEquals("99:59:59", clockText(1_000 * 60 * minute)) // capped, never a ninth card
    }

    @Test
    fun remainingCountsTheRunningTimerAndGoesNegativeBeyondTheTarget() {
        val state = FocusUiState(found = true, targetMillis = 30 * minute, loggedMillis = 10 * minute, runningSince = 1_000_000)

        assertEquals(20 * minute, state.remainingMillis(nowMillis = 1_000_000))
        assertEquals(15 * minute, state.remainingMillis(nowMillis = 1_000_000 + 5 * minute))
        assertEquals(-5 * minute, state.remainingMillis(nowMillis = 1_000_000 + 25 * minute))
    }

    @Test
    fun pausedTimeStaysPut() {
        val paused = FocusUiState(found = true, targetMillis = 30 * minute, loggedMillis = 12 * minute)

        assertEquals(12 * minute, paused.doneMillis(nowMillis = 0))
        assertEquals(12 * minute, paused.doneMillis(nowMillis = 99 * minute))
    }
}
