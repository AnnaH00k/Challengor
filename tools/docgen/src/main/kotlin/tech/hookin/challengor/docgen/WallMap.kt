package tech.hookin.challengor.docgen

import java.util.Locale

/**
 * The mind map, fully expanded, laid out as a horizontal tree with the root in the middle (the main branches
 * split between its right and left side, so the map is less tall) and cut into A4 tiles
 * for printing and gluing on a wall. All lengths are millimetres on paper; 1 SVG unit = 1 mm.
 *
 * Every tile is a portrait A4 page with a [MARGIN] mm margin. Its printed area shows a window of the map that is
 * [OVERLAP] mm wider and taller than the step between tiles, so each sheet carries a shaded strip that the
 * next sheet (to the right or below) is laid over. Labels like `B3` (column letter, row number) and arrows
 * naming the neighbours sit in the margin, at least [PRINT_SAFE] mm from the paper's edge.
 *
 * No label is ever cut: the layout keeps every label box out of the "no-text bands" around the tile seams
 * (the overlap strip plus [SAFE] mm on both sides), so only connection lines cross from one sheet to the next.
 * [problems] checks this, and that no labels overlap.
 */
class WallMap(val root: Node) {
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

    /** A text in a tile's margin, with its box on the page (for the safety check). */
    class MarginText(val text: String, val x0: Double, val y0: Double, val x1: Double, val y1: Double, val svg: String)

    val placed = mutableListOf<Placed>()
    val width: Double
    val height: Double
    val cols: Int
    val rows: Int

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
        cols = maxOf(1, Math.ceil((width - OVERLAP) / STEP_X).toInt())
        rows = maxOf(1, Math.ceil((height - OVERLAP) / STEP_Y).toInt())
    }

    val tileCount get() = cols * rows

    fun label(col: Int, row: Int): String = columnName(col) + (row + 1)

    /**
     * What would make a printed sheet lose or hide text: a label touching a seam band (the overlap strip plus
     * [SAFE] mm), two labels overlapping, a margin text closer than [PRINT_SAFE] mm to the paper's edge, or
     * margin texts overlapping. Empty when the wall map is fine.
     */
    fun problems(): List<String> = buildList {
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
        val pages = (0 until cols).flatMap { c -> (0 until rows).map { r -> label(c, r) to marginTexts(c, r) } } +
            listOf("assembly page" to assemblyTexts().first)
        pages.forEach { (page, texts) ->
            texts.forEach { t ->
                if (t.x0 < PRINT_SAFE || t.y0 < PRINT_SAFE || t.x1 > PAGE_W - PRINT_SAFE || t.y1 > PAGE_H - PRINT_SAFE) {
                    add("$page: \"${t.text}\" is closer than ${n(PRINT_SAFE)} mm to the paper's edge")
                }
            }
            for (i in texts.indices) for (j in i + 1 until texts.size) {
                val a = texts[i]
                val b = texts[j]
                if (a.x0 < b.x1 && b.x0 < a.x1 && a.y0 < b.y1 && b.y0 < a.y1) add("$page: \"${a.text}\" and \"${b.text}\" overlap")
            }
        }
    }

    /** The map drawing, optionally only the parts that touch [clip] (x0, y0, x1, y1). */
    fun drawing(clip: DoubleArray? = null): String = buildString {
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
            append("<line x1=\"").append(n(cx + dx * 1.0)).append("\" y1=\"").append(n(cy)).append("\" x2=\"").append(n(cx + dx * CUT_MARK)).append("\" y2=\"").append(n(cy)).append("\"/>")
            append("<line x1=\"").append(n(cx)).append("\" y1=\"").append(n(cy + dy * 1.0)).append("\" x2=\"").append(n(cx)).append("\" y2=\"").append(n(cy + dy * CUT_MARK)).append("\"/>")
        }
        append("</g>")
        // Grid label and neighbours in the margin.
        append("<g fill=\"#333\">")
        marginTexts(col, row).forEach { append(it.svg) }
        append("</g>")
        append("</svg>\n")
    }

    /** The texts in a tile's margin: grid label, title, neighbour arrows and the hint at the bottom. */
    fun marginTexts(col: Int, row: Int): List<MarginText> = buildList {
        val small = MARGIN_FONT
        val big = LABEL_FONT
        // Top line: glyph tops at least PRINT_SAFE below the paper's top edge.
        val topBase = PRINT_SAFE + big
        // Bottom line: descenders at least PRINT_SAFE above the paper's bottom edge.
        val bottomBase = PAGE_H - PRINT_SAFE - small * DESCENT
        fun plain(text: String, x: Double, base: Double, font: Double, anchor: String, extra: String = ""): MarginText {
            val w = textWidth(text, font)
            val x0 = when (anchor) { "end" -> x - w; "middle" -> x - w / 2; else -> x }
            val svg = "<text x=\"${n(x)}\" y=\"${n(base)}\" font-size=\"${n(font)}\"" +
                (if (anchor != "start") " text-anchor=\"$anchor\"" else "") + extra + ">" + xml(text) + "</text>"
            return MarginText(text, x0, base - font, x0 + w, base + font * DESCENT, svg)
        }
        // Rotated side arrows: reading up the left edge (glyphs point left) or down the right edge (glyphs point right).
        fun side(text: String, left: Boolean): MarginText {
            val w = textWidth(text, small)
            val cx = if (left) PRINT_SAFE + small else PAGE_W - PRINT_SAFE - small
            val svg = "<text transform=\"translate(${n(cx)} ${n(PAGE_H / 2)}) rotate(${if (left) -90 else 90})\" font-size=\"${n(small)}\" " +
                "text-anchor=\"middle\">" + xml(text) + "</text>"
            val (x0, x1) = if (left) (cx - small) to (cx + small * DESCENT) else (cx - small * DESCENT) to (cx + small)
            return MarginText(text, x0, PAGE_H / 2 - w / 2, x1, PAGE_H / 2 + w / 2, svg)
        }
        add(plain(label(col, row), MARGIN, topBase, big, "start", " font-weight=\"bold\""))
        add(plain("Challengor wall map · $cols × $rows", PAGE_W - MARGIN, topBase, small, "end"))
        if (row > 0) add(plain("▲ " + label(col, row - 1), PAGE_W / 2, topBase, small, "middle"))
        if (row < rows - 1) add(plain("▼ " + label(col, row + 1), PAGE_W / 2, bottomBase, small, "middle"))
        if (col > 0) add(side("▲ " + label(col - 1, row), left = true))
        if (col < cols - 1) add(side("▲ " + label(col + 1, row), left = false))
        val hint = if (col < cols - 1 || row < rows - 1) "Shaded strip: lay the next sheet over it" else "Last sheet"
        add(plain(hint, MARGIN, bottomBase, small, "start", " fill=\"#777\""))
    }

    /** Page 1: the whole map in miniature with the grid of tiles, and how to put the sheets together. */
    fun assemblySvg(): String = buildString {
        val (texts, textBottom) = assemblyTexts()
        append(svgOpen(PAGE_W, PAGE_H))
        append("<rect width=\"100%\" height=\"100%\" fill=\"#fff\"/>")
        append("<g fill=\"#222\">")
        texts.forEach { append(it.svg) }
        append("</g>")
        // Miniature in the remaining area.
        val areaX = MARGIN
        val areaY = textBottom + 6
        val areaW = VIEW_W
        val areaH = PAGE_H - areaY - MARGIN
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

    /** The assembly page's title and instructions, wrapped to the page width; and where they end. */
    fun assemblyTexts(): Pair<List<MarginText>, Double> {
        val info = listOf(
            "$cols columns (A–${columnName(cols - 1)}) × $rows rows (1–$rows) = $tileCount sheets of A4, portrait.",
            "Print at 100 % (actual size, no \"fit to page\"). Map size ${n0(width)} × ${n0(height)} mm.",
            "Cut each sheet along the cut marks on its left and top edge; keep the shaded strip on the right and bottom.",
            "Lay each sheet over the shaded strip of its left and upper neighbour, then glue or tape.",
            "The label in the top-left corner (e.g. B3) is the sheet's place in the grid below; arrows name the neighbours.",
        )
        val out = mutableListOf<MarginText>()
        val titleFont = 7.0
        var base = MARGIN + titleFont
        fun line(text: String, font: Double, bold: Boolean) {
            val w = textWidth(text, font)
            val svg = "<text x=\"${n(MARGIN)}\" y=\"${n(base)}\" font-size=\"${n(font)}\"" + (if (bold) " font-weight=\"bold\"" else "") + ">" + xml(text) + "</text>"
            out += MarginText(text, MARGIN, base - font, MARGIN + w, base + font * DESCENT, svg)
        }
        line("Challengor wall map", titleFont, bold = true)
        base += 4 + ASSEMBLY_FONT * 1.5
        info.forEach { para ->
            wrap(para, ASSEMBLY_FONT, VIEW_W).forEach { l -> line(l, ASSEMBLY_FONT, bold = false); base += ASSEMBLY_FONT * 1.5 }
            base += ASSEMBLY_FONT * 0.4
        }
        return out to (base - ASSEMBLY_FONT * 1.5)
    }

    private fun colorOf(p: Placed): String = if (p.branch < 0) "#1f2c13" else PALETTE[p.branch % PALETTE.size]
    private fun strokeOf(depth: Int) = when (depth) { 0, 1 -> 0.9; 2 -> 0.6; else -> 0.35 }

    companion object {
        const val PAGE_W = 210.0
        const val PAGE_H = 297.0

        /** Text never comes closer to the paper's edge than this: most printers can't print the outer ~5 mm. */
        const val PRINT_SAFE = 6.0

        /** The margin around the printed map area; its texts sit between [PRINT_SAFE] and the map. */
        const val MARGIN = 13.0
        const val OVERLAP = 5.0
        const val VIEW_W = PAGE_W - 2 * MARGIN
        const val VIEW_H = PAGE_H - 2 * MARGIN
        const val STEP_X = VIEW_W - OVERLAP
        const val STEP_Y = VIEW_H - OVERLAP

        /** Free space between a map label and a tile's edge or overlap strip. */
        const val SAFE = 3.0

        /** 3.5 mm ≈ 9.9 pt: the smallest text on paper stays above 9 pt. */
        const val LEAF_FONT = 3.5
        const val MARGIN_FONT = 3.4
        const val LABEL_FONT = 4.6
        const val ASSEMBLY_FONT = 4.0
        const val TEXT_PAD = 1.0
        const val GAP_X = 9.0
        const val PAD = 6.0
        const val BRANCH_GAP = 8.0
        const val GROUP_GAP = 2.0
        const val UNDERLINE = 1.2

        /** Below the underline: its stroke and a little air. */
        const val TEXT_BELOW = 0.5

        /** How far descenders reach below the baseline, as a share of the font size. */
        const val DESCENT = 0.25
        const val CUT_MARK = 6.0
        /** Root positions are tried every SEARCH_STEP mm, at most SEARCH_LIMIT tile widths to the right. */
        const val SEARCH_STEP = 0.5
        const val SEARCH_LIMIT = 6

        /** Real fonts can run a little wider than [textWidth]'s estimate; this keeps them off the seams anyway. */
        const val WIDTH_SAFETY = 1.08

        val PALETTE = listOf("#3f6c2e", "#a94802", "#2f5d8a", "#8a3f74", "#6b6b10", "#0f7a6c", "#8a5a2b", "#5a4a9c", "#b0325a")

        /** Longer labels are wrapped onto more lines, so a label that meets a seam needs only a short jump. */
        const val MAX_LABEL_W = 70.0

        /** Line spacing of wrapped labels, as a share of the font size. */
        const val LINE = 1.2

        fun rowHeight(font: Double) = font * 1.75

        /** How much taller than one line a label of [lines] lines is. */
        fun extraHeight(lines: Int, font: Double) = (lines - 1) * font * LINE

        /**
         * The seam band (start, end) that the span [a0, a1] touches on an axis cut every [step] mm, or null.
         * Seam k covers the overlap strip [k·step, k·step + OVERLAP] plus [SAFE] on both sides.
         */
        fun bandHit(a0: Double, a1: Double, step: Double): Pair<Double, Double>? {
            val kMin = maxOf(1, Math.floor((a0 - OVERLAP - SAFE) / step).toInt())
            val kMax = Math.ceil((a1 + SAFE) / step).toInt()
            for (k in kMin..kMax) {
                val s = k * step - SAFE
                val e = k * step + OVERLAP + SAFE
                if (a1 > s && a0 < e) return s to e
            }
            return null
        }

        /** Rough width of [s] in a sans-serif font of [font] mm (wide letters count more), with a safety margin. */
        fun textWidth(s: String, font: Double): Double = s.sumOf { c ->
            when {
                c in "il.,:;|!'()[]" -> 0.28
                c in "fjrt-/ " -> 0.36
                c in "mwMW@" -> 0.86
                c.isUpperCase() || c.isDigit() -> 0.66
                c == '→' || c == '▲' || c == '▼' || c == '×' || c == '–' -> 0.9
                else -> 0.55
            }
        } * font * WIDTH_SAFETY

        /** [text] split into lines no wider than [maxWidth] at [font]. */
        fun wrap(text: String, font: Double, maxWidth: Double): List<String> {
            val lines = mutableListOf<String>()
            var line = ""
            text.split(' ').forEach { word ->
                val next = if (line.isEmpty()) word else "$line $word"
                if (line.isNotEmpty() && textWidth(next, font) > maxWidth) { lines += line; line = word } else line = next
            }
            if (line.isNotEmpty()) lines += line
            return lines
        }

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
