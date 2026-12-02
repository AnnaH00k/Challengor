package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import tech.hookin.challengor.data.pdf.inflate
import java.io.ByteArrayOutputStream
import java.util.zip.Deflater
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** Reading Clockify's PDF reports: the inflater and the report layout, on PDFs built like Clockify's. */
class ClockifyPdfTest {
    private fun deflate(data: ByteArray, level: Int, raw: Boolean = false): ByteArray {
        val deflater = Deflater(level, raw)
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!deflater.finished()) out.write(buf, 0, deflater.deflate(buf))
        return out.toByteArray()
    }

    @Test
    fun inflatesWhatJavaDeflates() {
        val random = Random(7)
        val samples = listOf(
            ByteArray(0),
            "BT /F1 7 Tf 1 0 0 1 38 789 Tm (Hello) Tj ET\n".repeat(500).encodeToByteArray(),
            ByteArray(100_000) { random.nextInt(256).toByte() },
            ByteArray(70_000) { (it % 7).toByte() },
        )
        for (data in samples) for (level in listOf(0, 1, 6, 9)) {
            assertContentEquals(data, inflate(deflate(data, level)), "level $level, ${data.size} bytes")
            assertContentEquals(data, inflate(deflate(data, level, raw = true)), "raw, level $level")
        }
    }

    @Test
    fun brokenOrHugeDataFails() {
        val data = deflate("x".repeat(10_000).encodeToByteArray(), 9)
        assertFailsWith<IllegalArgumentException> { inflate(data.copyOf(data.size / 2)) }
        assertFailsWith<IllegalArgumentException> { inflate(data, maxOutput = 1000) }
    }

    /** A Type0 font whose codes are 2 bytes mapped by ToUnicode, like Clockify's ArialUnicodeMS subset. */
    private fun cid(text: String) = "<" + text.map { (it.code + 0x100).toString(16).padStart(4, '0') }.joinToString("") + ">"
    private val cmap = """
        /CIDInit /ProcSet findresource begin 12 dict begin begincmap
        1 begincodespacerange <0000><FFFF> endcodespacerange
        1 beginbfrange <0100><01FF><0000> endbfrange
        endcmap
    """.trimIndent()

    private fun cell(x: Double, y: Double, text: String, size: Int = 7) =
        "BT\n1 0 0 1 $x $y Tm\n/F1 $size Tf\n0 0 0 rg\n${cid(text)}Tj\n0 g\nET\n"

    private fun entry(y: Double, date: String, lines: List<String>, duration: String, times: String, nextDay: Boolean = false) = buildString {
        append(cell(38.0, y, date))
        lines.forEachIndexed { i, line -> append(cell(103.38, y - 7 * i * 2, line)) }
        append(cell(299.5, y, duration))
        append(cell(299.5, y - 14, times))
        if (nextDay) append("BT\n1 0 0 1 340 ${y - 14} Tm\n/F1 5 Tf\n6 Ts\n${cid("+1")}Tj\n0 Ts\nET\n")
        append(cell(430.25, y, "Anna"))
    }

    private fun footer(page: Int) = cell(366.46, 36.0, "Anna's workspace       Created with Clockify       $page", size = 8)

    /** A PDF with the given page contents, Flate-compressed like Clockify's (or not). */
    private fun pdf(pages: List<String>, compress: Boolean = true): ByteArray {
        val objects = mutableListOf<ByteArray>()
        fun stream(data: ByteArray, extra: String = ""): ByteArray {
            val body = if (compress) deflate(data, 6) else data
            val filter = if (compress) "/Filter/FlateDecode" else ""
            return "<<$filter$extra/Length ${body.size}>>stream\n".encodeToByteArray() + body + "\nendstream".encodeToByteArray()
        }
        // 1 catalog, 2 pages, 3 font, 4 ToUnicode, then content + page per page.
        val kids = pages.indices.map { 6 + it * 2 }
        objects += "<</Type/Catalog/Pages 2 0 R>>".encodeToByteArray()
        objects += "<</Kids[${kids.joinToString(" ") { "$it 0 R" }}]/Type/Pages/Count ${pages.size}>>".encodeToByteArray()
        objects += "<</Subtype/Type0/Type/Font/BaseFont/X+ArialUnicodeMS/Encoding/Identity-H/ToUnicode 4 0 R>>".encodeToByteArray()
        objects += stream(cmap.encodeToByteArray())
        pages.forEachIndexed { i, content ->
            objects += stream(content.encodeToByteArray())
            objects += "<</Contents ${5 + i * 2} 0 R/Type/Page/Resources<</Font<</F1 3 0 R>>>>/Parent 2 0 R/MediaBox[0 0 595 842]>>".encodeToByteArray()
        }
        val out = ByteArrayOutputStream()
        out.write("%PDF-1.5\n%âã\n".encodeToByteArray())
        objects.forEachIndexed { i, obj ->
            out.write("${i + 1} 0 obj\n".encodeToByteArray()); out.write(obj); out.write("\nendobj\n".encodeToByteArray())
        }
        out.write("trailer\n<</Root 1 0 R/Size ${objects.size + 1}>>\n%%EOF".encodeToByteArray())
        return out.toByteArray()
    }

    private val header = cell(36.0, 779.0, "Detailed report", 18) + cell(36.0, 758.0, "01/11/2026 - 30/11/2026", 12) +
        cell(36.0, 734.0, "Total: ") + cell(36.0, 734.0, "09:20:00") +
        cell(38.0, 680.0, "Date") + cell(103.38, 680.0, "Description") + cell(299.5, 680.0, "Duration") + cell(430.25, 680.0, "User")

    private val report = pdf(
        listOf(
            header +
                entry(653.0, "30/11/2026", listOf("download (cam 5)", "Minijob"), "00:30:31", "11:43 - 12:13") +
                entry(612.0, "28/11/2026", listOf("(Without Description)", "Business - challengor"), "06:36:01", "22:10 - 4:46", nextDay = true) +
                entry(79.0, "27/11/2026", listOf("framer motion, three js & Würfel auf"), "02:13:28", "13:49 - 16:02") +
                footer(1),
            // The project of the last row moved to the next page.
            cell(103.38, 789.0, "/costsAnimation") + cell(103.38, 775.0, "work") +
                entry(748.0, "01/11/2026", listOf("Lernen", "Uni - OOP2"), "00:00:00", "10:00 - 10:00") +
                footer(2),
        ),
    )

    @Test
    fun readsAClockifyReport() {
        for (bytes in listOf(report)) {
            val parse = parseClockifyFiles(listOf(bytes))
            assertEquals(emptyList(), parse.badFiles)
            assertEquals(0, parse.badRows)
            assertEquals(
                listOf(
                    ClockifyEntry("Minijob", "", "download (cam 5)", LocalDate(2026, 11, 30), LocalTime(11, 43), (30 * 60 + 31) * 1000L),
                    ClockifyEntry("Business", "challengor", "", LocalDate(2026, 11, 28), LocalTime(22, 10), (6 * 3600 + 36 * 60 + 1) * 1000L),
                    ClockifyEntry("work", "", "framer motion, three js & Würfel auf /costsAnimation", LocalDate(2026, 11, 27), LocalTime(13, 49), (2 * 3600 + 13 * 60 + 28) * 1000L),
                    ClockifyEntry("Uni", "OOP2", "Lernen", LocalDate(2026, 11, 1), LocalTime(10, 0), 0L),
                ),
                parse.entries,
            )
        }
    }

    @Test
    fun theProjectLineSplitsIntoProjectAndTask() {
        assertEquals("Uni" to "OOP2", splitClockifyProject("Uni - OOP2"))
        assertEquals("Work" to "Design - v2", splitClockifyProject("Work - Design - v2"))
        assertEquals("Minijob" to "", splitClockifyProject("Minijob"))
        assertEquals("A-B" to "", splitClockifyProject("A-B"))
    }

    @Test
    fun withoutDurationTheTimesAndPlusOneCount() {
        val bytes = pdf(listOf(header + entry(653.0, "28/11/2026", listOf("Night", "P"), "", "22:10 - 4:46", nextDay = true)), compress = false)
        assertEquals((6 * 3600 + 36 * 60) * 1000L, parseClockifyFiles(listOf(bytes)).entries.single().durationMillis)
    }

    @Test
    fun anEmptyMonthIsFineAndOtherPdfsAreNot() {
        val empty = parseClockifyFiles(listOf(pdf(listOf(cell(36.0, 779.0, "Detailed report") + footer(1)))))
        assertTrue(empty.entries.isEmpty() && empty.badFiles.isEmpty())
        val other = parseClockifyFiles(listOf(pdf(listOf(cell(36.0, 779.0, "Invoice 2026-11"))), "%PDF-1.4 broken".encodeToByteArray()))
        assertEquals(2, other.badFiles.size)
    }

    @Test
    fun pdfsAndCsvsMixAndGroupTogether() {
        val csv = "Project,Description,Start Date,Start Time,Duration (h)\nminijob,Download (cam 5),29/11/2026,10:00:00,01:00:00\n"
        val clock = FakeClock(LocalDate(2026, 11, 30))
        val container = testContainer(clock = clock)
        val user = kotlin.test.assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
        val result = container.clockify.import(container.clockify.preview(listOf(report, csv.encodeToByteArray()), user.id), user.id)
        val imported = kotlin.test.assertIs<ClockifyImport.Imported>(result)
        assertEquals(5, imported.entries)
        assertEquals(4, imported.newChallenges)
        val minijob = container.store.current.challenges.single { it.title == "Minijob" }
        assertEquals(1, container.store.current.tasksOf(minijob.id).size)
        // "Uni - OOP2" in the PDF is project "Uni" with task "OOP2".
        val uni = container.store.current.challenges.single { it.title == "Uni" }
        assertEquals(listOf("OOP2"), container.store.current.tasksOf(uni.id).map { it.title })
    }
}
