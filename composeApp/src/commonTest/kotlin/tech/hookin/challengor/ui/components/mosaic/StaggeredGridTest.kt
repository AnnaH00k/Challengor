package tech.hookin.challengor.ui.components.mosaic

import kotlin.test.Test
import kotlin.test.assertEquals

class StaggeredGridTest {
    @Test
    fun fillsTheShorterColumn() {
        val columns = staggered(listOf(1f, 1f, 1f)) { it }
        assertEquals(listOf(2, 1), columns.map { it.size })
    }

    @Test
    fun aTallTileLetsTheOtherColumnCatchUp() {
        val columns = staggered(listOf("tall", "a", "b", "c")) { if (it == "tall") 1.5f else 0.75f }
        assertEquals(listOf(listOf("tall", "c"), listOf("a", "b")), columns)
    }

    @Test
    fun keepsTheOrderWithinEachColumn() {
        val columns = staggered((1..6).toList(), columns = 3) { 1f }
        assertEquals(listOf(listOf(1, 4), listOf(2, 5), listOf(3, 6)), columns)
    }
}
