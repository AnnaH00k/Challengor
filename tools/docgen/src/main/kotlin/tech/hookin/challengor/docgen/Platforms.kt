package tech.hookin.challengor.docgen

/** An `expect` declaration and the source sets that hold an `actual` for it. */
data class ExpectDecl(
    val module: String,
    val kind: String,
    val name: String,
    val signature: String,
    val file: SourceFile,
    val line: Int,
    val actualSourceSets: List<String>,
    val actualFiles: List<String>,
) {
    /** The platforms that get an implementation, following the source-set hierarchy of [PLATFORM_SOURCE_SETS]. */
    val platforms: List<String>
        get() = PLATFORM_SOURCE_SETS.filter { (platform, sets) ->
            // An expect outside commonMain (e.g. in mobileMain) only exists on that group's platforms.
            if (file.sourceSet != "commonMain" && file.sourceSet !in sets) return@filter false
            if (platform == "web") {
                // The web app is built for js and wasmJs: both need an actual, or webMain one for both.
                "webMain" in actualSourceSets || ("jsMain" in actualSourceSets && "wasmJsMain" in actualSourceSets)
            } else {
                sets.any { it in actualSourceSets }
            }
        }.map { it.first }
}

/**
 * Which source sets compile into which platform. Mirrors `applyDefaultHierarchyTemplate` in
 * `composeApp/build.gradle.kts` (groups `nonWeb` = android + ios + jvm, `mobile` = android + ios).
 */
val PLATFORM_SOURCE_SETS: List<Pair<String, List<String>>> = listOf(
    "android" to listOf("androidMain", "nonWebMain", "mobileMain"),
    "ios" to listOf("iosMain", "iosArm64Main", "iosSimulatorArm64Main", "iosX64Main", "nonWebMain", "mobileMain", "appleMain", "nativeMain"),
    "desktop" to listOf("jvmMain", "nonWebMain"),
    "web" to listOf("webMain", "jsMain", "wasmJsMain"),
)

/** Order of source-set columns in tables; others follow alphabetically. */
val SOURCE_SET_ORDER = listOf("commonMain", "nonWebMain", "mobileMain", "androidMain", "iosMain", "jvmMain", "webMain", "jsMain", "wasmJsMain")

fun sourceSetSortKey(s: String): String = SOURCE_SET_ORDER.indexOf(s).let { if (it < 0) "9$s" else "$it" }

private val expectRe = Regex("""(?m)^[ \t]*((?:@\w+\s+)*)((?:public|internal|private)\s+)?expect\s+(fun|val|var|class|object|interface|annotation class|enum class)\s+((?:[A-Z]\w*(?:<[^>]*>)?\.)?)(`?\w+`?)""")

fun parseExpects(repo: Repo): List<ExpectDecl> {
    val result = mutableListOf<ExpectDecl>()
    val modules = repo.files.filter { !it.sourceSet.endsWith("Test") && it.sourceSet.isNotEmpty() }.groupBy { it.module }
    for ((module, files) in modules.toSortedMap()) {
        for (f in files) {
            expectRe.findAll(f.masked).forEach { m ->
                val kind = m.groupValues[3]
                val receiver = m.groupValues[4]
                val name = m.groupValues[5]
                val lineEnd = f.raw.indexOf('\n', m.range.first).let { if (it < 0) f.raw.length else it }
                val signature = f.raw.substring(m.range.first, lineEnd).trim().removeSuffix("{").trim()
                val actualRe = Regex("""\bactual\s+(?:\w+\s+)*?(?:$kind|typealias)\s+${Regex.escape(receiver)}$name\b""")
                val actuals = files.filter { it !== f && it.sourceSet != f.sourceSet && actualRe.containsMatchIn(it.masked) }
                result += ExpectDecl(
                    module = module,
                    kind = kind,
                    name = receiver + name,
                    signature = signature.replace(Regex("""\s+"""), " "),
                    file = f,
                    line = f.lineOf(m.range.first),
                    actualSourceSets = actuals.map { it.sourceSet }.distinct().sortedBy(::sourceSetSortKey),
                    actualFiles = actuals.map { it.path }.sorted(),
                )
            }
        }
    }
    return result.sortedWith(compareBy({ it.module }, { it.file.path }, { it.line }))
}
