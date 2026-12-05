package tech.hookin.challengor.docgen

import java.io.File
import java.nio.file.Files
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ClassMapTest {
    private val sample = """
        package tech.hookin.challengor.data

        import androidx.compose.runtime.Composable

        /** A data class with defaults. */
        @Serializable
        data class Item(val id: String, val tags: List<Tag> = emptyList(), private val note: String? = null)

        enum class Tag { RED, GREEN }

        interface Store {
            fun load(id: String): Item?
        }

        class MemoryStore(private val clock: Clock, settings: Settings) : Store {
            internal var count = 0
            override fun load(id: String): Item? = null
            private fun helper() {
                val local = 1 // not a member
            }

            class Inner(val x: Int)

            companion object {
                const val LIMIT = 5
                fun create(): MemoryStore = TODO()
            }
        }

        object Clock

        class Settings

        @Composable
        fun ItemRow(item: Item, onClick: () -> Unit) {}

        fun LocalState.itemCount(): Int = 0

        private val greeting = "class Fake { }"
    """.trimIndent()

    private fun parse(): List<CmBox> {
        val dir = Files.createTempDirectory("classmap").toFile()
        val file = File(dir, "composeApp/src/commonMain/kotlin/tech/hookin/challengor/data/Sample.kt")
        file.parentFile.mkdirs()
        file.writeText(sample)
        return parseClassBoxes(listOf(SourceFile(dir, file)), emptyList())
    }

    @Test
    fun readsClassesWithFieldsMethodsAndVisibility() {
        val boxes = parse().associateBy { it.name }
        assertEquals(setOf("Item", "Tag", "Store", "MemoryStore", "MemoryStore.Inner", "Clock", "Settings", "Sample.kt"), boxes.keys)
        val item = boxes.getValue("Item")
        assertEquals("data", item.stereotype)
        assertEquals(listOf("+ id: String", "+ tags: List<Tag>", "- note: String?"), item.fields.map { it.text })
        assertEquals(listOf("RED", "GREEN"), boxes.getValue("Tag").entries)
        assertEquals("interface", boxes.getValue("Store").stereotype)
        assertEquals("object", boxes.getValue("Clock").stereotype)

        val store = boxes.getValue("MemoryStore")
        assertEquals(listOf("Store"), store.supertypes)
        assertEquals(listOf("- clock: Clock", "~ count", "+ const\u00A0LIMIT"), store.fields.map { it.text })
        assertEquals(listOf("+ load(id: String): Item?", "- helper()", "+ create(): MemoryStore"), store.methods.map { it.text })
        assertTrue(store.fields.last().underline, "companion members are underlined")
        assertTrue("Settings" in store.useTypes, "a plain constructor parameter is a use")
    }

    @Test
    fun topLevelFunctionsGoInTheFileBox() {
        val file = parse().single { it.stereotype == "file" }
        assertEquals(listOf("- greeting"), file.fields.map { it.text })
        assertEquals(listOf("+ ItemRow(item: Item, onClick: () -> Unit)", "+ LocalState.itemCount(): Int"), file.methods.map { it.text })
        assertTrue(file.methods[0].italic, "composables are italic")
    }

    @Test
    fun edgesLinkKnownTypes() {
        val boxes = parse()
        val byKey = boxes.associate { it.key to it.name }
        val edges = ClassMap.resolveEdges(boxes).map { Triple(byKey[it.from], byKey[it.to], it.kind) }.toSet()
        assertTrue(Triple("MemoryStore", "Store", CmEdgeKind.INHERITS) in edges)
        assertTrue(Triple("MemoryStore", "Clock", CmEdgeKind.HAS) in edges)
        assertTrue(Triple("MemoryStore", "Settings", CmEdgeKind.USES) in edges)
        assertTrue(Triple("Item", "Tag", CmEdgeKind.HAS) in edges)
        assertTrue(edges.none { it.first == it.second }, "no lines to itself")
        assertTrue(edges.none { it.first == "Sample.kt" }, "file boxes have no lines")
    }

    @Test
    fun wrapsAtDotsAndBracketsAndKeepsTheSignWithTheName() {
        val lines = ClassMap.hardWrap("~\u00A0LocalState.withTrackingOnlyClockify(today: LocalDate): LocalState", MEMBER_FONT, 60.0)
        assertTrue(lines.size > 1)
        assertTrue(lines[0].startsWith("~\u00A0LocalState."), lines.toString())
        lines.forEach { assertTrue(TiledPoster.textWidth(it, MEMBER_FONT) <= 60.0, it) }
    }

    @Test
    fun manyBoxesPackWithoutProblems() {
        // Boxes of many sizes, some taller than a tile, so splitting and seams are both exercised.
        val f = parse().first().file
        val boxes = (0 until 140).map { i ->
            CmBox("k$i", "Box$i", if (i % 3 == 0) "data" else null, "group ${i / 25}", f, i).apply {
                repeat((i * 7) % 23 + 1) { fields += CmLine("+ field$it: List<Map<String, Item$i>>") }
                repeat(if (i % 31 == 0) 90 else (i * 5) % 11) { methods += CmLine("+ method$it(a: Int, b: String): Boolean") }
                if (i > 0) fieldTypes += "Box${i - 1}"
                // Long lines across the poster too, so channels and lanes fill up.
                if (i % 5 == 0) useTypes += "Box${(i * 37 + 11) % 140}"
                if (i % 9 == 0) supertypes += "Box${(i * 53 + 3) % 140}"
            }
        }
        val map = ClassMap(boxes)
        assertTrue(map.cols >= 2 && map.rows >= 2, "should cross seams both ways, got ${map.cols} × ${map.rows}")
        assertEquals(emptyList(), map.problems())
        assertTrue(map.items.any { it.title.first().endsWith("(1/2)") || it.title.first().contains("(1/") }, "tall boxes are split")
        map.items.forEach { assertTrue(it.w <= COL_W + 0.01, "${it.title} is ${it.w} mm wide") }
        assertEquals(map.edges.size, map.routes.size, "every line is drawn")
    }

    @Test
    fun linesAreOrthogonalAndEndOnBoxSides() {
        val map = ClassMap(parse())
        assertTrue(map.routes.isNotEmpty())
        map.routes.forEach { r ->
            r.points.zipWithNext { a, b ->
                assertTrue(abs(a.first - b.first) < 1e-6 || abs(a.second - b.second) < 1e-6, "segment $a → $b is not straight")
            }
            val from = map.items.first { it.box?.key == r.edge.from }
            val to = map.items.first { it.box?.key == r.edge.to }
            val (sx, sy) = r.points.first()
            val (ex, ey) = r.points.last()
            assertTrue(abs(sx - from.x) < 1e-6 || abs(sx - from.right) < 1e-6, "starts on a side of ${from.box?.name}")
            assertTrue(sy in from.y..from.bottom)
            assertTrue(abs(ex - to.x) < 1e-6 || abs(ex - to.right) < 1e-6, "ends on a side of ${to.box?.name}")
            assertTrue(ey in to.y..to.bottom)
        }
        assertEquals(emptyList(), map.lineProblems())
    }

    @Test
    fun theRealRepositoryHasNoProblemsAndIsStable() {
        val root = generateSequence(File(".").canonicalFile) { it.parentFile }.firstOrNull { File(it, "settings.gradle.kts").isFile && File(it, "shared").isDirectory }
            ?: return
        val repo = Repo(root)
        val files = repo.files.filter { (it.module == "shared" || it.module == "composeApp") && it.sourceSet == "commonMain" }
        val a = ClassMap(parseClassBoxes(files, parseExpects(repo)))
        assertEquals(emptyList(), a.problems())
        val b = ClassMap(parseClassBoxes(files, parseExpects(repo)))
        assertEquals(a.files(), b.files(), "same input, same pages")
    }
}
