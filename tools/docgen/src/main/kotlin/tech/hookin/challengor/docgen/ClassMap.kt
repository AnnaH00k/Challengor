package tech.hookin.challengor.docgen

import kotlin.math.abs
import kotlin.math.hypot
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

    /** Type name → index of the first field of that type (a "has" line starts at that field's row). */
    val fieldRowOf = mutableMapOf<String, Int>()

    fun addFieldTypes(names: List<String>) = names.forEach { fieldTypes += it; fieldRowOf.putIfAbsent(it, fields.size - 1) }

    val simpleName get() = name.substringAfterLast('.')
    val isEmpty get() = fields.isEmpty() && methods.isEmpty() && entries.isEmpty()
}

enum class CmEdgeKind { INHERITS, HAS, USES }

/** A line between two boxes; [fieldRow]: for [CmEdgeKind.HAS], the field of [from] it starts at. */
data class CmEdge(val from: String, val to: String, val kind: CmEdgeKind, val fieldRow: Int? = null)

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
                    box.addFieldTypes(typeNames(param.type))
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
        if (box.stereotype != "file") type?.let { box.addFieldTypes(typeNames(it)) }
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
private val NBSP = Char(0xA0).toString()

/** Width of a grid column: every box fits it. Two columns and a gutter fit between two seams. */
const val COL_W = 66.0

/** Members are wrapped so a box (padding and indent included) is never wider than a column. */
const val BOX_TEXT_W = COL_W - 2 * 1.5 - 4.0
const val MEMBER_FONT = 3.5

/** Lane spacing in gutters and channels, and the free space kept around lanes. */
private const val LANE = 1.1
private const val GUTTER_MARGIN = 4.0
private const val CHANNEL_MARGIN = 3.0

/** Two lines in the same lane keep at least this much space between their ends. */
private const val CLEAR = 1.5

/** Vertical distance between two ports on a box side. */
private const val PORT_STEP = 1.2

/** Target height of a shelf row (before seams push boxes down). */
private const val SHELF_H = 240.0

/** Detour (mm) a line accepts to avoid one more line in a channel. */
private const val LOAD_COST = 6.0

/** Line colours: dark and distinct enough on white paper, neighbours in a bundle differ. */
private val LINE_COLORS = listOf("#1f5fa8", "#c0392b", "#2e7d32", "#8e44ad", "#d35400", "#00838f", "#6d4c41", "#c2185b", "#455a64", "#9e9d24")

/**
 * The class map: every box from [parseClassBoxes] drawn as a UML class box, with every line between them,
 * cut into A4 tiles by [TiledPoster].
 *
 * Boxes sit in a grid of columns and shelf rows. Between all columns run vertical gutters, between all rows horizontal
 * channels, and lines run only there: out of a box side into its gutter, along a channel, down another gutter and into
 * the target's side. Every line has its own lane in each gutter and channel, so no line runs under a box and no two
 * lines share a track. Gutters and channels are as wide as their lanes need. No box or title touches a seam band;
 * a box taller than one sheet is split into parts named `(1/2)`, `(2/2)`.
 */
class ClassMap(val boxes: List<CmBox>) : TiledPoster("Challengor class map", clipPrefix = "k") {
    class Row(val text: String, val italic: Boolean, val underline: Boolean, val indent: Boolean)

    /** A laid-out piece of a box (or a group title, when [box] is null). [fieldY]: field index → y offset of its row. */
    class Item(
        val box: CmBox?, val group: Int, val title: List<String>, val stereotype: String?, val sections: List<List<Row>>,
        val w: Double, val h: Double, val fieldY: Map<Int, Double> = emptyMap(),
    ) {
        var x = 0.0
        var y = 0.0
        var col = 0
        var row = 0
        val right get() = x + w
        val bottom get() = y + h
    }

    /** A routed line: its corner points, from the source's side to the target's side. */
    class Route(val edge: CmEdge, val points: List<Pair<Double, Double>>, val color: String = "#333")

    val groups: List<String>
    val edges: List<CmEdge>
    val items: List<Item>
    var routes: List<Route> = emptyList()
        private set
    private var mapW = 0.0
    private var mapH = 0.0
    override val width: Double get() = mapW
    override val height: Double get() = mapH

    private val units = mutableListOf<List<Item>>()
    private val first = mutableMapOf<String, Item>()
    private val boxByKey = boxes.associateBy { it.key }
    private val gridCols: Int
    private val gridRows: Int
    private val cellUnits: Map<Pair<Int, Int>, List<Int>>
    private var gutterX = DoubleArray(0)
    private var colX = DoubleArray(0)
    private var chanY = DoubleArray(0)
    private var gutterLanes = IntArray(0)
    private var channelLanes = IntArray(0)

    init {
        edges = resolveEdges(boxes)
        val degree = HashMap<String, Int>()
        edges.forEach { degree.merge(it.from, 1, Int::plus); degree.merge(it.to, 1, Int::plus) }
        groups = orderGroups()
        groups.forEachIndexed { gi, g ->
            var titleItem: Item? = titleItem(g, gi)
            orderBoxes(boxes.filter { it.group == g }, degree).forEach { b ->
                val parts = boxItems(b, gi, degree[b.key] ?: 0)
                first[b.key] = parts.first()
                parts.forEachIndexed { pi, p ->
                    // The title travels with the group's first box, so it never stands alone at a column's end.
                    if (pi == 0 && titleItem != null) { units += listOf(titleItem!!, p); titleItem = null } else units += listOf(p)
                }
            }
        }
        items = units.flatten()

        // Fill cells column by column inside a shelf row; choose the columns for a roughly square poster.
        val heights = units.map { unitHeight(it) }
        fun fill(c: Int): List<Pair<Int, Int>> {
            var col = 0
            var row = 0
            var h = 0.0
            return heights.map { uh ->
                if (h > 0 && h + uh > SHELF_H) { col++; h = 0.0; if (col == c) { col = 0; row++ } }
                h += uh + GAP_Y
                col to row
            }
        }
        val cells = fill(Int.MAX_VALUE).last().first + 1
        gridCols = maxOf(1, sqrt(cells * (SHELF_H + 30) / (COL_W + 20)).roundToInt())
        val cellOf = fill(gridCols)
        gridRows = cellOf.maxOf { it.second } + 1
        cellUnits = cellOf.indices.groupBy { cellOf[it] }

        // Place, route, count lanes; widen gutters and channels until every lane fits.
        gutterLanes = IntArray(gridCols + 1)
        channelLanes = IntArray(gridRows + 1)
        for (round in 0 until 30) {
            place()
            val (needG, needC) = route()
            var fits = true
            needG.indices.forEach { if (needG[it] > gutterLanes[it]) { gutterLanes[it] = needG[it]; fits = false } }
            needC.indices.forEach { if (needC[it] > channelLanes[it]) { channelLanes[it] = needC[it]; fits = false } }
            if (fits) break
        }
    }

    private fun unitHeight(u: List<Item>) = u.sumOf { it.h } + (u.size - 1) * GAP_TITLE

    private fun gutterW(g: Int) = 2 * GUTTER_MARGIN + maxOf(0, gutterLanes[g] - 1) * LANE
    private fun channelH(k: Int) = 2 * CHANNEL_MARGIN + maxOf(0, channelLanes[k] - 1) * LANE
    private fun laneX(g: Int, lane: Int) = gutterX[g] + GUTTER_MARGIN + lane * LANE
    private fun laneY(k: Int, lane: Int) = chanY[k] + CHANNEL_MARGIN + lane * LANE

    /** Positions in millimetres for the current lane counts; columns and boxes step over the seam bands. */
    private fun place() {
        gutterX = DoubleArray(gridCols + 1)
        colX = DoubleArray(gridCols)
        var x = PAD
        for (c in 0 until gridCols) {
            gutterX[c] = x
            var cx = x + gutterW(c)
            bandHit(cx, cx + COL_W, STEP_X)?.let { cx = it.second }
            colX[c] = cx
            x = cx + COL_W
        }
        gutterX[gridCols] = x
        mapW = x + gutterW(gridCols) + PAD

        chanY = DoubleArray(gridRows + 1)
        var y = PAD
        for (r in 0 until gridRows) {
            chanY[r] = y
            val top = y + channelH(r)
            var bottom = top
            for (c in 0 until gridCols) {
                var cur = top
                cellUnits[c to r]?.forEach { ui ->
                    val u = units[ui]
                    val h = unitHeight(u)
                    check(h <= SAFE_H + 1) { "class map: \"${u.last().box?.name}\" (${n(h)} mm with its title) is taller than the space between two seams" }
                    while (true) { cur = (bandHit(cur, cur + h, STEP_Y) ?: break).second }
                    var yy = cur
                    u.forEach { it.x = colX[c]; it.y = yy; it.col = c; it.row = r; yy += it.h + GAP_TITLE }
                    cur += h + GAP_Y
                    bottom = maxOf(bottom, cur - GAP_Y)
                }
            }
            y = bottom
        }
        chanY[gridRows] = y
        mapH = y + channelH(gridRows) + PAD
    }

    private class Port(val edge: Int, val item: Item, val right: Boolean, val desired: Double, val otherY: Double) {
        var y = 0.0
        val gutter get() = if (right) item.col + 1 else item.col
        val x get() = if (right) item.right else item.x
    }

    private class Seg(val edge: Int, val part: Int, val track: Int, val a0: Double, val a1: Double) {
        var lane = 0
    }

    /** Routes every edge with the current positions and returns the lanes each gutter and channel needs. */
    private fun route(): Pair<IntArray, IntArray> {
        // Ports: the side facing the other end; same column: both on the left.
        val src = arrayOfNulls<Port>(edges.size)
        val dst = arrayOfNulls<Port>(edges.size)
        edges.forEachIndexed { i, e ->
            val a = first[e.from] ?: return@forEachIndexed
            val b = first[e.to] ?: return@forEachIndexed
            val aRight = b.col > a.col
            val bRight = a.col > b.col
            val aY = e.fieldRow?.let { a.fieldY[it] }?.let { a.y + it } ?: (a.y + 5.0)
            src[i] = Port(i, a, aRight, aY, b.y)
            dst[i] = Port(i, b, bRight, b.y + 5.0, a.y)
        }
        // Spread the ports of each side, then make every port's y unique in its gutter (so no two stubs lie on each other).
        val used = HashMap<Int, MutableList<Double>>()
        val itemIndex = java.util.IdentityHashMap<Item, Int>().also { m -> items.forEachIndexed { i, it -> m[it] = i } }
        val sides = (src.filterNotNull() + dst.filterNotNull()).groupBy { itemIndex.getValue(it.item) to it.right }
        val orderedSides = sides.values.sortedWith(compareBy({ it[0].item.y }, { it[0].item.x }, { it[0].right }))
        orderedSides.forEach { ports ->
            val item = ports[0].item
            val top = item.y + 1.0
            val bottom = item.bottom - 1.0
            var prev = Double.NEGATIVE_INFINITY
            ports.sortedWith(compareBy({ it.desired }, { it.otherY }, { it.edge })).forEach { p ->
                val want = maxOf(p.desired, prev + PORT_STEP).coerceIn(top, bottom)
                val taken = used.getOrPut(p.gutter) { mutableListOf() }
                // The nearest free y inside the box: want, want + 0.8, want - 0.8, want + 1.6, ...
                var y = want
                for (k in 0..600) {
                    val cand = want + (if (k % 2 == 1) 1 else -1) * ((k + 1) / 2) * 0.8
                    if (cand < top - 1e-9 || cand > bottom + 1e-9) continue
                    if (taken.none { abs(it - cand) < 0.7 }) { y = cand; break }
                }
                p.y = y
                taken += y
                prev = y
            }
        }
        // Segments: vertical ones in gutters (track = gutter), horizontal ones in channels (track = channel).
        val vSegs = mutableListOf<Seg>()
        val hSegs = mutableListOf<Seg>()
        val channelOf = IntArray(edges.size) { -1 }
        // Longest lines choose their channel first; a channel costs its detour plus how full it already is over the span.
        val load = Array(gridRows + 1) { IntArray(gridCols + 1) }
        val order = edges.indices.filter { src[it] != null && dst[it] != null }
            .sortedWith(compareByDescending<Int> { abs(src[it]!!.gutter - dst[it]!!.gutter) }.thenBy { it })
        order.forEach { i ->
            val p = src[i]!!
            val q = dst[i]!!
            if (p.gutter == q.gutter) {
                vSegs += Seg(i, 0, p.gutter, minOf(p.y, q.y), maxOf(p.y, q.y))
                return@forEach
            }
            val g0 = minOf(p.gutter, q.gutter)
            val g1 = maxOf(p.gutter, q.gutter)
            val r0 = maxOf(0, minOf(p.item.row, q.item.row) - 1)
            val r1 = minOf(gridRows, maxOf(p.item.row, q.item.row) + 2)
            val k = (r0..r1).minWith(compareBy<Int> { kk ->
                val m = chanY[kk] + channelH(kk) / 2
                abs(p.y - m) + abs(q.y - m) + LOAD_COST * (g0..g1).maxOf { load[kk][it] }
            }.thenBy { it })
            for (g in g0..g1) load[k][g]++
            channelOf[i] = k
            val c0 = chanY[k]
            val c1 = chanY[k] + channelH(k)
            vSegs += Seg(i, 0, p.gutter, minOf(p.y, c0), maxOf(p.y, c1))
            vSegs += Seg(i, 2, q.gutter, minOf(q.y, c0), maxOf(q.y, c1))
            hSegs += Seg(i, 1, k, gutterX[g0], gutterX[g1] + gutterW(g1))
        }
        val needG = assignLanes(vSegs, gridCols + 1)
        val needC = assignLanes(hSegs, gridRows + 1)
        val colorOf = laneColors(vSegs + hSegs)
        // Corner points.
        val laneOf = HashMap<Pair<Int, Int>, Int>()
        (vSegs + hSegs).forEach { laneOf[it.edge to it.part] = it.lane }
        routes = edges.indices.mapNotNull { i ->
            val p = src[i] ?: return@mapNotNull null
            val q = dst[i] ?: return@mapNotNull null
            val pts = if (channelOf[i] < 0) {
                val x = laneX(p.gutter, laneOf.getValue(i to 0))
                listOf(p.x to p.y, x to p.y, x to q.y, q.x to q.y)
            } else {
                val xa = laneX(p.gutter, laneOf.getValue(i to 0))
                val yk = laneY(channelOf[i], laneOf.getValue(i to 1))
                val xb = laneX(q.gutter, laneOf.getValue(i to 2))
                listOf(p.x to p.y, xa to p.y, xa to yk, xb to yk, xb to q.y, q.x to q.y)
            }
            Route(edges[i], simplify(pts), colorOf[i])
        }
        return needG to needC
    }

    /**
     * A colour per line, so that lines in neighbouring lanes (with overlapping runs) never share one:
     * a bundle reads like a ribbon cable. Greedy, in edge order, so the result is stable.
     */
    private fun laneColors(segs: List<Seg>): Array<String> {
        val near = HashMap<Int, MutableSet<Int>>()
        segs.groupBy { (if (it.part == 1) 1_000_000 else 0) + it.track }.values.forEach { track ->
            val byLane = track.groupBy { it.lane }
            track.forEach { s ->
                for (dl in -2..2) {
                    if (dl == 0) continue
                    byLane[s.lane + dl]?.forEach { o ->
                        if (o.edge != s.edge && o.a0 < s.a1 + CLEAR && s.a0 < o.a1 + CLEAR) {
                            near.getOrPut(s.edge) { mutableSetOf() } += o.edge
                            near.getOrPut(o.edge) { mutableSetOf() } += s.edge
                        }
                    }
                }
            }
        }
        val pick = IntArray(edges.size) { -1 }
        edges.indices.forEach { i ->
            val taken = near[i].orEmpty().map { pick[it] }.filter { it >= 0 }.toSet()
            pick[i] = LINE_COLORS.indices.firstOrNull { (it + i) % LINE_COLORS.size !in taken }?.let { (it + i) % LINE_COLORS.size } ?: (i % LINE_COLORS.size)
        }
        return Array(edges.size) { LINE_COLORS[pick[it]] }
    }

    /** Interval colouring per track: the lowest lane whose last interval ended [CLEAR] before this one starts. */
    private fun assignLanes(segs: List<Seg>, tracks: Int): IntArray {
        val need = IntArray(tracks)
        segs.groupBy { it.track }.forEach { (track, list) ->
            val ends = mutableListOf<Double>()
            list.sortedWith(compareBy({ it.a0 }, { it.a1 }, { it.edge }, { it.part })).forEach { s ->
                val lane = ends.indexOfFirst { it + CLEAR < s.a0 }.let { if (it < 0) { ends += 0.0; ends.size - 1 } else it }
                ends[lane] = s.a1
                s.lane = lane
            }
            need[track] = ends.size
        }
        return need
    }

    /** Drops repeated points and points in the middle of a straight run. */
    private fun simplify(pts: List<Pair<Double, Double>>): List<Pair<Double, Double>> {
        val out = mutableListOf<Pair<Double, Double>>()
        pts.forEach { p ->
            if (out.isNotEmpty() && abs(out.last().first - p.first) < 1e-6 && abs(out.last().second - p.second) < 1e-6) return@forEach
            if (out.size >= 2) {
                val a = out[out.size - 2]
                val b = out.last()
                val straight = (abs(a.first - b.first) < 1e-6 && abs(b.first - p.first) < 1e-6) ||
                    (abs(a.second - b.second) < 1e-6 && abs(b.second - p.second) < 1e-6)
                if (straight) out.removeAt(out.size - 1)
            }
            out += p
        }
        return out
    }

    private fun groupRank(g: String) = when {
        g == SEAM_GROUP -> 3
        g.startsWith("shared") -> 0
        g.startsWith("composeApp · data") -> 1
        else -> 2
    }

    /** Package groups as a chain: each next group is the one with the most lines to the one before. */
    private fun orderGroups(): List<String> {
        val all = boxes.map { it.group }.distinct().sortedWith(compareBy({ groupRank(it) }, { it }))
        if (all.isEmpty()) return all
        val weight = HashMap<Pair<String, String>, Int>()
        edges.forEach { e ->
            val a = boxByKey.getValue(e.from).group
            val b = boxByKey.getValue(e.to).group
            if (a != b) { weight.merge(a to b, 1, Int::plus); weight.merge(b to a, 1, Int::plus) }
        }
        val out = mutableListOf(all.first())
        val left = all.drop(1).toMutableList()
        while (left.isNotEmpty()) {
            val last = out.last()
            val next = left.maxWith(compareBy<String> { weight[last to it] ?: 0 }.thenByDescending { all.indexOf(it) })
            out += next
            left -= next
        }
        return out
    }

    /** Boxes of one group: the most connected first, then always the one with the most lines to those already placed. */
    private fun orderBoxes(inGroup: List<CmBox>, degree: Map<String, Int>): List<CmBox> {
        val base = inGroup.sortedWith(compareBy({ it.file.path }, { if (it.stereotype == "file") 1 else 0 }, { it.line }, { it.name }))
        if (base.isEmpty()) return base
        val index = base.withIndex().associate { it.value.key to it.index }
        val links = HashMap<String, MutableList<String>>()
        edges.forEach { e ->
            if (e.from in index && e.to in index) {
                links.getOrPut(e.from) { mutableListOf() } += e.to
                links.getOrPut(e.to) { mutableListOf() } += e.from
            }
        }
        val score = HashMap<String, Int>()
        val out = mutableListOf<CmBox>()
        val left = base.toMutableList()
        var next = base.maxWith(compareBy<CmBox> { degree[it.key] ?: 0 }.thenByDescending { index.getValue(it.key) })
        while (true) {
            out += next
            left -= next
            links[next.key]?.forEach { score.merge(it, 1, Int::plus) }
            if (left.isEmpty()) break
            next = left.maxWith(compareBy<CmBox> { score[it.key] ?: 0 }.thenByDescending { index.getValue(it.key) })
        }
        return out
    }

    private fun titleItem(group: String, gi: Int): Item {
        val lines = hardWrap(group, TITLE_FONT, COL_W).take(2)
        val w = lines.maxOf { AT.textWidth(it, TITLE_FONT) }
        return Item(null, gi, lines, null, emptyList(), w, lines.size * TITLE_FONT * 1.25 + 1.5)
    }

    /** The box as one item, or several when it is taller than a sheet's safe area. Tall enough for its ports. */
    private fun boxItems(b: CmBox, gi: Int, ports: Int): List<Item> {
        val stereo = b.stereotype?.let { "«$it»" }
        val entryRows = b.entries.flatMap { rows(CmLine(it)) }
        val fieldRows = b.fields.map { rows(it) }
        val sections = listOf(entryRows, fieldRows.flatten(), b.methods.flatMap { rows(it) }).filter { it.isNotEmpty() }
        val minH = minOf(SPLIT_H, 2.0 + ports * PORT_STEP)
        fun build(name: String, secs: List<List<Row>>, fieldY: Map<Int, Double>, firstPart: Boolean): Item {
            val titleLines = hardWrap(name, NAME_FONT, BOX_TEXT_W)
            val textW = (titleLines.map { AT.textWidth(it, NAME_FONT) } + listOfNotNull(stereo?.let { AT.textWidth(it, MEMBER_FONT) }) +
                secs.flatten().map { AT.textWidth(it.text, MEMBER_FONT) + if (it.indent) INDENT else 0.0 }).maxOrNull() ?: 0.0
            val w = maxOf(MIN_BOX_W, textW + 2 * BOX_PAD)
            var h = headerHeight(titleLines.size, stereo != null) + secs.sumOf { sectionHeight(it.size) }
            if (firstPart) h = maxOf(h, minH)
            return Item(b, gi, titleLines, stereo, secs, w, h, fieldY)
        }
        // Where each field's first row sits, for lines that start at their field.
        val header = headerHeight(hardWrap(b.name, NAME_FONT, BOX_TEXT_W).size, stereo != null)
        val fieldsTop = header + (if (entryRows.isNotEmpty()) sectionHeight(entryRows.size) else 0.0) + SECTION_PAD
        var before = 0
        val fieldY = fieldRows.withIndex().associate { (i, r) -> (i to fieldsTop + before * LINE_H + LINE_H * 0.55).also { before += r.size } }
        val whole = build(b.name, sections, fieldY, firstPart = true)
        if (whole.h <= SPLIT_H) return listOf(whole)
        // Split row by row; every part repeats the header.
        val partHeader = headerHeight(1, stereo != null) + 2
        val parts = mutableListOf<List<List<Row>>>()
        var cur = mutableListOf<List<Row>>()
        var curH = partHeader
        sections.forEach { sec ->
            var rowsLeft = sec
            while (rowsLeft.isNotEmpty()) {
                val room = ((SPLIT_H - curH - 2 * SECTION_PAD) / LINE_H).toInt()
                if (room <= 0) { parts += cur; cur = mutableListOf(); curH = partHeader; continue }
                val take = rowsLeft.take(room)
                cur += take
                curH += sectionHeight(take.size)
                rowsLeft = rowsLeft.drop(take.size)
            }
        }
        if (cur.isNotEmpty()) parts += cur
        return parts.mapIndexed { i, secs -> build("${b.name} (${i + 1}/${parts.size})", secs, emptyMap(), firstPart = i == 0) }
    }

    private fun rows(l: CmLine): List<Row> =
        hardWrap(VISIBILITY_SPACE.replace(l.text, "$1$NBSP"), MEMBER_FONT, BOX_TEXT_W).mapIndexed { i, s -> Row(s, l.italic, l.underline, indent = i > 0) }

    override val assemblyNotes: List<String>
        get() = listOf(
            "Every box is a class, interface, object or enum: name, then fields, then functions. «file» boxes hold one file's " +
                "top-level functions and properties; «expect» boxes are platform seams with their actual source sets.",
            "+ public, - private, # protected, ~ internal. Italic: @Composable. Underlined: in a companion object.",
            "Lines: solid with a hollow triangle = inherits or implements; solid with an open arrow = has a field of that type " +
                "(it starts at that field); dashed = uses it (constructor or function parameter, return type). A dot marks where a line starts.",
            "Lines run only in the gaps between boxes, each in its own lane, and never under a box. Where two lines cross, " +
                "the upper one has a white edge, so you can see which way each goes.",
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
        addAll(lineProblems())
    }

    /** Lines that are missing, run through a box, or share a track with another line. */
    fun lineProblems(): List<String> = buildList {
        if (routes.size != edges.size) add("${edges.size - routes.size} line(s) not drawn")
        fun name(r: Route) = boxByKey[r.edge.from]?.name + " → " + boxByKey[r.edge.to]?.name
        class S(val r: Route, val x0: Double, val y0: Double, val x1: Double, val y1: Double)
        val segs = routes.flatMap { r -> r.points.zipWithNext { a, b -> S(r, minOf(a.first, b.first), minOf(a.second, b.second), maxOf(a.first, b.first), maxOf(a.second, b.second)) } }
        val eps = 0.05
        val boxesByTop = items.sortedBy { it.y }
        segs.forEach { s ->
            boxesByTop.forEach { it2 ->
                if (it2.y > s.y1) return@forEach
                if (s.x1 > it2.x + eps && s.x0 < it2.right - eps && s.y1 > it2.y + eps && s.y0 < it2.bottom - eps) {
                    add("line ${name(s.r)} runs through \"${it2.box?.name ?: it2.title[0]}\"")
                }
            }
        }
        fun overlaps(list: List<S>, horizontal: Boolean) {
            val byTrack = list.groupBy { Math.round((if (horizontal) it.y0 else it.x0) * 1000) }
            byTrack.values.forEach { track ->
                val sorted = track.sortedBy { if (horizontal) it.x0 else it.y0 }
                for (i in sorted.indices) for (j in i + 1 until sorted.size) {
                    val a = sorted[i]
                    val b = sorted[j]
                    val aEnd = if (horizontal) a.x1 else a.y1
                    val bStart = if (horizontal) b.x0 else b.y0
                    if (bStart >= aEnd - eps) break
                    if (a.r !== b.r) add("lines ${name(a.r)} and ${name(b.r)} share a track")
                }
            }
        }
        overlaps(segs.filter { abs(it.y0 - it.y1) < 1e-6 && it.x1 - it.x0 > eps }, horizontal = true)
        overlaps(segs.filter { abs(it.x0 - it.x1) < 1e-6 && it.y1 - it.y0 > eps }, horizontal = false)
    }

    override fun drawing(clip: DoubleArray?): String = buildString {
        fun visible(x0: Double, y0: Double, x1: Double, y1: Double) =
            clip == null || (x1 >= clip[0] - 2 && x0 <= clip[2] + 2 && y1 >= clip[1] - 2 && y0 <= clip[3] + 2)
        // Lines first, each with a white halo, so at a crossing the upper line keeps a clean edge.
        append("<g fill=\"none\" stroke-linejoin=\"round\" stroke-linecap=\"round\">")
        routes.forEach { r ->
            val pts = r.points
            if (!visible(pts.minOf { it.first }, pts.minOf { it.second }, pts.maxOf { it.first }, pts.maxOf { it.second })) return@forEach
            val a = first[r.edge.from] ?: return@forEach
            val color = r.color
            val d = roundedPath(pts)
            append("<g class=\"edge\" data-from=\"").append(xml(boxByKey[r.edge.from]?.name ?: "")).append("\" data-to=\"").append(xml(boxByKey[r.edge.to]?.name ?: "")).append("\">")
            append("<path d=\"").append(d).append("\" stroke=\"#fff\" stroke-width=\"1\"/>")
            append("<path d=\"").append(d).append("\" stroke=\"").append(color).append("\" stroke-width=\"0.3\"")
            if (r.edge.kind == CmEdgeKind.USES) append(" stroke-dasharray=\"1.4 0.9\"")
            append("/>")
            append("<g stroke=\"").append(color).append("\" stroke-width=\"0.3\">").append(arrowHead(pts[pts.size - 2], pts.last(), r.edge.kind)).append("</g>")
            append("<circle cx=\"").append(n(pts[0].first)).append("\" cy=\"").append(n(pts[0].second)).append("\" r=\"0.55\" fill=\"").append(color).append("\" stroke=\"none\"/>")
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
            append("<rect data-box=\"").append(xml(p.box.name)).append("\" x=\"").append(n(p.x)).append("\" y=\"").append(n(p.y)).append("\" width=\"").append(n(p.w)).append("\" height=\"").append(n(p.h))
                .append("\" fill=\"#fff\" stroke=\"#444\" stroke-width=\"0.3\"/>")
            append("<rect x=\"").append(n(p.x)).append("\" y=\"").append(n(p.y)).append("\" width=\"").append(n(p.w)).append("\" height=\"").append(n(hh))
                .append("\" fill=\"").append(color).append("\" fill-opacity=\"0.16\" stroke=\"#444\" stroke-width=\"0.3\" pointer-events=\"none\"/>")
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

    /** An orthogonal path through [pts] with small rounded corners. */
    private fun roundedPath(pts: List<Pair<Double, Double>>): String = buildString {
        append('M').append(n(pts[0].first)).append(' ').append(n(pts[0].second))
        for (i in 1 until pts.size - 1) {
            val (px, py) = pts[i - 1]
            val (cx, cy) = pts[i]
            val (nx, ny) = pts[i + 1]
            val r = minOf(0.6, hypot(cx - px, cy - py) / 2, hypot(nx - cx, ny - cy) / 2)
            fun toward(ax: Double, ay: Double): Pair<Double, Double> {
                val len = hypot(ax - cx, ay - cy)
                return if (len < 1e-9) cx to cy else (cx + (ax - cx) / len * r) to (cy + (ay - cy) / len * r)
            }
            val (sx, sy) = toward(px, py)
            val (ex, ey) = toward(nx, ny)
            append(" L").append(n(sx)).append(' ').append(n(sy))
            append(" Q").append(n(cx)).append(' ').append(n(cy)).append(' ').append(n(ex)).append(' ').append(n(ey))
        }
        append(" L").append(n(pts.last().first)).append(' ').append(n(pts.last().second))
    }

    private fun arrowHead(from: Pair<Double, Double>, tip: Pair<Double, Double>, kind: CmEdgeKind): String {
        val dx = tip.first - from.first
        val dy = tip.second - from.second
        val len = sqrt(dx * dx + dy * dy)
        if (len < 0.01) return ""
        val ux = dx / len
        val uy = dy / len
        val size = if (kind == CmEdgeKind.INHERITS) 2.6 else 2.2
        val bx = tip.first - ux * size
        val by = tip.second - uy * size
        val half = size * 0.5
        val l = (bx - uy * half) to (by + ux * half)
        val r = (bx + uy * half) to (by - ux * half)
        return if (kind == CmEdgeKind.INHERITS) {
            "<path d=\"M${n(l.first)} ${n(l.second)} L${n(tip.first)} ${n(tip.second)} L${n(r.first)} ${n(r.second)} Z\" fill=\"#fff\"/>"
        } else {
            "<path d=\"M${n(l.first)} ${n(l.second)} L${n(tip.first)} ${n(tip.second)} L${n(r.first)} ${n(r.second)}\"/>"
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

        /** Boxes taller than this are split, so a part plus its group title (up to two lines) fits between two seams. */
        const val SPLIT_H = SAFE_H - 24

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
            val rowOf = HashMap<Pair<String, String>, Int>()
            boxes.forEach { b ->
                fun add(names: List<String>, kind: CmEdgeKind) = names.forEach { nm ->
                    val target = resolve(nm, b) ?: return@forEach
                    if (target === b) return@forEach
                    val key = b.key to target.key
                    val old = best[key]
                    if (old == null || kind.ordinal < old.ordinal) best[key] = kind
                    if (kind == CmEdgeKind.HAS) b.fieldRowOf[nm]?.let { rowOf.putIfAbsent(key, it) }
                }
                add(b.supertypes, CmEdgeKind.INHERITS)
                add(b.fieldTypes, CmEdgeKind.HAS)
                add(b.useTypes, CmEdgeKind.USES)
            }
            return best.map { (k, v) -> CmEdge(k.first, k.second, v, if (v == CmEdgeKind.HAS) rowOf[k] else null) }.sortedWith(compareBy({ it.kind }, { it.from }, { it.to }))
        }
    }
}
