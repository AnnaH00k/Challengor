package tech.hookin.challengor.docgen

/**
 * A small Markdown → HTML converter for the portal: headings (with GitHub anchors), paragraphs, lists
 * (nested by indentation, task boxes), tables, block quotes, fenced code (```mermaid becomes a diagram),
 * horizontal rules and inline code, bold, italics, links and images. Good enough for these docs; not CommonMark.
 *
 * [link] rewrites every link target (e.g. relative `.md` paths to portal anchors or GitHub URLs).
 */
class Markdown(private val link: (String) -> String) {
    fun toHtml(md: String): String {
        val out = StringBuilder()
        val lines = md.replace("\r\n", "\n").lines()
        var i = 0
        // Skip YAML front matter.
        if (lines.firstOrNull() == "---") {
            val end = lines.drop(1).indexOf("---")
            if (end >= 0) i = end + 2
        }
        val para = mutableListOf<String>()
        fun flushPara() {
            if (para.isNotEmpty()) { out.append("<p>").append(inline(para.joinToString(" "))).append("</p>\n"); para.clear() }
        }
        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            when {
                trimmed.startsWith("```") -> {
                    flushPara()
                    val lang = trimmed.removePrefix("```").trim()
                    val body = mutableListOf<String>()
                    i++
                    while (i < lines.size && !lines[i].trim().startsWith("```")) { body += lines[i]; i++ }
                    val text = esc(body.joinToString("\n"))
                    if (lang == "mermaid") out.append("<pre class=\"mermaid\">").append(text).append("</pre>\n")
                    else out.append("<pre><code class=\"lang-").append(esc(lang)).append("\">").append(text).append("</code></pre>\n")
                }
                trimmed.startsWith("<!--") -> {
                    flushPara()
                    while (i < lines.size && !lines[i].contains("-->")) i++
                }
                Regex("""^#{1,6}\s""").containsMatchIn(trimmed) -> {
                    flushPara()
                    val level = trimmed.takeWhile { it == '#' }.length
                    val text = trimmed.drop(level).trim()
                    out.append("<h").append(level).append(" id=\"").append(esc(anchor(plain(text)))).append("\">")
                        .append(inline(text)).append("</h").append(level).append(">\n")
                }
                trimmed.matches(Regex("""^(-{3,}|\*{3,}|_{3,})$""")) -> { flushPara(); out.append("<hr>\n") }
                trimmed.startsWith("|") && i + 1 < lines.size && lines[i + 1].trim().matches(Regex("""^\|?\s*:?-{2,}.*""")) -> {
                    flushPara()
                    val header = cells(trimmed)
                    val aligns = cells(lines[i + 1].trim()).map { c ->
                        when { c.startsWith(":") && c.endsWith(":") -> "center"; c.endsWith(":") -> "right"; else -> "" }
                    }
                    i += 2
                    out.append("<div class=\"table\"><table><thead><tr>")
                    header.forEachIndexed { k, h -> out.append(th("th", aligns.getOrElse(k) { "" })).append(inline(h)).append("</th>") }
                    out.append("</tr></thead><tbody>\n")
                    while (i < lines.size && lines[i].trim().startsWith("|")) {
                        out.append("<tr>")
                        cells(lines[i].trim()).forEachIndexed { k, c -> out.append(th("td", aligns.getOrElse(k) { "" })).append(inline(c)).append("</td>") }
                        out.append("</tr>\n")
                        i++
                    }
                    out.append("</tbody></table></div>\n")
                    continue
                }
                trimmed.startsWith(">") -> {
                    flushPara()
                    val body = mutableListOf<String>()
                    while (i < lines.size && lines[i].trim().startsWith(">")) { body += lines[i].trim().removePrefix(">").removePrefix(" "); i++ }
                    out.append("<blockquote>").append(toHtml(body.joinToString("\n"))).append("</blockquote>\n")
                    continue
                }
                Regex("""^\s*([-*+]|\d+\.)\s""").containsMatchIn(line) -> {
                    flushPara()
                    val block = mutableListOf<String>()
                    while (i < lines.size && (Regex("""^\s*([-*+]|\d+\.)\s""").containsMatchIn(lines[i]) ||
                            (lines[i].startsWith("  ") && lines[i].isNotBlank()))) { block += lines[i]; i++ }
                    out.append(list(block))
                    continue
                }
                trimmed.isEmpty() -> flushPara()
                else -> para += trimmed
            }
            i++
        }
        flushPara()
        return out.toString()
    }

    private fun th(tag: String, align: String) = if (align.isEmpty()) "<$tag>" else "<$tag style=\"text-align:$align\">"

    private fun cells(row: String): List<String> {
        var r = row.trim()
        if (r.startsWith("|")) r = r.substring(1)
        if (r.endsWith("|") && !r.endsWith("\\|")) r = r.dropLast(1)
        val parts = mutableListOf<String>()
        val sb = StringBuilder()
        var inCode = false
        var k = 0
        while (k < r.length) {
            val c = r[k]
            when {
                c == '\\' && k + 1 < r.length && r[k + 1] == '|' -> { sb.append('|'); k++ }
                c == '`' -> { inCode = !inCode; sb.append(c) }
                c == '|' && !inCode -> { parts += sb.toString().trim(); sb.clear() }
                else -> sb.append(c)
            }
            k++
        }
        parts += sb.toString().trim()
        return parts
    }

    /** Nested lists by indentation. */
    private fun list(block: List<String>): String {
        data class Item(val indent: Int, val ordered: Boolean, val text: StringBuilder)
        val items = mutableListOf<Item>()
        block.forEach { l ->
            val m = Regex("""^(\s*)([-*+]|\d+\.)\s+(.*)$""").find(l)
            if (m != null) items += Item(m.groupValues[1].length, m.groupValues[2].first().isDigit(), StringBuilder(m.groupValues[3]))
            else items.lastOrNull()?.text?.append(' ')?.append(l.trim())
        }
        val sb = StringBuilder()
        val stack = ArrayDeque<Pair<Int, Boolean>>()
        items.forEach { item ->
            while (stack.isNotEmpty() && stack.last().first > item.indent) {
                sb.append("</li>").append(if (stack.removeLast().second) "</ol>" else "</ul>")
            }
            if (stack.isEmpty() || stack.last().first < item.indent) {
                sb.append(if (item.ordered) "<ol>" else "<ul>")
                stack.addLast(item.indent to item.ordered)
            } else sb.append("</li>")
            var text = item.text.toString()
            val box = Regex("""^\[( |x|X)]\s+""").find(text)
            sb.append("<li>")
            if (box != null) {
                sb.append("<input type=\"checkbox\" disabled").append(if (box.groupValues[1] != " ") " checked" else "").append("> ")
                text = text.substring(box.range.last + 1)
            }
            sb.append(inline(text))
        }
        while (stack.isNotEmpty()) sb.append("</li>").append(if (stack.removeLast().second) "</ol>" else "</ul>")
        return sb.append('\n').toString()
    }

    /** Inline formatting. Code spans are cut out first so nothing inside them is formatted. */
    fun inline(text: String): String {
        val codes = mutableListOf<String>()
        var s = Regex("""`([^`]+)`""").replace(text) { m -> codes += m.groupValues[1]; "\u0000${codes.size - 1}\u0000" }
        // Inline HTML anchors written by the generator (<a id="x"></a>) and <br/> stay.
        val keep = mutableListOf<String>()
        s = Regex("""<a id="[^"]*"></a>|<br\s*/?>""").replace(s) { m -> keep += m.value; "\u0001${keep.size - 1}\u0001" }
        s = esc(s)
        s = Regex("""!\[([^\]]*)]\(([^)\s]+)\)""").replace(s) { m -> "<img alt=\"${m.groupValues[1]}\" src=\"${esc(link(unesc(m.groupValues[2])))}\">" }
        s = Regex("""\[((?:\\]|[^\]])+)]\(([^)\s]+)\)""").replace(s) { m ->
            val target = link(unesc(m.groupValues[2]))
            val ext = target.startsWith("http")
            "<a href=\"${esc(target)}\"${if (ext) " target=\"_blank\" rel=\"noopener\"" else ""}>${m.groupValues[1].replace("\\]", "]").replace("\\[", "[")}</a>"
        }
        s = Regex("""\*\*([^*]+)\*\*""").replace(s, "<strong>$1</strong>")
        s = Regex("""(?<![\w*])\*([^*\s][^*]*)\*(?![\w*])""").replace(s, "<em>$1</em>")
        s = Regex("\u0001(\\d+)\u0001").replace(s) { keep[it.groupValues[1].toInt()] }
        s = Regex("\u0000(\\d+)\u0000").replace(s) { "<code>${esc(codes[it.groupValues[1].toInt()])}</code>" }
        return s
    }

    companion object {
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        fun unesc(s: String) = s.replace("&quot;", "\"").replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&")

        /** Heading text without Markdown markup, for anchors. */
        fun plain(s: String) = s.replace(Regex("""\[([^\]]*)]\([^)]*\)"""), "$1").replace("`", "").replace("**", "")
    }
}

private fun plain(s: String) = Markdown.plain(s)
