package tech.hookin.challengor.docgen

/** A long-lived object that `AppContainer` builds, e.g. `val challenges = ChallengeRepository(store, clock)`. */
data class Component(
    /** The property name on the container, e.g. `challenges`. */
    val property: String,
    /** The class (or factory) it is built from, e.g. `ChallengeRepository`. */
    val type: String,
    /** Constructor arguments that are other container properties or constructor parameters. */
    val dependencies: List<String>,
    val lazy: Boolean,
    val file: SourceFile?,
    /** Model classes the component's source file refers to. */
    val models: List<String>,
    val doc: String?,
) {
    val isRepository get() = type.endsWith("Repository")
}

/** A constructor parameter of `AppContainer` (a seam tests replace), e.g. `photoStorage: PhotoStorage = providePhotoStorage()`. */
data class ContainerParam(val name: String, val type: String, val default: String?)

class ContainerInfo(val file: SourceFile?, val params: List<ContainerParam>, val components: List<Component>) {
    fun typeOf(property: String): String? = components.firstOrNull { it.property == property }?.type
        ?: params.firstOrNull { it.name == property }?.type
}

fun parseContainer(repo: Repo, modelNames: Set<String>): ContainerInfo {
    val f = repo.files.firstOrNull { it.path.endsWith("/data/AppContainer.kt") && it.sourceSet == "commonMain" }
        ?: return ContainerInfo(null, emptyList(), emptyList())
    val text = f.masked
    val classMatch = Regex("""class\s+AppContainer\s*\(""").find(text) ?: return ContainerInfo(f, emptyList(), emptyList())
    val paramsOpen = classMatch.range.last
    val paramsClose = matchingClose(text, paramsOpen)
    val params = splitTopLevel(text.substring(paramsOpen + 1, paramsClose)).mapNotNull { p ->
        Regex("""^(?:(?:private|internal)\s+)?(?:val\s+|var\s+)?(\w+)\s*:\s*([^=]+?)\s*(?:=\s*(.+))?$""", RegexOption.DOT_MATCHES_ALL)
            .find(stripAnnotations(p))?.let { ContainerParam(it.groupValues[1], simplifyType(it.groupValues[2]), it.groupValues[3].trim().ifEmpty { null }) }
    }
    val bodyOpen = text.indexOf('{', paramsClose)
    val bodyClose = matchingClose(text, bodyOpen)
    // Only the class's own top level: skip nested blocks (init, functions, companion).
    val topLevel = StringBuilder()
    var depth = 0
    for (i in bodyOpen + 1 until bodyClose) {
        val c = text[i]
        if (c == '{') depth++
        if (depth == 0) topLevel.append(c) else topLevel.append(if (c == '\n') '\n' else ' ')
        if (c == '}') depth--
    }
    val names = mutableListOf<String>()
    val components = mutableListOf<Component>()
    // Public (or internal) properties only; private helpers like a coroutine scope aren't components.
    val propRe = Regex("""(?m)^[ \t]*((?:internal\s+)?val)\s+(\w+)\s*(?::\s*([\w<>, ?]+?))?\s*(=|by\s+lazy)""")
    propRe.findAll(topLevel).forEach { m ->
        val property = m.groupValues[2]
        val declared = m.groupValues[3].trim()
        val isLazy = m.groupValues[4].startsWith("by")
        val declStart = bodyOpen + 1 + m.groups[1]!!.range.first
        val start = m.range.last + 1
        val absStart = bodyOpen + 1 + start
        // The expression: up to the end of the call (or of the lazy block).
        val exprText = if (isLazy) {
            val open = text.indexOf('{', absStart)
            text.substring(open + 1, matchingClose(text, open))
        } else {
            val callStart = Regex("""\s*(\w+)\s*\(""").matchAt(text, absStart)
            if (callStart == null) "" else {
                val open = callStart.range.last
                text.substring(absStart, matchingClose(text, open) + 1)
            }
        }
        val call = Regex("""\b([A-Za-z]\w*)\s*\(""").find(exprText) ?: return@forEach
        val factory = call.groupValues[1]
        val type = when {
            declared.isNotEmpty() -> declared.substringBefore('<')
            factory.first().isUpperCase() -> factory
            else -> return@forEach
        }
        val argsOpen = exprText.indexOf('(', call.range.first)
        val args = exprText.substring(argsOpen + 1, matchingClose(exprText, argsOpen).coerceAtLeast(argsOpen + 1))
        val known = (names + params.map { it.name } + listOf("settings", "clock")).toSet()
        val deps = Regex("""\b([a-z]\w*)\b""").findAll(args).map { it.value }.filter { it in known }.distinct().toList()
        val source = repo.declaring(type)
        val models = source?.let { s ->
            Regex("""\b[A-Z]\w*""").findAll(s.masked).map { it.value }.filter { it in modelNames }.distinct().sorted().toList()
        } ?: emptyList()
        val doc = f.kdocBefore(declStart)
        components += Component(property, type, deps, isLazy, source, models, doc)
        names += property
    }
    return ContainerInfo(f, params, components)
}

/** Container properties a ViewModel (or any file) uses through `container.<property>`. */
fun containerUses(file: SourceFile, info: ContainerInfo): List<String> =
    Regex("""\bcontainer\s*\.\s*(\w+)""").findAll(file.masked).map { it.groupValues[1] }
        .filter { p -> info.components.any { it.property == p } }.distinct().sorted().toList()
