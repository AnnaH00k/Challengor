package tech.hookin.challengor.docgen

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WallMapTest {
    private val words = listOf(
        "Today", "CalendarViewModel", "TimeStatsRepository", "ui", "data", "PersonalTaskRepository", "x",
        "LocalState.participations", "ChallengeDetailScreen", "Settings", "expect fun provideSettings()", "AppContainer",
    )

    /** A random tree of the mind map's shape: one root, a few main branches, deep and wide below them. */
    private fun tree(seed: Int, branches: Int, maxKids: Int, depth: Int): Node {
        val rnd = Random(seed)
        fun grow(n: Node, d: Int) {
            if (d == depth) return
            repeat(rnd.nextInt(1, maxKids + 1)) { i ->
                val label = words[rnd.nextInt(words.size)] + if (rnd.nextBoolean()) " $i" else ""
                val kid = n.add(label)
                if (rnd.nextInt(3) > 0) grow(kid, d + 1)
            }
        }
        val root = Node("Challengor")
        repeat(branches) { b -> grow(root.add("Branch $b"), 1) }
        return root
    }

    @Test
    fun aBigMapSpanningManySheetsHasNoProblems() {
        val wall = WallMap(tree(seed = 7, branches = 9, maxKids = 7, depth = 4))
        assertTrue(wall.cols >= 2 && wall.rows >= 2, "the test map should cross seams both ways, got ${wall.cols} × ${wall.rows}")
        assertEquals(emptyList(), wall.problems())
    }

    @Test
    fun manyShapesOfMapsHaveNoProblems() {
        for (seed in 1..40) {
            val wall = WallMap(tree(seed, branches = 2 + seed % 8, maxKids = 2 + seed % 6, depth = 3 + seed % 3))
            assertEquals(emptyList(), wall.problems(), "seed $seed (${wall.cols} × ${wall.rows})")
        }
    }

    @Test
    fun leavesStepOverTheSeamBetweenRows() {
        // One long column of leaves: without avoidance some would sit on each row seam.
        val root = Node("Root")
        val branch = root.add("Branch")
        repeat(200) { branch.add("leaf $it") }
        val wall = WallMap(root)
        assertTrue(wall.rows >= 3)
        val leaves = wall.placed.filter { it.node.children.isEmpty() }
        val gaps = leaves.sortedBy { it.y }.zipWithNext { a, b -> b.y - a.y }
        // Normal rows are evenly spaced; at each seam there is one bigger jump.
        val normal = WallMap.rowHeight(leaves.first().font)
        assertEquals(wall.rows - 1, gaps.count { it > normal + 0.01 }, "one jump per seam")
        leaves.forEach { assertEquals(null, TiledPoster.bandHit(it.top, it.bottom, TiledPoster.STEP_Y), it.node.label) }
    }

    @Test
    fun labelsArePushedPastTheSeamBetweenColumns() {
        // A chain so long that it crosses several column seams.
        val root = Node("Root")
        var n = root.add("Start")
        repeat(30) { n = n.add("PersonalTaskRepository $it") }
        val wall = WallMap(root)
        assertTrue(wall.cols >= 3)
        wall.placed.forEach { assertEquals(null, TiledPoster.bandHit(it.x, it.right, TiledPoster.STEP_X), it.node.label) }
        assertEquals(emptyList(), wall.problems())
    }

    @Test
    fun marginTextsStayAwayFromThePaperEdge() {
        val wall = WallMap(tree(seed = 3, branches = 8, maxKids = 6, depth = 4))
        for (c in 0 until wall.cols) for (r in 0 until wall.rows) {
            wall.marginTexts(c, r).forEach { t ->
                assertTrue(t.x0 >= TiledPoster.PRINT_SAFE && t.y0 >= TiledPoster.PRINT_SAFE, "${t.text} on ${wall.label(c, r)}")
                assertTrue(t.x1 <= TiledPoster.PAGE_W - TiledPoster.PRINT_SAFE && t.y1 <= TiledPoster.PAGE_H - TiledPoster.PRINT_SAFE, "${t.text} on ${wall.label(c, r)}")
            }
        }
    }

    @Test
    fun assemblyInstructionsWrapInsideThePage() {
        val wall = WallMap(tree(seed = 5, branches = 6, maxKids = 5, depth = 4))
        val (texts, _) = wall.assemblyTexts()
        assertTrue(texts.size > 6, "the long instructions are wrapped onto more lines")
        texts.forEach { assertTrue(it.x1 <= TiledPoster.PAGE_W - TiledPoster.MARGIN + 0.01, it.text) }
    }

    @Test
    fun bandHitFindsTheSeamAndItsSafetyBorder() {
        val step = TiledPoster.STEP_X
        assertEquals(null, TiledPoster.bandHit(10.0, 20.0, step))
        assertEquals(step - TiledPoster.SAFE to step + TiledPoster.OVERLAP + TiledPoster.SAFE, TiledPoster.bandHit(step - 10, step - 1, step))
        assertEquals(null, TiledPoster.bandHit(step + TiledPoster.OVERLAP + TiledPoster.SAFE, step + 40, step))
    }
}
