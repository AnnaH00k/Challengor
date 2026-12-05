package tech.hookin.challengor.docgen

import java.util.Locale

/**
 * A big drawing cut into portrait A4 tiles to print and glue on a wall. All lengths are millimetres on paper;
 * 1 SVG unit = 1 mm. Subclasses lay out their content and draw it; this class makes the pages.
 *
 * Every tile has a [MARGIN] mm margin. Its printed area shows a window of the drawing that is [OVERLAP] mm wider
 * and taller than the step between tiles, so each sheet carries a shaded strip that the next sheet (to the right
 * or below) is laid over. Labels like `B3` (column letter, row number) and arrows naming the neighbours sit in the
 * margin, at least [PRINT_SAFE] mm from the paper's edge.
 *
 * Subclasses keep their text out of the "no-text bands" around the seams ([bandHit]), so only lines cross
 * from one sheet to the next. [problems] checks this through [contentProblems], plus the margin texts.
 */
abstract class TiledPoster(val title: String, private val clipPrefix: String = "c") {
    /** A text in a tile's margin, with its box on the page (for the safety check). */
    class MarginText(val text: String, val x0: Double, val y0: Double, val x1: Double, val y1: Double, val svg: String)

    abstract val width: Double
    abstract val height: Double

    /** The drawing, optionally only the parts that touch [clip] (x0, y0, x1, y1). */
    abstract fun drawing(clip: DoubleArray? = null): String

    /** Text on a seam or overlapping text in the drawing; empty when fine. */
    abstract fun contentProblems(): List<String>

    /** More paragraphs for the assembly page, e.g. a legend. */
    open val assemblyNotes: List<String> get() = emptyList()

    val cols: Int get() = maxOf(1, Math.ceil((width - OVERLAP) / STEP_X).toInt())
    val rows: Int get() = maxOf(1, Math.ceil((height - OVERLAP) / STEP_Y).toInt())
    val tileCount get() = cols * rows

    fun label(col: Int, row: Int): String = columnName(col) + (row + 1)

    /** All page files: `assembly.svg`, `full.svg` and `tile-<label>.svg`. */
    fun files(): Map<String, String> {
        val files = linkedMapOf("assembly.svg" to assemblySvg(), "full.svg" to fullSvg())
        for (r in 0 until rows) for (c in 0 until cols) files["tile-${label(c, r)}.svg"] = tileSvg(c, r)
        return files
    }

    /**
     * What would make a printed sheet lose or hide text: [contentProblems], a margin text closer than [PRINT_SAFE] mm
     * to the paper's edge, or margin texts overlapping. Empty when the poster is fine.
     */
    fun problems(): List<String> = buildList {
        addAll(contentProblems())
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

    /** The whole drawing as one SVG, for the "Export SVG" button. */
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
        val id = clipPrefix + label(col, row)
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
        add(plain("$title · $cols × $rows", PAGE_W - MARGIN, topBase, small, "end"))
        if (row > 0) add(plain("▲ " + label(col, row - 1), PAGE_W / 2, topBase, small, "middle"))
        if (row < rows - 1) add(plain("▼ " + label(col, row + 1), PAGE_W / 2, bottomBase, small, "middle"))
        if (col > 0) add(side("▲ " + label(col - 1, row), left = true))
        if (col < cols - 1) add(side("▲ " + label(col + 1, row), left = false))
        val hint = if (col < cols - 1 || row < rows - 1) "Shaded strip: lay the next sheet over it" else "Last sheet"
        add(plain(hint, MARGIN, bottomBase, small, "start", " fill=\"#777\""))
    }

    /** Page 1: the whole drawing in miniature with the grid of tiles, and how to put the sheets together. */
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
        ) + assemblyNotes
        val out = mutableListOf<MarginText>()
        val titleFont = 7.0
        var base = MARGIN + titleFont
        fun line(text: String, font: Double, bold: Boolean) {
            val w = textWidth(text, font)
            val svg = "<text x=\"${n(MARGIN)}\" y=\"${n(base)}\" font-size=\"${n(font)}\"" + (if (bold) " font-weight=\"bold\"" else "") + ">" + xml(text) + "</text>"
            out += MarginText(text, MARGIN, base - font, MARGIN + w, base + font * DESCENT, svg)
        }
        line(title, titleFont, bold = true)
        base += 4 + ASSEMBLY_FONT * 1.5
        info.forEach { para ->
            wrap(para, ASSEMBLY_FONT, VIEW_W).forEach { l -> line(l, ASSEMBLY_FONT, bold = false); base += ASSEMBLY_FONT * 1.5 }
            base += ASSEMBLY_FONT * 0.4
        }
        return out to (base - ASSEMBLY_FONT * 1.5)
    }

    companion object {
        const val PAGE_W = 210.0
        const val PAGE_H = 297.0

        /** Text never comes closer to the paper's edge than this: most printers can't print the outer ~5 mm. */
        const val PRINT_SAFE = 6.0

        /** The margin around the printed area; its texts sit between [PRINT_SAFE] and the drawing. */
        const val MARGIN = 13.0
        const val OVERLAP = 5.0
        const val VIEW_W = PAGE_W - 2 * MARGIN
        const val VIEW_H = PAGE_H - 2 * MARGIN
        const val STEP_X = VIEW_W - OVERLAP
        const val STEP_Y = VIEW_H - OVERLAP

        /** Free space between a text and a tile's edge or overlap strip. */
        const val SAFE = 3.0

        /** 3.5 mm ≈ 9.9 pt: the smallest text on paper stays above 9 pt. */
        const val LEAF_FONT = 3.5
        const val MARGIN_FONT = 3.4
        const val LABEL_FONT = 4.6
        const val ASSEMBLY_FONT = 4.0

        /** How far descenders reach below the baseline, as a share of the font size. */
        const val DESCENT = 0.25
        const val CUT_MARK = 6.0

        /** Real fonts can run a little wider than [textWidth]'s estimate; this keeps them off the seams anyway. */
        const val WIDTH_SAFETY = 1.08

        val PALETTE = listOf("#3f6c2e", "#a94802", "#2f5d8a", "#8a3f74", "#6b6b10", "#0f7a6c", "#8a5a2b", "#5a4a9c", "#b0325a")

        /** Line spacing of wrapped text, as a share of the font size. */
        const val LINE = 1.2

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
