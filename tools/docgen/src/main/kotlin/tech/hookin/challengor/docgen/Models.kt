package tech.hookin.challengor.docgen

/** A property of a model class: `val name: type = default`. */
data class Field(val name: String, val type: String, val hasDefault: Boolean)

/** A `@Serializable` class, object, interface or enum found in the source. */
data class ModelClass(
    val name: String,
    /** Unique id for diagrams: the simple name, or `Outer_Inner` if two classes share a simple name. */
    var id: String,
    val kind: String,
    val parent: String?,
    val supertypes: List<String>,
    val fields: List<Field>,
    val enumEntries: List<String>,
    val file: SourceFile,
    val line: Int,
    val doc: String?,
) {
    val displayName: String get() = if (parent != null) "$parent.$name" else name
    val isEnum get() = kind == "enum class"
    val isSealed get() = kind.startsWith("sealed")
}

private val declarationRegex = Regex(
    """@Serializable(?:\s*\([^)]*\))?\s*(?:@[\w.]+(?:\s*\([^)]*\))?\s*)*(?:(?:public|internal|private)\s+)?""" +
        """(data class|enum class|sealed interface|sealed class|abstract class|data object|object|class|interface)\s+(\w+)""",
)

/** Reads every `@Serializable` declaration of [files], nested ones included. */
fun parseModels(files: List<SourceFile>): List<ModelClass> {
    val result = mutableListOf<ModelClass>()
    for (f in files) parseDeclarations(f, 0, f.masked.length, null, result)
    // Simple names that clash get their outer class as a prefix.
    result.groupBy { it.name }.filter { it.value.size > 1 }.values.flatten().forEach { m ->
        m.id = (m.parent?.let { "${it}_" } ?: "") + m.name
    }
    return result.sortedWith(compareBy({ it.file.path }, { it.line }))
}

private fun parseDeclarations(f: SourceFile, from: Int, to: Int, parent: String?, out: MutableList<ModelClass>) {
    val text = f.masked
    var pos = from
    while (pos < to) {
        val m = declarationRegex.find(text, pos) ?: return
        if (m.range.first >= to) return
        val kind = m.groupValues[1]
        val name = m.groupValues[2]
        var i = m.range.last + 1
        // Type parameters.
        i = skipSpaces(text, i)
        if (i < to && text[i] == '<') i = matchingClose(text, i) + 1
        i = skipSpaces(text, i)
        // Primary constructor (possibly after `private constructor`).
        val ctor = Regex("""\G(?:(?:private|internal|public)\s+)?constructor\s*""").find(text, i)
        if (ctor != null) i = ctor.range.last + 1
        var params = ""
        if (i < to && text[i] == '(') {
            val close = matchingClose(text, i)
            // Masked: comments and string defaults are blank, the types are intact.
            params = text.substring(i + 1, close)
            i = close + 1
        }
        i = skipSpaces(text, i)
        val supertypes = mutableListOf<String>()
        if (i < to && text[i] == ':') {
            val bodyStart = findBodyStart(text, i + 1, to)
            val superText = text.substring(i + 1, bodyStart.takeIf { it >= 0 } ?: lineEnd(text, i))
            splitTopLevel(superText).forEach { s ->
                val t = s.substringBefore('(').substringBefore('<').trim().substringAfterLast('.')
                if (t.isNotEmpty() && t.first().isUpperCase()) supertypes += t
            }
            i = bodyStart.takeIf { it >= 0 } ?: lineEnd(text, i)
        }
        i = skipSpaces(text, i)
        var bodyEnd = i
        var enumEntries = emptyList<String>()
        val nested = mutableListOf<ModelClass>()
        if (i < to && text[i] == '{') {
            val close = matchingClose(text, i)
            bodyEnd = close + 1
            val body = text.substring(i + 1, close)
            if (kind == "enum class") enumEntries = parseEnumEntries(body)
            parseDeclarations(f, i + 1, close, name, nested)
        }
        val fields = splitTopLevel(params).mapNotNull { parseParam(it) }
        out += ModelClass(
            name = name,
            id = name,
            kind = kind,
            parent = parent,
            supertypes = supertypes,
            fields = fields,
            enumEntries = enumEntries,
            file = f,
            line = f.lineOf(m.range.first),
            doc = f.kdocBefore(m.range.first),
        )
        out += nested
        pos = maxOf(bodyEnd, m.range.last + 1)
    }
}

internal fun skipSpaces(text: String, from: Int): Int {
    var i = from
    while (i < text.length && text[i].isWhitespace()) i++
    return i
}

private fun lineEnd(text: String, from: Int): Int = text.indexOf('\n', from).let { if (it < 0) text.length else it }

/** The `{` opening the class body after a supertype list, or -1 if the declaration has no body. */
internal fun findBodyStart(text: String, from: Int, to: Int): Int {
    var depth = 0
    var i = from
    while (i < to) {
        val c = text[i]
        when {
            c == '(' || c == '<' -> depth++
            c == ')' || (c == '>' && text[i - 1] != '-') -> depth--
            c == '{' && depth == 0 -> return i
            c == '\n' && depth == 0 -> {
                // A body may start on the next line; anything else ends the declaration.
                val next = skipSpaces(text, i)
                if (next < to && text[next] == '{') return next
                if (next < to && text[next] == ',') { i = next; continue }
                return -1
            }
        }
        i++
    }
    return -1
}

internal fun parseEnumEntries(body: String): List<String> {
    // Entries end at the first top-level `;`.
    var depth = 0
    var end = body.length
    for (i in body.indices) {
        when (body[i]) {
            '(', '{' -> depth++
            ')', '}' -> depth--
            ';' -> if (depth == 0) { end = i; break }
        }
    }
    return splitTopLevel(body.substring(0, end)).mapNotNull { entry ->
        Regex("""^\s*(?:@\w+(?:\([^)]*\))?\s*)*([A-Z_][A-Z0-9_]*)""").find(entry)?.groupValues?.get(1)
    }
}

private fun parseParam(text: String): Field? {
    val clean = stripAnnotations(text)
    val m = Regex("""^(?:(?:private|internal|public|protected|override|open)\s+)*(val|var)\s+(\w+)\s*:\s*(.+)$""", RegexOption.DOT_MATCHES_ALL)
        .find(clean) ?: return null
    val rest = m.groupValues[3]
    val parts = splitTopLevel(rest, '=')
    val type = simplifyType(parts.firstOrNull() ?: return null)
    return Field(m.groupValues[2], type, hasDefault = parts.size > 1)
}

/** Names of model classes that [type] refers to, e.g. `Map<String, CountedSources>` → `CountedSources`. */
fun referencedModels(type: String, known: Set<String>): List<String> =
    Regex("""\b[A-Z]\w*""").findAll(type).map { it.value }.filter { it in known }.distinct().toList()

/** `"*"` for collections, `"0..1"` for nullable types, else `"1"`. */
fun cardinality(type: String): String = when {
    Regex("""^(List|Set|Map|Collection|Array)\b""").containsMatchIn(type) -> "*"
    type.endsWith("?") -> "0..1"
    else -> "1"
}
