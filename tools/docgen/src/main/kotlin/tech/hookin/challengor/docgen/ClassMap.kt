package tech.hookin.challengor.docgen

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One printed line in a class box. */
data class CmLine(val text: String, val italic: Boolean = false, val underline: Boolean = false)

/**
 * One box of the class map: a class, interface, object or enum ([stereotype] says which), the top-level
 * functions and properties of one file («file»), or one `expect` declaration («expect …»).
 */
class CmBox(
    val key: String,
    val name: String,
    val stereotype: String?,
    val group: String,
    val file: SourceFile,
    val line: Int,
) {
    val fields = mutableListOf<CmLine>()
    val methods = mutableListOf<CmLine>()
    val entries = mutableListOf<String>()

    /** Simple or dotted names, resolved to boxes later. */
    val supertypes = mutableListOf<String>()
    val fieldTypes = mutableListOf<String>()
    val useTypes = mutableListOf<String>()

    val simpleName get() = name.substringAfterLast('.')
    val isEmpty get() = fields.isEmpty() && methods.isEmpty() && entries.isEmpty()
}

enum class CmEdgeKind { INHERITS, HAS, USES }

data class CmEdge(val from: String, val to: String, val kind: CmEdgeKind)

/** Group (package) key and the title printed above its first box. */
fun cmGroupOf(f: SourceFile): String = f.module + " · " + f.relPackage.ifEmpty { "(base package)" }

const val SEAM_GROUP = "platform seams · expect / actual"

/**
 * Reads every class, interface, object and enum (nested ones too) and every top-level function and property
 * of [files], with their fields and functions, and adds one box per `expect` in [expects].
 */
fun parseClassBoxes(files: List<SourceFile>, expects: List<ExpectDecl>): List<CmBox> {
    val boxes = mutableListOf<CmBox>()
    for (f in files) ClassScanner(f, boxes).run()
    expects.forEach { e ->
        val box = CmBox("expect:${e.module}:${e.name}", e.name, "expect ${e.kind}", SEAM_GROUP, e.file, e.line)
        val sig = e.signature.replace(Regex("""^(?:@\w+\s+)*(?:(?:public|internal|private)\s+)?expect\s+"""), "")
        box.fields += CmLine(sig)
        box.methods += CmLine("actual: " + e.actualSourceSets.joinToString(", ").ifEmpty { "none" })
        box.methods += CmLine("in " + e.file.sourceSet + " of :" + e.module)
        boxes += box
    }
    return boxes.filter { !(it.stereotype == "file" && it.isEmpty) }
}

private class ClassScanner(val f: SourceFile, val out: MutableList<CmBox>) {
    val t = f.masked
    var fileBox: CmBox? = null

    fun run() = scan(0, t.length, null, static = false)

    private fun fileBox(): CmBox = fileBox ?: CmBox("file:${f.path}", f.name, "file", cmGroupOf(f), f, 1).also { fileBox = it; out += it }

    private fun scan(from: Int, to: Int, owner: CmBox?, static: Boolean) {
        var i = from
        var depth = 0
        while (i < to) {
            if (depth == 0 && (i == from || t[i - 1] == '\n')) {
                val m = DECL.find(t, i)
                if (m != null && m.range.first == i && m.range.last < to) {
                    i = declaration(m, to, owner, static)
                    continue
                }
            }
            when (t[i]) { '{' -> depth++; '}' -> depth-- }
            i++
        }
    }

    /** Handles one declaration and returns where scanning goes on (a body's `{` is counted by [scan]). */
    private fun declaration(m: MatchResult, to: Int, owner: CmBox?, static: Boolean): Int {
        val annotations = m.groupValues[1] + annotationsAbove(m.range.first)
        val mods = m.groupValues[2].split(Regex("""\s+""")).filter { it.isNotEmpty() }
        val keyword = m.groupValues[3]
        val end = m.range.last + 1
        if ("expect" in mods || "actual" in mods) return skipDeclaration(end, to)
        return when (keyword) {
            "class", "interface", "object" -> typeDeclaration(end, to, owner, mods, keyword)
            "fun" -> function(end, to, owner, static, mods, "@Composable" in annotations)
            else -> property(end, to, owner, static, mods)
        }
    }

    /** Past the header of a declaration we don't show; its body is skipped by [scan]'s brace counting. */
    private fun skipDeclaration(from: Int, to: Int): Int {
        var i = from
        while (i < to && t[i] != '\n' && t[i] != '{') i++
        return i
    }

    private fun typeDeclaration(from: Int, to: Int, owner: CmBox?, mods: List<String>, keyword: String): Int {
        var i = skipSpaces(t, from)
        val nm = Regex("""\G\w+""").find(t, i)
        val companion = "companion" in mods
        val name = if (nm != null && !(companion && nm.value == "fun")) nm.value.also { i = nm.range.last + 1 } else "Companion"
        i = skipSpacesInLine(i)
        if (i < to && t[i] == '<') i = matchingClose(t, i).let { if (it < 0) to else it + 1 }
        val ctor = Regex("""\G\s*(?:(?:private|internal|public|protected)\s+)?(?:@\w+\s+)*constructor\s*""").find(t, i)
        if (ctor != null) i = ctor.range.last + 1
        i = skipSpacesInLine(i)
        var params: String? = null
        if (i < to && t[i] == '(') {
            val close = matchingClose(t, i)
            if (close < 0) return to
            params = t.substring(i + 1, close)
            i = close + 1
        }
        val bodyOpen = findBodyStart(t, i, to)
        val superText = t.substring(i, if (bodyOpen >= 0) bodyOpen else lineEndAt(i, to)).trim().removePrefix(":").trim()
        val bodyClose = if (bodyOpen >= 0) matchingClose(t, bodyOpen).let { if (it < 0) to else it } else -1

        if (companion && owner != null) {
            // Companion members belong to the class: shown underlined.
            if (bodyOpen >= 0) scan(bodyOpen + 1, bodyClose, owner, static = true)
            return if (bodyOpen >= 0) bodyOpen else lineEndAt(i, to)
        }
        val stereotype = when {
            keyword == "interface" && "fun" in mods -> "fun interface"
            keyword == "interface" && "sealed" in mods -> "sealed interface"
            keyword == "interface" -> "interface"
            keyword == "object" && "data" in mods -> "data object"
            keyword == "object" -> "object"
            "enum" in mods -> "enum"
            "annotation" in mods -> "annotation"
            "data" in mods -> "data"
            "sealed" in mods -> "sealed"
            "abstract" in mods -> "abstract"
            "value" in mods -> "value"
            else -> null
        }
        val fullName = if (owner != null && owner.stereotype != "file") owner.name + "." + name else name
        val box = CmBox("type:${f.path}:${f.lineOf(from)}:$fullName", fullName, stereotype, cmGroupOf(f), f, f.lineOf(from))
        return addType(box, params, superText, bodyOpen, bodyClose, i, to)
    }

    private fun addType(box: CmBox, params: String?, superText: String, bodyOpen: Int, bodyClose: Int, i: Int, to: Int): Int {
        out += box
        splitTopLevel(superText).forEach { s ->
            val name = s.substringBefore(" by ").substringBefore('(').substringBefore('<').trim()
            if (name.isNotEmpty() && name[0].isUpperCase()) box.supertypes += name
        }
        params?.let { p ->
            splitTopLevel(p).forEach { raw ->
                val param = parseParameter(raw) ?: return@forEach
                if (param.property != null) {
                    box.fields += CmLine("${visibility(param.mods)} ${param.name}: ${param.type}")
                    box.fieldTypes += typeNames(param.type)
                } else {
                    box.useTypes += typeNames(param.type)
                }
            }
        }
        if (bodyOpen >= 0) {
            if (box.stereotype == "enum") box.entries += parseEnumEntries(t.substring(bodyOpen + 1, bodyClose))
            scan(bodyOpen + 1, bodyClose, box, static = false)
            return bodyOpen
        }
        return lineEndAt(i, to)
    }

    private fun function(from: Int, to: Int, owner: CmBox?, static: Boolean, mods: List<String>, composable: Boolean): Int {
        var i = skipSpaces(t, from)
        if (i < to && t[i] == '<') i = matchingClose(t, i).let { if (it < 0) to else it + 1 }
        // Receiver and name run up to the first `(` outside <>.
        var depth = 0
        val nameStart = i
        while (i < to) {
            val c = t[i]
            if (c == '<') depth++ else if (c == '>' && t[i - 1] != '-') depth-- else if (c == '(' && depth == 0) break
            if (c == '\n' || c == '{' || c == '=') return i
            i++
        }
        if (i >= to) return to
        val fullName = t.substring(nameStart, i).trim().replace(Regex("""\s+"""), "")
        val close = matchingClose(t, i)
        if (close < 0) return to
        val params = splitTopLevel(t.substring(i + 1, close)).mapNotNull { parseParameter(it) }
        i = close + 1
        var ret: String? = null
        val colon = Regex("""\G[ \t]*:\s*""").find(t, i)
        if (colon != null) {
            val s = colon.range.last + 1
            val e = typeEnd(s, to)
            ret = cmType(t.substring(s, e)).takeIf { it.isNotEmpty() && it != "Unit" }
            i = e
        }
        val box = owner ?: fileBox()
        val vis = visibility(mods)
        val full = "$vis $fullName(" + params.joinToString(", ") { "${it.name}: ${it.type}" } + ")" + (ret?.let { ": $it" } ?: "")
        val text = if (AT.textWidth(full, MEMBER_FONT) <= 2.6 * BOX_TEXT_W) full
        else "$vis $fullName(" + params.joinToString(", ") { it.name } + ")" + (ret?.let { ": $it" } ?: "")
        box.methods += CmLine(text, italic = composable, underline = static)
        if (box.stereotype != "file") {
            params.forEach { box.useTypes += typeNames(it.type) }
            ret?.let { box.useTypes += typeNames(it) }
        }
        return i
    }

    private fun property(from: Int, to: Int, owner: CmBox?, static: Boolean, mods: List<String>): Int {
        var i = skipSpaces(t, from)
        if (i < to && t[i] == '<') i = matchingClose(t, i).let { if (it < 0) to else it + 1 }
        val nameStart = i
        var depth = 0
        while (i < to) {
            val c = t[i]
            if (c == '<') depth++ else if (c == '>' && t[i - 1] != '-') depth--
            else if (depth == 0 && (c == ':' || c == '=' || c == '\n' || c == '{' || t.startsWith(" by ", i))) break
            i++
        }
        val name = t.substring(nameStart, i).trim().replace(Regex("""\s+"""), "")
        if (name.isEmpty()) return i
        var type: String? = null
        if (i < to && t[i] == ':') {
            val e = typeEnd(i + 1, to)
            type = cmType(t.substring(i + 1, e)).takeIf { it.isNotEmpty() }
            i = e
        } else {
            Regex("""\G\s*(?:=|by)\s*([A-Z]\w*)\s*[(<{]""").find(t, i)?.let { type = it.groupValues[1] }
        }
        val box = owner ?: fileBox()
        val prefix = if ("const" in mods) "const\u00A0" else ""
        box.fields += CmLine("${visibility(mods)} $prefix$name" + (type?.let { ": $it" } ?: ""), underline = static)
        if (box.stereotype != "file") type?.let { box.fieldTypes += typeNames(it) }
        return i
    }

    /** End of a type text: the first `=`, `{`, ` by `, `where` or line end outside brackets. */
    private fun typeEnd(from: Int, to: Int): Int {
        var depth = 0
        var i = from
        while (i < to) {
            val c = t[i]
            when {
                c == '(' || c == '<' || c == '[' -> depth++
                c == ')' || c == ']' || (c == '>' && t[i - 1] != '-') -> depth--
                depth == 0 && (c == '=' || c == '{' || c == '\n' || t.startsWith(" by ", i) || t.startsWith(" where ", i) || t.startsWith(" get(", i)) -> return i
            }
            if (depth < 0) return i
            i++
        }
        return i
    }

    private fun annotationsAbove(lineStart: Int): String {
        val sb = StringBuilder()
        var end = lineStart - 1
        while (end > 0) {
            val start = t.lastIndexOf('\n', end - 1) + 1
            val line = t.substring(start, end).trim()
            if (!line.startsWith("@")) break
            sb.append(line).append(' ')
            end = start - 1
        }
        return sb.toString()
    }

    private fun skipSpacesInLine(from: Int): Int {
        var i = from
        while (i < t.length && (t[i] == ' ' || t[i] == '\t')) i++
        return i
    }

    private fun lineEndAt(from: Int, to: Int): Int = t.indexOf('\n', from).let { if (it < 0 || it > to) to else it }

    companion object {
        val DECL = Regex(
            """\G[ \t]*((?:@[\w.]+(?:\([^)\n]*\))?\s+)*)""" +
                """((?:(?:public|private|internal|protected|override|open|abstract|sealed|data|enum|inline|value|operator|infix|suspend|tailrec|const|lateinit|inner|annotation|expect|actual|external|companion|fun(?=\s+interface))\s+)*)""" +
                """(class|interface|object|fun|val|var)\b""",
        )
    }
}

private class Parameter(val name: String, val type: String, val property: String?, val mods: List<String>)

private fun parseParameter(raw: String): Parameter? {
    val clean = stripAnnotations(raw)
    val m = Regex("""^((?:(?:private|internal|public|protected|override|open|vararg|noinline|crossinline)\s+)*)(?:(val|var)\s+)?(\w+)\s*:\s*(.+)$""", RegexOption.DOT_MATCHES_ALL)
        .find(clean) ?: return null
    val type = cmType(splitTopLevel(m.groupValues[4], '=').firstOrNull() ?: return null)
    val mods = m.groupValues[1].split(Regex("""\s+""")).filter { it.isNotEmpty() }
    return Parameter(m.groupValues[3], (if ("vararg" in mods) "vararg " else "") + type, m.groupValues[2].ifEmpty { null }, mods)
}

private fun visibility(mods: List<String>) = when {
    "private" in mods -> "-"
    "protected" in mods -> "#"
    "internal" in mods -> "~"
    else -> "+"
}

/** [simplifyType], with function types kept readable: `() -> Unit`, not `() ->Unit`. */
private fun cmType(type: String): String = simplifyType(type).replace(Regex("""\s*->\s*"""), " -> ")

/** Capitalised names in a type text, dotted names kept whole: `Map<String, Foo.Bar>` → String, Foo.Bar. */
private fun typeNames(type: String): List<String> = Regex("""\b[A-Z]\w*(?:\.[A-Z]\w*)*""").findAll(type).map { it.value }.toList()

private val AT = TiledPoster.Companion

/** Two slots per tile: the safe width minus the gap between them, halved. */
const val SLOT_W = (TiledPoster.STEP_X - TiledPoster.OVERLAP - 2 * TiledPoster.SAFE - 1 - 8.0) / 2
const val SLOTS = 2

/** Members are wrapped so a box (padding and indent included) is never wider than a slot. */
const val BOX_TEXT_W = SLOT_W - 2 * 1.5 - 4.0
const val MEMBER_FONT = 3.5

/**
 * The class map: every box from [parseClassBoxes] drawn as a UML class box, with lines for inheritance,
 * fields and uses, cut into A4 tiles by [TiledPoster].
 *
 * Boxes are packed into the tiles' safe areas (inside the seam bands), in columns, group by group, so no
 * box or title is ever cut by a seam; only the lines between boxes cross from one sheet to the next. They run
 * under the boxes. A box taller than one tile is split into parts named `(1/2)`, `(2/2)`.
 */
class ClassMap(val boxes: List<CmBox>) : TiledPoster("Challengor class map", clipPrefix = "k") {
    class Row(val text: String, val italic: Boolean, val underline: Boolean, val indent: Boolean)

    /** A laid-out piece of a box (or a group title, when [box] is null). */
    class Item(
        val box: CmBox?, val group: Int, val title: List<String>, val stereotype: String?, val sections: List<List<Row>>,
        val w: Double, val h: Double,
    ) {
        var x = 0.0
        var y = 0.0
        val right get() = x + w
        val bottom get() = y + h
    }

    val groups: List<String>
    val items = mutableListOf<Item>()
    val edges: List<CmEdge>
    override val width: Double
    override val height: Double
    private val first = mutableMapOf<String, Item>()

    init {
        val groupOrder = boxes.map { it.group }.distinct().sortedWith(compareBy({ groupRank(it) }, { it }))
        groups = groupOrder
        edges = resolveEdges(boxes)

        // Build the items group by group: title, then the boxes in file order (file box after its classes).
        val units = mutableListOf<List<Item>>()
        groupOrder.forEachIndexed { gi, g ->
            val inGroup = boxes.filter { it.group == g }.sortedWith(compareBy({ it.file.path }, { if (it.stereotype == "file") 1 else 0 }, { it.line }, { it.name }))
            var titleItem: Item? = titleItem(g, gi)
            inGroup.forEach { b ->
                val parts = boxItems(b, gi)
                first[b.key] = parts.first()
                parts.forEachIndexed { pi, p ->
                    // The title travels with the group's first box, so it never stands alone at a column's end.
                    if (pi == 0 && titleItem != null) { units += listOf(titleItem!!, p); titleItem = null } else units += listOf(p)
                }
            }
        }
        units.forEach { items += it }

        // Pack once to count the tiles, then choose columns for a roughly square poster with the fewest
        // blank sheets in its last row.
        val tiles = pack(units, 1)
        val ideal = sqrt(tiles * (STEP_Y / STEP_X)).roundToInt()
        val cols = (maxOf(1, ideal - 3)..maxOf(1, minOf(tiles, ideal + 3))).minWith(compareBy({ c ->
            val used = pack(units, c)
            ((used + c - 1) / c) * c - used
        }, { abs(it - ideal) }))
        val rowsUsed = (pack(units, cols) + cols - 1) / cols
        width = cols * STEP_X + OVERLAP
        height = rowsUsed * STEP_Y + OVERLAP
    }

    private fun groupRank(g: String) = when {
        g == SEAM_GROUP -> 3
        g.startsWith("shared") -> 0
        g.startsWith("composeApp · data") -> 1
        else -> 2
    }

    private fun titleItem(group: String, gi: Int): Item {
        val lines = hardWrap(group, TITLE_FONT, SLOT_W)
        val w = lines.maxOf { AT.textWidth(it, TITLE_FONT) }
        return Item(null, gi, lines, null, emptyList(), w, lines.size * TITLE_FONT * 1.25 + 1.5)
    }

    /** The box as one item, or several when it is taller than a tile's safe area. */
    private fun boxItems(b: CmBox, gi: Int): List<Item> {
        val stereo = b.stereotype?.let { "«$it»" }
        val sections = listOf(
            b.entries.flatMap { rows(CmLine(it)) },
            b.fields.flatMap { rows(it) },
            b.methods.flatMap { rows(it) },
        ).filter { it.isNotEmpty() }
        fun build(name: String, secs: List<List<Row>>): Item {
            val titleLines = hardWrap(name, NAME_FONT, BOX_TEXT_W)
            val textW = (titleLines.map { AT.textWidth(it, NAME_FONT) } + listOfNotNull(stereo?.let { AT.textWidth(it, MEMBER_FONT) }) +
                secs.flatten().map { AT.textWidth(it.text, MEMBER_FONT) + if (it.indent) INDENT else 0.0 }).maxOrNull() ?: 0.0
            val w = maxOf(MIN_BOX_W, textW + 2 * BOX_PAD)
            return Item(b, gi, titleLines, stereo, secs, w, headerHeight(titleLines.size, stereo != null) + secs.sumOf { sectionHeight(it.size) })
        }
        val whole = build(b.name, sections)
        if (whole.h <= SPLIT_H) return listOf(whole)
        // Split row by row; every part repeats the header.
        val header = headerHeight(1, stereo != null) + 2
        val parts = mutableListOf<List<List<Row>>>()
        var cur = mutableListOf<List<Row>>()
        var curH = header
        sections.forEach { sec ->
            var rowsLeft = sec
            while (rowsLeft.isNotEmpty()) {
                val room = ((SPLIT_H - curH - 2 * SECTION_PAD) / LINE_H).toInt()
                if (room <= 0) { parts += cur; cur = mutableListOf(); curH = header; continue }
                val take = rowsLeft.take(room)
                cur += take
                curH += sectionHeight(take.size)
                rowsLeft = rowsLeft.drop(take.size)
            }
        }
        if (cur.isNotEmpty()) parts += cur
        return parts.mapIndexed { i, secs -> build("${b.name} (${i + 1}/${parts.size})", secs) }
    }

    private fun rows(l: CmLine): List<Row> =
        hardWrap(VISIBILITY_SPACE.replace(l.text, "$1\u00A0"), MEMBER_FONT, BOX_TEXT_W).mapIndexed { i, s -> Row(s, l.italic, l.underline, indent = i > 0) }

    /**
     * Places the units in tile-sized safe areas, tiles in reading order across [cols] tile columns. Each tile has
     * two slots of [SLOT_W]; a slot is filled top to bottom, then the next one. Returns the number of tiles used.
     */
    private fun pack(units: List<List<Item>>, cols: Int): Int {
        fun x0(t: Int) = (t % cols).let { c -> if (c == 0) PAD else c * STEP_X + OVERLAP + SAFE + 0.5 }
        fun y0(t: Int) = (t / cols).let { r -> if (r == 0) PAD else r * STEP_Y + OVERLAP + SAFE + 0.5 }
        fun y1(t: Int) = (t / cols + 1) * STEP_Y - SAFE - 0.5
        var tile = 0
        var slot = 0
        var cursorY = y0(0)
        units.forEach { unit ->
            val h = unit.sumOf { it.h } + (unit.size - 1) * GAP_TITLE
            check(h <= SAFE_H + 1 && unit.all { it.w <= SLOT_W + 0.01 }) { "class map: an item doesn't fit a slot" }
            if (cursorY + h > y1(tile)) {
                if (++slot == SLOTS) { slot = 0; tile++ }
                cursorY = y0(tile)
            }
            val x = x0(tile) + slot * (SLOT_W + GAP_X)
            var y = cursorY
            unit.forEach { it.x = x; it.y = y; y += it.h + GAP_TITLE }
            cursorY += h + GAP_Y
        }
        return tile + 1
    }

    override val assemblyNotes: List<String>
        get() = listOf(
            "Every box is a class, interface, object or enum: name, then fields, then functions. «file» boxes hold one file's " +
                "top-level functions and properties; «expect» boxes are platform seams with their actual source sets.",
            "+ public, - private, # protected, ~ internal. Italic: @Composable. Underlined: in a companion object.",
            "Lines: solid with a hollow triangle = inherits or implements; solid with an open arrow = has a field of that type; " +
                "dashed = uses it (constructor or function parameter, return type). Lines run under the boxes.",
            "Header colour = package; the package name stands above its first box. ${boxes.size} boxes, ${edges.size} lines.",
        )

    override fun contentProblems(): List<String> = buildList {
        items.forEach { p ->
            val label = p.box?.name ?: p.title.joinToString(" ")
            bandHit(p.x, p.right, STEP_X)?.let { add("\"$label\" touches the seam between tile columns at x ${n(it.first)}–${n(it.second)}") }
            bandHit(p.y, p.bottom, STEP_Y)?.let { add("\"$label\" touches the seam between tile rows at y ${n(it.first)}–${n(it.second)}") }
            if (p.right > width || p.bottom > height) add("\"$label\" is outside the poster")
        }
        val byTop = items.sortedBy { it.y }
        for (i in byTop.indices) {
            val a = byTop[i]
            for (j in i + 1 until byTop.size) {
                val b = byTop[j]
                if (b.y >= a.bottom) break
                if (a.x < b.right && b.x < a.right) add("\"${a.box?.name ?: a.title[0]}\" and \"${b.box?.name ?: b.title[0]}\" overlap")
            }
        }
    }

    override fun drawing(clip: DoubleArray?): String = buildString {
        fun visible(x0: Double, y0: Double, x1: Double, y1: Double) =
            clip == null || (x1 >= clip[0] - 2 && x0 <= clip[2] + 2 && y1 >= clip[1] - 2 && y0 <= clip[3] + 2)
        // Lines first: the boxes are opaque and cover them.
        append("<g fill=\"none\" stroke-width=\"0.25\" stroke-linejoin=\"round\">")
        edges.forEach { e ->
            val a = first[e.from] ?: return@forEach
            val b = first[e.to] ?: return@forEach
            val (p1, p2) = endpoints(a, b) ?: return@forEach
            if (!visible(minOf(p1.first, p2.first), minOf(p1.second, p2.second), maxOf(p1.first, p2.first), maxOf(p1.second, p2.second))) return@forEach
            val color = when (e.kind) { CmEdgeKind.INHERITS -> "#333"; CmEdgeKind.HAS -> PALETTE[a.group % PALETTE.size]; CmEdgeKind.USES -> "#8a8a8a" }
            append("<g stroke=\"").append(color).append('"')
            if (e.kind == CmEdgeKind.USES) append(" stroke-dasharray=\"1.6 1.2\"")
            append('>')
            append("<line x1=\"").append(n(p1.first)).append("\" y1=\"").append(n(p1.second)).append("\" x2=\"").append(n(p2.first)).append("\" y2=\"").append(n(p2.second)).append("\"/>")
            append(arrowHead(p1, p2, e.kind))
            append("</g>")
        }
        append("</g>")
        items.forEach { p ->
            if (!visible(p.x, p.y, p.right, p.bottom)) return@forEach
            val color = PALETTE[p.group % PALETTE.size]
            if (p.box == null) {
                p.title.forEachIndexed { i, l ->
                    append("<text x=\"").append(n(p.x)).append("\" y=\"").append(n(p.y + TITLE_FONT * (1 + i * 1.25))).append("\" font-size=\"")
                        .append(n(TITLE_FONT)).append("\" font-weight=\"bold\" fill=\"").append(color).append("\">").append(xml(l)).append("</text>")
                }
                return@forEach
            }
            val hh = headerHeight(p.title.size, p.stereotype != null)
            append("<rect x=\"").append(n(p.x)).append("\" y=\"").append(n(p.y)).append("\" width=\"").append(n(p.w)).append("\" height=\"").append(n(p.h))
                .append("\" fill=\"#fff\" stroke=\"#444\" stroke-width=\"0.3\"/>")
            append("<rect x=\"").append(n(p.x)).append("\" y=\"").append(n(p.y)).append("\" width=\"").append(n(p.w)).append("\" height=\"").append(n(hh))
                .append("\" fill=\"").append(color).append("\" fill-opacity=\"0.16\" stroke=\"#444\" stroke-width=\"0.3\"/>")
            val cx = p.x + p.w / 2
            var base = p.y + HEADER_PAD
            if (p.stereotype != null) {
                base += MEMBER_FONT
                append("<text x=\"").append(n(cx)).append("\" y=\"").append(n(base)).append("\" font-size=\"").append(n(MEMBER_FONT))
                    .append("\" font-style=\"italic\" text-anchor=\"middle\" fill=\"#333\">").append(xml(p.stereotype)).append("</text>")
                base += MEMBER_FONT * 0.3
            }
            p.title.forEach { l ->
                base += NAME_FONT
                append("<text x=\"").append(n(cx)).append("\" y=\"").append(n(base)).append("\" font-size=\"").append(n(NAME_FONT))
                    .append("\" font-weight=\"bold\" text-anchor=\"middle\">").append(xml(l)).append("</text>")
                base += NAME_FONT * 0.3
            }
            var sy = p.y + hh
            p.sections.forEachIndexed { si, sec ->
                if (si > 0) append("<line x1=\"").append(n(p.x)).append("\" y1=\"").append(n(sy)).append("\" x2=\"").append(n(p.right)).append("\" y2=\"").append(n(sy)).append("\" stroke=\"#444\" stroke-width=\"0.3\"/>")
                sec.forEachIndexed { ri, r ->
                    val y = sy + SECTION_PAD + ri * LINE_H + MEMBER_FONT * 0.95
                    append("<text x=\"").append(n(p.x + BOX_PAD + if (r.indent) INDENT else 0.0)).append("\" y=\"").append(n(y)).append("\" font-size=\"").append(n(MEMBER_FONT)).append('"')
                    if (r.italic) append(" font-style=\"italic\"")
                    if (r.underline) append(" text-decoration=\"underline\"")
                    append('>').append(xml(r.text)).append("</text>")
                }
                sy += sectionHeight(sec.size)
            }
        }
    }

    /** Where the straight line between the centres of [a] and [b] leaves each box; null if they overlap. */
    private fun endpoints(a: Item, b: Item): Pair<Pair<Double, Double>, Pair<Double, Double>>? {
        val ax = a.x + a.w / 2
        val ay = a.y + a.h / 2
        val bx = b.x + b.w / 2
        val by = b.y + b.h / 2
        val dx = bx - ax
        val dy = by - ay
        if (abs(dx) < 0.01 && abs(dy) < 0.01) return null
        fun exit(cx: Double, cy: Double, w: Double, h: Double, sx: Double, sy: Double): Pair<Double, Double> {
            val tx = if (abs(sx) < 1e-9) Double.MAX_VALUE else (w / 2) / abs(sx)
            val ty = if (abs(sy) < 1e-9) Double.MAX_VALUE else (h / 2) / abs(sy)
            val k = minOf(tx, ty)
            return (cx + sx * k) to (cy + sy * k)
        }
        val p1 = exit(ax, ay, a.w, a.h, dx, dy)
        val p2 = exit(bx, by, b.w, b.h, -dx, -dy)
        // Boxes next to each other in a column: the line would go backwards.
        if ((p2.first - p1.first) * dx + (p2.second - p1.second) * dy <= 0) return null
        return p1 to p2
    }

    private fun arrowHead(from: Pair<Double, Double>, tip: Pair<Double, Double>, kind: CmEdgeKind): String {
        val dx = tip.first - from.first
        val dy = tip.second - from.second
        val len = sqrt(dx * dx + dy * dy)
        if (len < 0.01) return ""
        val ux = dx / len
        val uy = dy / len
        val size = if (kind == CmEdgeKind.INHERITS) 3.0 else 2.4
        val bx = tip.first - ux * size
        val by = tip.second - uy * size
        val half = size * 0.5
        val l = (bx - uy * half) to (by + ux * half)
        val r = (bx + uy * half) to (by - ux * half)
        return if (kind == CmEdgeKind.INHERITS) {
            "<path d=\"M${n(l.first)} ${n(l.second)} L${n(tip.first)} ${n(tip.second)} L${n(r.first)} ${n(r.second)} Z\" fill=\"#fff\" stroke-dasharray=\"none\"/>"
        } else {
            "<path d=\"M${n(l.first)} ${n(l.second)} L${n(tip.first)} ${n(tip.second)} L${n(r.first)} ${n(r.second)}\" stroke-dasharray=\"none\"/>"
        }
    }

    companion object {
        const val NAME_FONT = 4.2
        const val TITLE_FONT = 6.0
        const val LINE_H = MEMBER_FONT * 1.3
        const val BOX_PAD = 1.5
        const val HEADER_PAD = 1.2
        const val SECTION_PAD = 1.0
        const val INDENT = 4.0
        const val MIN_BOX_W = 30.0
        const val GAP_X = 8.0
        const val GAP_Y = 5.0
        const val GAP_TITLE = 1.0
        const val PAD = 6.0

        /** The tallest item that fits a tile's safe area. */
        const val SAFE_H = STEP_Y - OVERLAP - 2 * SAFE - 1 - 1

        /** Boxes taller than this are split, so a part plus its group title still fits a slot. */
        const val SPLIT_H = SAFE_H - 12

        fun headerHeight(titleLines: Int, stereotype: Boolean) =
            2 * HEADER_PAD + titleLines * NAME_FONT * 1.3 + (if (stereotype) MEMBER_FONT * 1.3 else 0.0)

        fun sectionHeight(rows: Int) = 2 * SECTION_PAD + rows * LINE_H

        /** The space after a leading visibility sign: kept as a no-break space so the sign stays with the name. */
        val VISIBILITY_SPACE = Regex("""^([-+#~]) """)

        /**
         * [text] wrapped to [maxWidth]: lines break after a space, `(` or `,` and before a `.`, so
         * `LocalState.withFoo(a: A)` breaks as `LocalState.` / `withFoo(` / `a: A)`. A piece still too wide is cut.
         * A no-break space (after the visibility sign) never breaks.
         */
        fun hardWrap(text: String, font: Double, maxWidth: Double): List<String> {
            val tokens = mutableListOf<String>()
            val cur = StringBuilder()
            text.forEachIndexed { i, c ->
                cur.append(c)
                val dotBreak = c == '.' && text.getOrNull(i - 1)?.isLetterOrDigit() == true && text.getOrNull(i + 1)?.isLetter() == true
                if (c == ' ' || c == '(' || c == ',' || dotBreak) { tokens += cur.toString(); cur.clear() }
            }
            if (cur.isNotEmpty()) tokens += cur.toString()
            val lines = mutableListOf<String>()
            var line = ""
            fun push() { if (line.isNotBlank()) lines += line.trimEnd(); line = "" }
            tokens.forEach { tok ->
                if (line.isNotEmpty() && AT.textWidth((line + tok).trimEnd(), font) > maxWidth) push()
                if (AT.textWidth(tok.trimEnd(), font) <= maxWidth) { line += if (line.isEmpty()) tok.trimStart() else tok; return@forEach }
                tok.forEach { c ->
                    if (line.isNotEmpty() && AT.textWidth(line + c, font) > maxWidth) push()
                    line += c
                }
            }
            push()
            return lines.ifEmpty { listOf("") }
        }

        /** Lines between known boxes, one per pair and kind; a stronger kind hides a weaker one. */
        fun resolveEdges(boxes: List<CmBox>): List<CmEdge> {
            val byName = boxes.filter { it.stereotype != "file" }.groupBy { it.name }
            val bySimple = boxes.filter { it.stereotype != "file" }.groupBy { it.simpleName }
            fun resolve(name: String, from: CmBox): CmBox? {
                val candidates = byName[name] ?: bySimple[name.substringAfterLast('.')] ?: bySimple[name.substringBefore('.')] ?: return null
                if (candidates.size == 1) return candidates[0]
                return candidates.filter { it.file === from.file }.singleOrNull()
                    ?: candidates.filter { it.group == from.group }.singleOrNull()
                    ?: candidates.filter { it.file.module == from.file.module }.singleOrNull()
            }
            val best = linkedMapOf<Pair<String, String>, CmEdgeKind>()
            boxes.forEach { b ->
                fun add(names: List<String>, kind: CmEdgeKind) = names.forEach { nm ->
                    val target = resolve(nm, b) ?: return@forEach
                    if (target === b) return@forEach
                    val key = b.key to target.key
                    val old = best[key]
                    if (old == null || kind.ordinal < old.ordinal) best[key] = kind
                }
                add(b.supertypes, CmEdgeKind.INHERITS)
                add(b.fieldTypes, CmEdgeKind.HAS)
                add(b.useTypes, CmEdgeKind.USES)
            }
            return best.map { (k, v) -> CmEdge(k.first, k.second, v) }.sortedWith(compareBy({ it.kind }, { it.from }, { it.to }))
        }
    }
}
