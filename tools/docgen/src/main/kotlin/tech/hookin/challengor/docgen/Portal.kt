package tech.hookin.challengor.docgen

import java.io.File

/** A Markdown document shown in the portal, by its path from the repository root. */
class PortalDoc(val path: String, val title: String, val markdown: String)

/**
 * Builds the content of the developer portal (`docs/dev/index.html`): the mind map tree, every Mermaid
 * diagram, the docs as HTML and the wall-map SVGs, as one JSON document that gets encrypted.
 */
class Portal(private val repoUrl: String, private val commit: String?) {
    private val blob = "$repoUrl/blob/master/"
    private val raw = "$repoUrl/raw/master/"

    fun payload(docs: List<PortalDoc>, mind: Node, wall: WallMap, classMap: TiledPoster): String {
        val paths = docs.map { it.path }.toSet()
        val htmlDocs = docs.map { d ->
            val md = Markdown { target -> resolveLink(d.path, target, paths) }
            obj("path" to d.path.json, "title" to d.title.json, "html" to md.toHtml(d.markdown).json)
        }
        val diagrams = docs.flatMap { d ->
            var heading = d.title
            var inSection = 0
            val list = mutableListOf<Json>()
            var inBlock = false
            val block = StringBuilder()
            d.markdown.lines().forEach { l ->
                when {
                    !inBlock && l.trim() == "```mermaid" -> { inBlock = true; block.clear() }
                    inBlock && l.trim().startsWith("```") -> {
                        inBlock = false
                        inSection++
                        // A second diagram under the same heading gets a number.
                        val title = if (inSection > 1) "$heading ($inSection)" else heading
                        list += obj("doc" to d.path.json, "docTitle" to d.title.json, "title" to title.json, "code" to block.toString().json)
                    }
                    inBlock -> block.append(l).append('\n')
                    l.startsWith("#") -> { heading = Markdown.plain(l.trimStart('#').trim()); inSection = 0 }
                }
            }
            list
        }
        val mindPath = "documentation/generated/mindmap.md"
        fun tree(n: Node): Json {
            val label = Markdown.esc(n.label)
            val content = n.link?.let { "<a href=\"${Markdown.esc(resolveLink(mindPath, it, paths))}\">$label</a>" } ?: label
            return obj("content" to content.json, "label" to n.label.json, "children" to arr(n.children.map { tree(it) }))
        }
        fun poster(p: TiledPoster): Json {
            val tiles = (0 until p.rows).flatMap { r -> (0 until p.cols).map { c -> obj("label" to p.label(c, r).json, "svg" to p.tileSvg(c, r).json) } }
            return obj(
                "cols" to p.cols.json, "rows" to p.rows.json,
                "assembly" to p.assemblySvg().json, "full" to p.fullSvg().json, "tiles" to arr(tiles),
            )
        }
        return obj(
            "commit" to (commit ?: "").json,
            "repo" to repoUrl.json,
            "mindmap" to tree(mind),
            "diagrams" to arr(diagrams),
            "docs" to arr(htmlDocs),
            "wall" to poster(wall),
            "classmap" to poster(classMap),
        ).render()
    }

    /** Portal anchor for docs that are in the portal, GitHub URL for other repository files, external links as they are. */
    fun resolveLink(fromPath: String, target: String, docs: Set<String>): String {
        if (target.startsWith("http://") || target.startsWith("https://") || target.startsWith("mailto:")) return target
        val hash = target.substringAfter('#', "")
        val pathPart = target.substringBefore('#')
        val resolved = if (pathPart.isEmpty()) fromPath else normalize(fromPath.substringBeforeLast('/', "") + "/" + pathPart)
        if (resolved in docs) return "#doc=" + resolved + if (hash.isNotEmpty()) "&a=$hash" else ""
        val isImage = Regex("""\.(png|jpe?g|gif|svg|webp)$""", RegexOption.IGNORE_CASE).containsMatchIn(resolved)
        return (if (isImage) raw else blob) + resolved + if (hash.isNotEmpty()) "#$hash" else ""
    }

    private fun normalize(path: String): String {
        val out = ArrayDeque<String>()
        path.split('/').forEach { seg ->
            when (seg) { "", "." -> {}; ".." -> if (out.isNotEmpty()) out.removeLast(); else -> out.addLast(seg) }
        }
        return out.joinToString("/")
    }

    companion object {
        /** The page: the unlock form, the decrypt script and the viewer, with the encrypted [envelopeJson]. */
        fun html(envelopeJson: String, commit: String?): String {
            val template = Portal::class.java.getResource("/portal.html")!!.readText().replace("\r\n", "\n")
            return template.replace("__COMMIT__", commit ?: "unknown").replace("\"__ENVELOPE__\"", envelopeJson)
        }

        /** The vendored scripts the page loads from `vendor/`. */
        val VENDOR_FILES = listOf("d3.min.js", "markmap-view.js", "mermaid.min.js")

        /** Reads the envelope out of an existing page, to keep it unchanged when the content is the same. */
        fun envelopeOf(page: File): Crypto.Envelope? {
            if (!page.isFile) return null
            val text = page.readText()
            val m = Regex("""<script id="payload" type="application/json">(.*?)</script>""", RegexOption.DOT_MATCHES_ALL).find(text) ?: return null
            return Crypto.Envelope.fromJson(m.groupValues[1])
        }
    }
}
