package tech.hookin.challengor.docgen

import java.io.File

/**
 * One Kotlin source file, read once. [masked] has the same length as [raw], but comments and the
 * contents of string and char literals are blanked out with spaces, so regexes and brace matching on it
 * never trip over a `{` in a string or a `class` in a comment. Positions in both texts are the same.
 */
class SourceFile(val root: File, val file: File) {
    val raw: String = file.readText().replace("\r\n", "\n")
    val masked: String = mask(raw)

    /** Path from the repository root with forward slashes, e.g. `shared/src/commonMain/kotlin/...`. */
    val path: String = file.relativeTo(root).invariantSeparatorsPath

    /** `composeApp`, `shared`, … : the first path segment. */
    val module: String = path.substringBefore('/')

    /** `commonMain`, `androidMain`, … : the segment after `src/`, or "" outside a source set. */
    val sourceSet: String = path.split('/').let { parts ->
        val i = parts.indexOf("src")
        if (i >= 0 && i + 1 < parts.size) parts[i + 1] else ""
    }

    /** The path below the source set's `kotlin/` folder, e.g. `tech/hookin/challengor/data/Foo.kt`. */
    val packagePath: String = path.substringAfter("/kotlin/", path)

    /** The package folder relative to `tech/hookin/challengor`, e.g. `data/billing`, "" for the base package. */
    val relPackage: String = packagePath.substringBeforeLast('/', "").removePrefix(BASE_PACKAGE_PATH).removePrefix("/")

    val name: String = file.name

    fun lineOf(index: Int): Int = raw.substring(0, index.coerceIn(0, raw.length)).count { it == '\n' } + 1

    /** The KDoc directly in front of the declaration starting at [index] (annotations may sit between), cleaned up. */
    fun kdocBefore(index: Int): String? {
        var i = index
        // Walk back over annotations and blank space to the end of a comment.
        val before = raw.substring(0, i)
        val trimmed = before.trimEnd()
        val withoutAnnotations = Regex("""(?:@[\w.]+(?:\([^()]*(?:\([^()]*\)[^()]*)*\))?\s*)+$""").find(trimmed)
            ?.let { trimmed.substring(0, it.range.first).trimEnd() } ?: trimmed
        if (!withoutAnnotations.endsWith("*/")) return null
        val start = withoutAnnotations.lastIndexOf("/**")
        if (start < 0) return null
        i = start
        val body = withoutAnnotations.substring(i + 3, withoutAnnotations.length - 2)
        return body.lines()
            .map { it.trim().removePrefix("*").trim() }
            .takeWhile { !it.startsWith("@") }
            .joinToString(" ")
            .replace(Regex("""\s+"""), " ")
            .trim()
            .takeIf { it.isNotEmpty() }
    }

    companion object {
        const val BASE_PACKAGE_PATH = "tech/hookin/challengor"
    }
}

/** Blanks comments and literal contents, keeping every position and newline. */
fun mask(text: String): String {
    val out = StringBuilder(text)
    var i = 0
    val n = text.length
    fun blank(from: Int, to: Int) {
        for (k in from until to.coerceAtMost(n)) if (out[k] != '\n') out[k] = ' '
    }
    while (i < n) {
        val c = text[i]
        when {
            c == '/' && i + 1 < n && text[i + 1] == '/' -> {
                val end = text.indexOf('\n', i).let { if (it < 0) n else it }
                blank(i, end); i = end
            }
            c == '/' && i + 1 < n && text[i + 1] == '*' -> {
                // Kotlin block comments nest.
                var depth = 1
                var j = i + 2
                while (j < n && depth > 0) {
                    if (text.startsWith("/*", j)) { depth++; j += 2 }
                    else if (text.startsWith("*/", j)) { depth--; j += 2 }
                    else j++
                }
                blank(i, j); i = j
            }
            text.startsWith("\"\"\"", i) -> {
                val end = text.indexOf("\"\"\"", i + 3).let { if (it < 0) n else it + 3 }
                // Raw strings can end with more quotes, e.g. """a"""".
                var e = end
                while (e < n && text[e] == '"') e++
                blank(i + 3, e - 3); i = e
            }
            c == '"' -> {
                var j = i + 1
                while (j < n && text[j] != '"' && text[j] != '\n') {
                    if (text[j] == '\\') j++
                    j++
                }
                blank(i + 1, j); i = j + 1
            }
            c == '\'' -> {
                // Char literal: 'a', '\n', 'A'. Anything else (rare) is left alone.
                val m = Regex("""'(\\u[0-9a-fA-F]{4}|\\.|[^'\\\n])'""").matchAt(text, i)
                if (m != null) { blank(i + 1, m.range.last); i = m.range.last + 1 } else i++
            }
            else -> i++
        }
    }
    return out.toString()
}

/** Index of the bracket closing the one at [open] in [text] (which should be masked), or -1. */
fun matchingClose(text: String, open: Int): Int {
    val o = text[open]
    val c = when (o) { '(' -> ')'; '{' -> '}'; '[' -> ']'; '<' -> '>'; else -> return -1 }
    var depth = 0
    for (i in open until text.length) {
        val ch = text[i]
        if (ch == o) depth++
        else if (ch == c && !(c == '>' && i > 0 && text[i - 1] == '-')) {
            depth--
            if (depth == 0) return i
        }
    }
    return -1
}

/** Splits [text] at commas that are not inside (), <>, {} or []. */
fun splitTopLevel(text: String, separator: Char = ','): List<String> {
    val parts = mutableListOf<String>()
    var depth = 0
    var start = 0
    for (i in text.indices) {
        val ch = text[i]
        when {
            ch == '(' || ch == '{' || ch == '[' || ch == '<' -> depth++
            ch == ')' || ch == '}' || ch == ']' -> depth--
            ch == '>' && !(i > 0 && text[i - 1] == '-') -> depth--
            ch == separator && depth == 0 -> { parts += text.substring(start, i); start = i + 1 }
        }
    }
    parts += text.substring(start)
    return parts.map { it.trim() }.filter { it.isNotEmpty() }
}

/** Removes annotations like `@Serializable(with = X::class)` from a type or parameter text. */
fun stripAnnotations(text: String): String {
    val sb = StringBuilder()
    var i = 0
    while (i < text.length) {
        if (text[i] == '@') {
            var j = i + 1
            while (j < text.length && (text[j].isLetterOrDigit() || text[j] == '.' || text[j] == '_' || text[j] == ':')) j++
            while (j < text.length && text[j] == ' ') j++
            if (j < text.length && text[j] == '(') {
                val close = matchingClose(text, j)
                j = if (close < 0) text.length else close + 1
            }
            i = j
        } else {
            sb.append(text[i]); i++
        }
    }
    return sb.toString().replace(Regex("""\s+"""), " ").trim()
}

/** Shortens `kotlinx.datetime.LocalDate` to `LocalDate` everywhere in a type text. */
fun simplifyType(type: String): String =
    stripAnnotations(type).replace(Regex("""\b(?:[a-z][\w]*\.)+([A-Z])"""), "$1").replace(Regex("""\s*([<>,?])\s*""")) {
        when (it.groupValues[1]) { "," -> ", "; else -> it.groupValues[1] }
    }

/** All Kotlin files of the repository, sorted by path (worktrees, build output and this tool's tests excluded). */
class Repo(val root: File) {
    val files: List<SourceFile> by lazy {
        root.walkTopDown()
            .onEnter { dir ->
                val name = dir.name
                dir == root || (name != "build" && name != ".git" && name != ".gradle" && name != ".claude" &&
                    name != "node_modules" && name != ".kotlin" && name != ".idea" && !(dir.parentFile == root && name == "docs"))
            }
            .filter { it.isFile && it.extension == "kt" }
            .map { SourceFile(root, it) }
            .sortedBy { it.path }
            .toList()
    }

    fun file(path: String): SourceFile? = files.firstOrNull { it.path == path }

    fun inModule(module: String) = files.filter { it.module == module }

    /** The file declaring `class|object|interface [name]` in [module], preferring `commonMain`. */
    fun declaring(name: String, module: String = "composeApp"): SourceFile? {
        val re = Regex("""\b(?:class|object|interface)\s+$name\b""")
        return inModule(module).sortedBy { if (it.sourceSet == "commonMain") 0 else 1 }
            .firstOrNull { re.containsMatchIn(it.masked) }
    }
}

/** The text of [lines] joined with LF and a final newline. */
fun lines(vararg parts: String) = parts.joinToString("\n", postfix = "\n")
