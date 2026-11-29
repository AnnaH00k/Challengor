package tech.hookin.challengor.ui.screens.focus

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.ui.components.focus.splitFlapLayout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class FocusClockLayoutTest {
    // "00:24:07": six cards and two colons.
    private val cards = 6
    private val separators = 2

    /** Screen sizes in dp, portrait and landscape, from small phones to wide landscape. */
    private val screens: List<Pair<Int, Int>> = buildList {
        for (w in 320..900 step 20) for (h in 360..900 step 20) {
            add(w to h)
        }
    } + listOf(900 to 400, 400 to 900, 320 to 360, 360 to 320)

    @Test
    fun clockAlwaysFitsAndColonsAreNeverCovered() {
        for ((w, h) in screens) {
            // The screen puts 16dp padding on each side before measuring the clock.
            val bounds = focusClockBounds((w - 32).dp, h.dp)
            val layout = splitFlapLayout(bounds.width, cards, separators, bounds.maxCardWidth)
            val total = layout.totalWidth(cards, separators)
            val where = "on ${w}x$h"

            assertTrue(total <= bounds.width + 0.01.dp, "clock $total wider than ${bounds.width} $where")
            assertTrue(layout.cardWidth <= bounds.maxCardWidth, "card wider than allowed $where")
            assertTrue(layout.dotSize > 0.dp, "colon dots vanish $where")
            assertTrue(layout.separatorWidth >= layout.dotSize, "colon slot ${layout.separatorWidth} narrower than its dot ${layout.dotSize} $where")
            assertTrue(layout.gap >= 4.dp, "gap below 4dp $where")
        }
    }

    @Test
    fun gapScalesWithTheCard() {
        val small = splitFlapLayout(300.dp, cards, separators, maxCardWidth = 240.dp)
        val large = splitFlapLayout(1200.dp, cards, separators, maxCardWidth = 240.dp)

        assertEquals(4.dp, small.gap) // the floor on narrow screens
        assertTrue(large.gap > small.gap)
        assertTrue(large.gap.near(large.cardWidth * 0.08f))
    }

    @Test
    fun cardsStopAtTheirMaximumWidth() {
        val layout = splitFlapLayout(2000.dp, cards, separators, maxCardWidth = 84.dp)

        assertEquals(84.dp, layout.cardWidth)
        assertTrue(layout.cardHeight.near(84.dp * 1.45f))
    }

    @Test
    fun noRoomGivesEmptyCardsRatherThanNegativeOnes() {
        val layout = splitFlapLayout(10.dp, cards, separators, maxCardWidth = 84.dp)

        assertEquals(0.dp, layout.cardWidth)
    }

    private fun Dp.near(other: Dp) = (this - other).value in -0.01f..0.01f
}
