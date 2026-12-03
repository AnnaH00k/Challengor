package tech.hookin.challengor.docgen

import java.util.Locale

/**
 * The mind map, fully expanded, laid out as a horizontal tree with the root in the middle (the main branches
 * split between its right and left side, so the map is less tall) and cut into A4 tiles
 * for printing and gluing on a wall. All lengths are millimetres on paper; 1 SVG unit = 1 mm.
 *
 * Every tile is a portrait A4 page with an 8 mm margin. Its printed area shows a window of the map that is
 * [OVERLAP] mm wider and taller than the step between tiles, so each sheet carries a shaded strip that the
 * next sheet (to the right or below) is laid over. Labels like `B3` (column letter, row number) and arrows
 * naming the neighbours sit in the margin.
 */
class WallMap(val root: Node) {
    /** A laid-out node; [side] is 1 right of the root, -1 left of it, 0 for the root. */
    class Placed(val node: Node, var x: Double, var y: Double, val width: Double, val font: Double, val depth: Int, val branch: Int, val side: Int) {
        var parent: Placed? = null
    }

    val placed = mutableListOf<Placed>()
    val width: Double
    val height: Double
    val cols: Int
    val rows: Int

    init {
        var cursorY = 0.0
        fun fontOf(depth: Int) = when (depth) { 0 -> 8.0; 1 -> 5.0; 2 -> 4.0; else -> LEAF_FONT }
        // Tidy tree per side: leaves are stacked top to bottom, each parent is centred on its children.
        // x is first the distance from the root's edge; it is turned into a position below.
        fun layout(n: Node, depth: Int, x: Double, branch: Int, side: Int): Placed {
            val font = fontOf(depth)
            val w = textWidth(n.label, font) + 2 * TEXT_PAD
            if (n.children.isEmpty()) {
                val p = Placed(n, x, cursorY + font, w, font, depth, branch, side)
                cursorY += rowHeight(font)
                placed += p
                return p
            }
            val startY = cursorY
            val kids = n.children.mapIndexed { i, c ->
                if (depth == 1 && i > 0 && c.children.isNotEmpty()) cursorY += GROUP_GAP
                layout(c, depth + 1, x + w + GAP_X, branch, side)
            }
            val y = maxOf((kids.first().y + kids.last().y) / 2, startY + font)
            val p = Placed(n, x, y, w, font, depth, branch, side)
            kids.forEach { it.parent = p }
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
        fun layoutSide(side: Int): Pair<List<Placed>, Double> {
            cursorY = 0.0
            val top = mutableListOf<Placed>()
            root.children.forEachIndexed { i, c ->
                if (sides[i] != side) return@forEachIndexed
                if (top.isNotEmpty()) cursorY += BRANCH_GAP
                top += layout(c, 1, 0.0, i, side)
            }
            return top to cursorY
        }
        val before = placed.size
        val (rightTop, rightH) = layoutSide(1)
        val rightNodes = placed.subList(before, placed.size).toList()
        val (leftTop, leftH) = layoutSide(-1)
        val leftNodes = placed.subList(before + rightNodes.size, placed.size).toList()
        val h = maxOf(rightH, leftH)
        val rootFont = fontOf(0)
        val rootW = textWidth(root.label, rootFont) + 2 * TEXT_PAD
        val leftWidth = leftNodes.maxOfOrNull { it.x + it.width } ?: 0.0
        val rootX = PAD + leftWidth + if (leftNodes.isEmpty()) 0.0 else GAP_X * 2
        val rootP = Placed(root, rootX, PAD + h / 2, rootW, rootFont, 0, -1, 0)
        rightNodes.forEach { it.x = rootX + rootW + GAP_X * 2 + it.x; it.y += PAD + (h - rightH) / 2 }
        leftNodes.forEach { it.x = rootX - GAP_X * 2 - it.x - it.width; it.y += PAD + (h - leftH) / 2 }
        (rightTop + leftTop).forEach { it.parent = rootP }
        placed += rootP
        placed.sortWith(compareBy({ it.depth }, { it.y }, { it.x }))
        width = placed.maxOf { it.x + it.width } + PAD
        height = h + 2 * PAD
        cols = maxOf(1, Math.ceil((width - OVERLAP) / STEP_X).toInt())
        rows = maxOf(1, Math.ceil((height - OVERLAP) / STEP_Y).toInt())
    }

    val tileCount get() = cols * rows

    fun label(col: Int, row: Int): String = columnName(col) + (row + 1)

    /** The map drawing, optionally only the parts that touch [clip] (x0, y0, x1, y1). */
    fun drawing(clip: DoubleArray? = null): String = buildString {
        fun visible(x0: Double, y0: Double, x1: Double, y1: Double) =
            clip == null || (x1 >= clip[0] - 2 && x0 <= clip[2] + 2 && y1 >= clip[1] - 2 && y0 <= clip[3] + 2)
        append("<g fill=\"none\" stroke-linecap=\"round\">")
        placed.forEach { p ->
            val parent = p.parent ?: return@forEach
            // Right of the root: from the parent's right end to the child's left end; mirrored on the left.
            val x1 = if (p.side >= 0) parent.x + parent.width else parent.x
            val y1 = parent.y + UNDERLINE
            val x2 = if (p.side >= 0) p.x else p.x + p.width
            val y2 = p.y + UNDERLINE
            if (!visible(minOf(x1, x2), minOf(y1, y2), maxOf(x1, x2), maxOf(y1, y2))) return@forEach
            val mx = (x1 + x2) / 2
            append("<path d=\"M").append(n(x1)).append(' ').append(n(y1)).append(" C").append(n(mx)).append(' ').append(n(y1))
                .append(' ').append(n(mx)).append(' ').append(n(y2)).append(' ').append(n(x2)).append(' ').append(n(y2))
                .append("\" stroke=\"").append(colorOf(p)).append("\" stroke-width=\"").append(n(strokeOf(p.depth))).append("\"/>")
        }
        append("</g>")
        placed.forEach { p ->
            if (!visible(p.x, p.y - p.font, p.x + p.width, p.y + UNDERLINE)) return@forEach
            append("<line x1=\"").append(n(p.x)).append("\" y1=\"").append(n(p.y + UNDERLINE)).append("\" x2=\"").append(n(p.x + p.width))
                .append("\" y2=\"").append(n(p.y + UNDERLINE)).append("\" stroke=\"").append(colorOf(p)).append("\" stroke-width=\"")
                .append(n(strokeOf(p.depth + 1))).append("\"/>")
            append("<text x=\"").append(n(p.x + TEXT_PAD)).append("\" y=\"").append(n(p.y)).append("\" font-size=\"").append(n(p.font)).append('"')
            if (p.depth <= 1) append(" font-weight=\"bold\"")
            append('>').append(xml(p.node.label)).append("</text>")
        }
    }

    /** The whole map as one SVG, for the "Export SVG" button. */
    fun fullSvg(): String = buildString {
        append(svgOpen(width, height))
        append("<rect width=\"100%\" height=\"100%\" fill=\"#fff\"/>")
        append(drawing())
        append("</svg>\n")
    }

    /** One A4 tile. */
    fun tileSvg(col: Int, row: Int): String = buildString {
        val x0 = col * STEP_X
        val y0 = row * STEP_Y
        append(svgOpen(PAGE_W, PAGE_H))
        append("<rect width=\"100%\" height=\"100%\" fill=\"#fff\"/>")
        val id = "c" + label(col, row)
        append("<defs><clipPath id=\"").append(id).append("\"><rect x=\"").append(n(MARGIN)).append("\" y=\"").append(n(MARGIN))
            .append("\" width=\"").append(n(VIEW_W)).append("\" height=\"").append(n(VIEW_H)).append("\"/></clipPath></defs>")
        // Overlap strips (right and bottom): the neighbour is laid over them.
        if (col < cols - 1) append("<rect x=\"").append(n(MARGIN + STEP_X)).append("\" y=\"").append(n(MARGIN)).append("\" width=\"")
            .append(n(OVERLAP)).append("\" height=\"").append(n(VIEW_H)).append("\" fill=\"#eef1ea\"/>")
        if (row < rows - 1) append("<rect x=\"").append(n(MARGIN)).append("\" y=\"").append(n(MARGIN + STEP_Y)).append("\" width=\"")
            .append(n(VIEW_W)).append("\" height=\"").append(n(OVERLAP)).append("\" fill=\"#eef1ea\"/>")
        append("<g clip-path=\"url(#").append(id).append(")\"><g transform=\"translate(").append(n(MARGIN - x0)).append(' ').append(n(MARGIN - y0)).append(")\">")
        append(drawing(doubleArrayOf(x0, y0, x0 + VIEW_W, y0 + VIEW_H)))
        append("</g></g>")
        // Dashed lines where the overlap strip starts: the edge of the sheet laid on top goes here.
        append("<g stroke=\"#9aa38f\" stroke-width=\"0.2\" stroke-dasharray=\"1.5 1.5\">")
        if (col < cols - 1) append("<line x1=\"").append(n(MARGIN + STEP_X)).append("\" y1=\"").append(n(MARGIN)).append("\" x2=\"")
            .append(n(MARGIN + STEP_X)).append("\" y2=\"").append(n(MARGIN + VIEW_H)).append("\"/>")
        if (row < rows - 1) append("<line x1=\"").append(n(MARGIN)).append("\" y1=\"").append(n(MARGIN + STEP_Y)).append("\" x2=\"")
            .append(n(MARGIN + VIEW_W)).append("\" y2=\"").append(n(MARGIN + STEP_Y)).append("\"/>")
        append("</g>")
        // Cut marks at the corners of the printed area (cut the left and top margin off, keep the overlap).
        append("<g stroke=\"#000\" stroke-width=\"0.25\">")
        val l = MARGIN
        val t = MARGIN
        val r = MARGIN + VIEW_W
        val b = MARGIN + VIEW_H
        listOf(l to t, r to t, l to b, r to b).forEach { (cx, cy) ->
            val dx = if (cx == l) -1 else 1
            val dy = if (cy == t) -1 else 1
            append("<line x1=\"").append(n(cx + dx * 1.0)).append("\" y1=\"").append(n(cy)).append("\" x2=\"").append(n(cx + dx * 6.0)).append("\" y2=\"").append(n(cy)).append("\"/>")
            append("<line x1=\"").append(n(cx)).append("\" y1=\"").append(n(cy + dy * 1.0)).append("\" x2=\"").append(n(cx)).append("\" y2=\"").append(n(cy + dy * 6.0)).append("\"/>")
        }
        append("</g>")
        // Grid label and neighbours in the margin.
        append("<g font-size=\"3.4\" fill=\"#333\">")
        append("<text x=\"").append(n(MARGIN)).append("\" y=\"5.6\" font-weight=\"bold\" font-size=\"4.6\">").append(label(col, row)).append("</text>")
        append("<text x=\"").append(n(PAGE_W - MARGIN)).append("\" y=\"5.6\" text-anchor=\"end\">Challengor wall map · ")
            .append(cols).append(" × ").append(rows).append("</text>")
        if (row > 0) append("<text x=\"").append(n(PAGE_W / 2)).append("\" y=\"5.6\" text-anchor=\"middle\">▲ ").append(label(col, row - 1)).append("</text>")
        if (row < rows - 1) append("<text x=\"").append(n(PAGE_W / 2)).append("\" y=\"").append(n(PAGE_H - 2.6)).append("\" text-anchor=\"middle\">▼ ").append(label(col, row + 1)).append("</text>")
        if (col > 0) append("<text transform=\"translate(5.6 ").append(n(PAGE_H / 2)).append(") rotate(-90)\" text-anchor=\"middle\">▲ ").append(label(col - 1, row)).append("</text>")
        if (col < cols - 1) append("<text transform=\"translate(").append(n(PAGE_W - 3.2)).append(' ').append(n(PAGE_H / 2)).append(") rotate(90)\" text-anchor=\"middle\">▲ ").append(label(col + 1, row)).append("</text>")
        append("<text x=\"").append(n(MARGIN)).append("\" y=\"").append(n(PAGE_H - 2.6)).append("\" font-size=\"3.2\" fill=\"#777\">")
            .append(if (col < cols - 1 || row < rows - 1) "Shaded strip: lay the next sheet over it" else "Last sheet").append("</text>")
        append("</g>")
        append("</svg>\n")
    }

    /** Page 1: the whole map in miniature with the grid of tiles, and how to put the sheets together. */
    fun assemblySvg(): String = buildString {
        append(svgOpen(PAGE_W, PAGE_H))
        append("<rect width=\"100%\" height=\"100%\" fill=\"#fff\"/>")
        append("<g font-size=\"4\" fill=\"#222\">")
        append("<text x=\"").append(n(MARGIN)).append("\" y=\"16\" font-size=\"7\" font-weight=\"bold\">Challengor wall map</text>")
        val info = listOf(
            "$cols columns (A–${columnName(cols - 1)}) × $rows rows (1–$rows) = $tileCount sheets of A4, portrait.",
            "Print at 100 % (actual size, no \"fit to page\"). Map size ${n0(width)} × ${n0(height)} mm.",
            "Cut each sheet along the cut marks on its left and top edge; keep the shaded strip on the right and bottom.",
            "Lay each sheet over the shaded strip of its left and upper neighbour, then glue or tape.",
            "The label in the top-left corner (e.g. B3) is the sheet's place in the grid below; arrows name the neighbours.",
        )
        info.forEachIndexed { i, s -> append("<text x=\"").append(n(MARGIN)).append("\" y=\"").append(n(26.0 + i * 6)).append("\">").append(xml(s)).append("</text>") }
        append("</g>")
        // Miniature in the remaining area.
        val areaX = MARGIN
        val areaY = 60.0
        val areaW = VIEW_W
        val areaH = PAGE_H - areaY - MARGIN - 4
        val gridW = cols * STEP_X + OVERLAP
        val gridH = rows * STEP_Y + OVERLAP
        val scale = minOf(areaW / gridW, areaH / gridH)
        append("<g transform=\"translate(").append(n(areaX)).append(' ').append(n(areaY)).append(") scale(").append(n4(scale)).append(")\">")
        append("<rect width=\"").append(n(gridW)).append("\" height=\"").append(n(gridH)).append("\" fill=\"#fafbf8\" stroke=\"#bbb\" stroke-width=\"").append(n(0.3 / scale)).append("\"/>")
        append(drawing())
        append("<g fill=\"none\" stroke=\"#3f6c2e\" stroke-width=\"").append(n(0.35 / scale)).append("\">")
        for (c in 0 until cols) for (r in 0 until rows) {
            append("<rect x=\"").append(n(c * STEP_X)).append("\" y=\"").append(n(r * STEP_Y)).append("\" width=\"").append(n(STEP_X)).append("\" height=\"").append(n(STEP_Y)).append("\"/>")
        }
        append("</g>")
        val labelSize = minOf(STEP_X, STEP_Y) * 0.22
        append("<g font-size=\"").append(n(labelSize)).append("\" font-weight=\"bold\" fill=\"#3f6c2e\" fill-opacity=\"0.55\" text-anchor=\"middle\">")
        for (c in 0 until cols) for (r in 0 until rows) {
            append("<text x=\"").append(n(c * STEP_X + STEP_X / 2)).append("\" y=\"").append(n(r * STEP_Y + STEP_Y / 2 + labelSize / 3)).append("\">").append(label(c, r)).append("</text>")
        }
        append("</g></g>")
        append("</svg>\n")
    }

    private fun colorOf(p: Placed): String = if (p.branch < 0) "#1f2c13" else PALETTE[p.branch % PALETTE.size]
    private fun strokeOf(depth: Int) = when (depth) { 0, 1 -> 0.9; 2 -> 0.6; else -> 0.35 }

    companion object {
        const val PAGE_W = 210.0
        const val PAGE_H = 297.0
        const val MARGIN = 8.0
        const val OVERLAP = 5.0
        const val VIEW_W = PAGE_W - 2 * MARGIN
        const val VIEW_H = PAGE_H - 2 * MARGIN
        const val STEP_X = VIEW_W - OVERLAP
        const val STEP_Y = VIEW_H - OVERLAP

        /** 3.5 mm ≈ 9.9 pt: the smallest text on paper stays above 9 pt. */
        const val LEAF_FONT = 3.5
        const val TEXT_PAD = 1.0
        const val GAP_X = 9.0
        const val PAD = 6.0
        const val BRANCH_GAP = 8.0
        const val GROUP_GAP = 2.0
        const val UNDERLINE = 1.2

        val PALETTE = listOf("#3f6c2e", "#a94802", "#2f5d8a", "#8a3f74", "#6b6b10", "#0f7a6c", "#8a5a2b", "#5a4a9c", "#b0325a")

        fun rowHeight(font: Double) = font * 1.75

        /** Rough width of [s] in a sans-serif font of [font] mm (wide letters count more). */
        fun textWidth(s: String, font: Double): Double = s.sumOf { c ->
            when {
                c in "il.,:;|!'()[]" -> 0.28
                c in "fjrt-/ " -> 0.36
                c in "mwMW@" -> 0.86
                c.isUpperCase() || c.isDigit() -> 0.66
                c == '→' || c == '▲' -> 0.9
                else -> 0.55
            }
        } * font

        fun columnName(i: Int): String {
            var x = i
            val sb = StringBuilder()
            do { sb.insert(0, ('A' + x % 26)); x = x / 26 - 1 } while (x >= 0)
            return sb.toString()
        }

        fun n(v: Double): String = String.format(Locale.ROOT, "%.2f", v).trimEnd('0').trimEnd('.')
        fun n4(v: Double): String = String.format(Locale.ROOT, "%.5f", v)
        fun n0(v: Double): String = String.format(Locale.ROOT, "%.0f", v)

        fun xml(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

        fun svgOpen(w: Double, h: Double) =
            "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"${n(w)}mm\" height=\"${n(h)}mm\" viewBox=\"0 0 ${n(w)} ${n(h)}\" " +
                "font-family=\"Helvetica, Arial, sans-serif\">"
    }
}
