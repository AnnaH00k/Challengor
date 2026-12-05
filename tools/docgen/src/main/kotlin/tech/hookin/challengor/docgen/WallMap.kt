package tech.hookin.challengor.docgen

/**
 * The mind map, fully expanded, laid out as a horizontal tree with the root in the middle (the main branches
 * split between its right and left side, so the map is less tall). [TiledPoster] cuts it into A4 tiles.
 *
 * No label is ever cut: the layout keeps every label box out of the "no-text bands" around the tile seams
 * (the overlap strip plus [SAFE] mm on both sides), so only connection lines cross from one sheet to the next.
 * [problems] checks this, and that no labels overlap.
 */
class WallMap(val root: Node) : TiledPoster("Challengor wall map") {
    /** A laid-out node; [side] is 1 right of the root, -1 left of it, 0 for the root. */
    class Placed(
        val node: Node, var x: Double, var y: Double, val width: Double, val font: Double, val depth: Int, val branch: Int, val side: Int,
        /** The label, wrapped to at most [MAX_LABEL_W] mm per line; [y] is the first line's baseline. */
        val lines: List<String> = listOf(node.label),
    ) {
        var parent: Placed? = null
        val children = mutableListOf<Placed>()

        /** Distance from the root's edge, before the root's position is known. */
        var rel: Double = x

        /** The last line's baseline; the underline and the connections sit just below it. */
        val lastY get() = y + extraHeight(lines.size, font)
        val top get() = y - font
        val bottom get() = lastY + UNDERLINE + TEXT_BELOW
        val right get() = x + width
    }

    val placed = mutableListOf<Placed>()
    override val width: Double
    override val height: Double

    init {
        var cursorY = 0.0
        fun fontOf(depth: Int) = when (depth) { 0 -> 8.0; 1 -> 5.0; 2 -> 4.0; else -> LEAF_FONT }

        // Tidy tree per side: leaves are stacked top to bottom, each parent is centred on its children.
        // y is final (page) coordinates, so labels can step over the seams between tile rows;
        // x is first the distance from the root's edge and is turned into a position below.
        fun layout(n: Node, depth: Int, x: Double, branch: Int, side: Int): Placed {
            val font = fontOf(depth)
            val lines = wrap(n.label, font, MAX_LABEL_W)
            val w = lines.maxOf { textWidth(it, font) } + 2 * TEXT_PAD
            val extra = extraHeight(lines.size, font)
            if (n.children.isEmpty()) {
                // A leaf whose box would touch a seam starts right after it.
                while (true) {
                    val band = bandHit(cursorY, cursorY + font + extra + UNDERLINE + TEXT_BELOW, STEP_Y) ?: break
                    cursorY = band.second
                }
                val p = Placed(n, x, cursorY + font, w, font, depth, branch, side, lines)
                cursorY += rowHeight(font) + extra
                placed += p
                return p
            }
            val startY = cursorY
            val kids = n.children.mapIndexed { i, c ->
                if (depth == 1 && i > 0 && c.children.isNotEmpty()) cursorY += GROUP_GAP
                layout(c, depth + 1, x + w + GAP_X, branch, side)
            }
            // Centred on the children (by its underline), but never above this subtree's first row.
            var y = maxOf((kids.first().lastY + kids.last().lastY) / 2 - extra, startY + font)
            val band = bandHit(y - font, y + extra + UNDERLINE + TEXT_BELOW, STEP_Y)
            if (band != null) {
                // Off the seam, but still within this subtree's own rows, so it can't meet another label.
                val up = band.first - extra - UNDERLINE - TEXT_BELOW
                val down = band.second + font
                val upFits = up - font >= startY
                y = if (upFits && y - up <= down - y) up else down
            }
            // A label taller than its children's rows makes room below it before the next subtree starts.
            cursorY = maxOf(cursorY, y + extra + UNDERLINE + TEXT_BELOW + GROUP_GAP)
            val p = Placed(n, x, y, w, font, depth, branch, side, lines)
            kids.forEach { it.parent = p; p.children += it }
            placed += p
            return p
        }

        // Measure each main branch, then give the tallest ones first to the shorter side (ties go right),
        // so both sides end up about as tall. Each side keeps the branches' original order.
        val heights = root.children.map { c ->
            cursorY = 0.0
            val mark = placed.size
            layout(c, 1, 0.0, 0, 1)
            while (placed.size > mark) placed.removeAt(placed.size - 1)
            cursorY
        }
        val sides = IntArray(root.children.size)
        var rightSum = 0.0
        var leftSum = 0.0
        heights.indices.sortedWith(compareByDescending<Int> { heights[it] }.thenBy { it }).forEach { i ->
            if (rightSum <= leftSum) { sides[i] = 1; rightSum += heights[i] + BRANCH_GAP } else { sides[i] = -1; leftSum += heights[i] + BRANCH_GAP }
        }

        class Side(val top: List<Placed>, val nodes: List<Placed>, val height: Double)
        fun layoutSide(side: Int, startY: Double): Side {
            val mark = placed.size
            cursorY = startY
            val top = mutableListOf<Placed>()
            root.children.forEachIndexed { i, c ->
                if (sides[i] != side) return@forEachIndexed
                if (top.isNotEmpty()) cursorY += BRANCH_GAP
                top += layout(c, 1, 0.0, i, side)
            }
            return Side(top, placed.subList(mark, placed.size).toList(), cursorY - startY)
        }
        fun drop(s: Side) { placed.removeAll(s.nodes.toSet()) }

        var right = layoutSide(1, PAD)
        var left = layoutSide(-1, PAD)
        // The shorter side is laid out again, centred against the taller one (in page coordinates, so it
        // also steps over the seams where they really are).
        if (left.height < right.height && left.nodes.isNotEmpty()) {
            drop(left); left = layoutSide(-1, PAD + (right.height - left.height) / 2)
        } else if (right.height < left.height && right.nodes.isNotEmpty()) {
            drop(right); right = layoutSide(1, PAD + (left.height - right.height) / 2)
        }
        val bottom = (right.nodes + left.nodes).maxOfOrNull { it.bottom } ?: PAD
        val h = bottom - PAD

        val rootFont = fontOf(0)
        val rootW = textWidth(root.label, rootFont) + 2 * TEXT_PAD
        var rootY = maxOf(PAD + h / 2, PAD + rootFont)
        bandHit(rootY - rootFont, rootY + UNDERLINE + TEXT_BELOW, STEP_Y)?.let { rootY = it.second + rootFont }
        val rootP = Placed(root, 0.0, rootY, rootW, rootFont, 0, -1, 0)
        (right.top + left.top).forEach { it.parent = rootP; rootP.children += it }
        right.nodes.forEach { it.rel = it.x }
        left.nodes.forEach { it.rel = it.x }

        // Columns: place both sides around the root, then push any label touching a seam (and the rest of its
        // branch further out) past it. Where the root stands decides which labels meet a seam, and the seams
        // repeat every STEP_X, so try root positions across one such period (after the first that keeps the
        // left side on the page) and keep the narrowest map.
        val sideNodes = (right.nodes + left.nodes).sortedBy { it.depth }
        fun shiftBranch(p: Placed, dx: Double) { p.x += dx; p.children.forEach { shiftBranch(it, dx) } }
        fun place(rootX: Double): Double? {
            if (bandHit(rootX, rootX + rootW, STEP_X) != null) return null
            rootP.x = rootX
            right.nodes.forEach { it.x = rootX + rootW + GAP_X * 2 + it.rel }
            left.nodes.forEach { it.x = rootX - GAP_X * 2 - it.rel - it.width }
            sideNodes.forEach { p ->
                val band = bandHit(p.x, p.right, STEP_X) ?: return@forEach
                if (p.side > 0) shiftBranch(p, band.second - p.x) else shiftBranch(p, band.first - p.right)
            }
            if ((left.nodes.minOfOrNull { it.x } ?: PAD) < PAD) return null
            return maxOf(rootX + rootW, sideNodes.maxOfOrNull { it.right } ?: 0.0)
        }
        val baseX = PAD + (left.nodes.maxOfOrNull { it.rel + it.width } ?: 0.0) + if (left.nodes.isEmpty()) 0.0 else GAP_X * 2
        var bestX = baseX
        var bestRight = Double.MAX_VALUE
        var firstValid: Double? = null
        var t = 0.0
        while (t <= SEARCH_LIMIT * STEP_X && (firstValid == null || t <= firstValid + STEP_X)) {
            val r = place(baseX + t)
            if (r != null) {
                if (firstValid == null) firstValid = t
                if (r < bestRight - 0.01) { bestRight = r; bestX = baseX + t }
            }
            t += SEARCH_STEP
        }
        place(bestX)
        placed += rootP
        placed.sortWith(compareBy({ it.depth }, { it.y }, { it.x }))
        width = placed.maxOf { it.right } + PAD
        height = placed.maxOf { it.bottom } + PAD
    }

    /** Labels touching a seam band (the overlap strip plus [SAFE] mm), too close to the edge, or overlapping. */
    override fun contentProblems(): List<String> = buildList {
        placed.forEach { p ->
            bandHit(p.x, p.right, STEP_X)?.let { add("\"${p.node.label}\" touches the seam between tile columns at x ${n(it.first)}–${n(it.second)}") }
            bandHit(p.top, p.bottom, STEP_Y)?.let { add("\"${p.node.label}\" touches the seam between tile rows at y ${n(it.first)}–${n(it.second)}") }
            if (p.x < SAFE || p.top < SAFE) add("\"${p.node.label}\" is too close to the map's edge")
        }
        val byTop = placed.sortedBy { it.top }
        for (i in byTop.indices) {
            val a = byTop[i]
            for (j in i + 1 until byTop.size) {
                val b = byTop[j]
                if (b.top >= a.bottom) break
                if (a.x < b.right && b.x < a.right) add("\"${a.node.label}\" and \"${b.node.label}\" overlap")
            }
        }
    }

    /** The map drawing, optionally only the parts that touch [clip] (x0, y0, x1, y1). */
    override fun drawing(clip: DoubleArray?): String = buildString {
        fun visible(x0: Double, y0: Double, x1: Double, y1: Double) =
            clip == null || (x1 >= clip[0] - 2 && x0 <= clip[2] + 2 && y1 >= clip[1] - 2 && y0 <= clip[3] + 2)
        append("<g fill=\"none\" stroke-linecap=\"round\">")
        placed.forEach { p ->
            val parent = p.parent ?: return@forEach
            // Right of the root: from the parent's right end to the child's left end; mirrored on the left.
            val x1 = if (p.side >= 0) parent.right else parent.x
            val y1 = parent.lastY + UNDERLINE
            val x2 = if (p.side >= 0) p.x else p.right
            val y2 = p.lastY + UNDERLINE
            if (!visible(minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2))) return@forEach
            val mx = (x1 + x2) / 2
            append("<path d=\"M").append(n(x1)).append(' ').append(n(y1)).append(" C").append(n(mx)).append(' ').append(n(y1))
                .append(' ').append(n(mx)).append(' ').append(n(y2)).append(' ').append(n(x2)).append(' ').append(n(y2))
                .append("\" stroke=\"").append(colorOf(p)).append("\" stroke-width=\"").append(n(strokeOf(p.depth))).append("\"/>")
        }
        append("</g>")
        placed.forEach { p ->
            if (!visible(p.x, p.top, p.right, p.bottom)) return@forEach
            append("<line x1=\"").append(n(p.x)).append("\" y1=\"").append(n(p.lastY + UNDERLINE)).append("\" x2=\"").append(n(p.right))
                .append("\" y2=\"").append(n(p.lastY + UNDERLINE)).append("\" stroke=\"").append(colorOf(p)).append("\" stroke-width=\"")
                .append(n(strokeOf(p.depth + 1))).append("\"/>")
            append("<text x=\"").append(n(p.x + TEXT_PAD)).append("\" y=\"").append(n(p.y)).append("\" font-size=\"").append(n(p.font)).append('"')
            if (p.depth <= 1) append(" font-weight=\"bold\"")
            append('>')
            if (p.lines.size == 1) append(xml(p.lines[0]))
            else p.lines.forEachIndexed { i, l ->
                append("<tspan x=\"").append(n(p.x + TEXT_PAD)).append("\" dy=\"").append(if (i == 0) "0" else n(p.font * LINE)).append("\">")
                    .append(xml(l)).append("</tspan>")
            }
            append("</text>")
        }
    }

    private fun colorOf(p: Placed): String = if (p.branch < 0) "#1f2c13" else PALETTE[p.branch % PALETTE.size]
    private fun strokeOf(depth: Int) = when (depth) { 0, 1 -> 0.9; 2 -> 0.6; else -> 0.35 }

    companion object {
        const val TEXT_PAD = 1.0
        const val GAP_X = 9.0
        const val PAD = 6.0
        const val BRANCH_GAP = 8.0
        const val GROUP_GAP = 2.0
        const val UNDERLINE = 1.2

        /** Below the underline: its stroke and a little air. */
        const val TEXT_BELOW = 0.5


        /** Root positions are tried every SEARCH_STEP mm, at most SEARCH_LIMIT tile widths to the right. */
        const val SEARCH_STEP = 0.5
        const val SEARCH_LIMIT = 6

        /** Longer labels are wrapped onto more lines, so a label that meets a seam needs only a short jump. */
        const val MAX_LABEL_W = 70.0

        /** Line spacing of wrapped labels, as a share of the font size. */
        const val LINE = 1.2

        fun rowHeight(font: Double) = font * 1.75

        /** How much taller than one line a label of [lines] lines is. */
        fun extraHeight(lines: Int, font: Double) = (lines - 1) * font * LINE
    }
}
