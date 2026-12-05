package tech.hookin.challengor.docgen

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Entry point: `./gradlew :tools:docgen:run` (the Gradle task passes the repository root as the argument).
 *
 * Writes `documentation/generated/` (Markdown with Mermaid, the markmap mind map, the A4 wall-map SVGs)
 * and, if the git-ignored `docs.password` exists, the encrypted portal `docs/dev/index.html`.
 * Output is sorted and has no timestamps, so a second run without code changes changes nothing.
 */
fun main(args: Array<String>) {
    val root = File(args.firstOrNull() ?: ".").canonicalFile
    require(File(root, "settings.gradle.kts").isFile) { "Not the repository root: $root (pass the root folder as the first argument)" }
    val result = generate(root)
    println("docgen: ${result.written} file(s) changed, ${result.unchanged} unchanged in documentation/generated" +
        ", wall map ${result.wallCols} x ${result.wallRows} = ${result.wallCols * result.wallRows} A4 tiles" +
        ", class map ${result.classCols} x ${result.classRows} = ${result.classCols * result.classRows} A4 tiles")
    result.warnings.forEach { System.err.println("docgen: WARNING: $it") }
}

class Result(
    val written: Int, val unchanged: Int, val wallCols: Int, val wallRows: Int, val classCols: Int, val classRows: Int, val warnings: List<String>)

fun generate(root: File): Result {
    val repo = Repo(root)
    // The last commit that changed Kotlin code: commits of docs alone don't change the generated files.
    val commit = git(root, "log", "-1", "--format=%h", "--", "*.kt", "*.kts") ?: git(root, "rev-parse", "--short", "HEAD")
    val modelFiles = repo.files.filter {
        (it.module == "shared" && it.sourceSet == "commonMain" && it.relPackage == "model") ||
            (it.module == "composeApp" && it.sourceSet == "commonMain" && it.path.endsWith("/data/LocalState.kt"))
    }
    val models = parseModels(modelFiles)
    val modelNames = models.map { it.name }.toSet()
    val container = parseContainer(repo, modelNames)
    val viewModels = repo.files.filter { it.module == "composeApp" && it.sourceSet == "commonMain" }.flatMap { f ->
        Regex("""(?m)^(?:internal\s+)?class\s+(\w+ViewModel)\b""").findAll(f.masked).map { m ->
            ViewModelInfo(m.groupValues[1], f, containerUses(f, container), f.kdocBefore(m.range.first))
        }.toList()
    }.sortedBy { it.name }
    val gradleModules = Regex("""include\(\s*"([^"]+)"\s*\)""").findAll(File(root, "settings.gradle.kts").readText())
        .map { it.groupValues[1] }.toList()
    val facts = Facts(
        repo = repo,
        commit = null,
        models = models,
        nav = parseNavigation(repo),
        expects = parseExpects(repo),
        container = container,
        viewModels = viewModels,
        structure = collectStructure(repo, gradleModules),
    )
    val out = File(root, "documentation/generated")
    val writer = Writer()
    val mind = buildMindMap(facts)
    val wall = WallMap(mind)
    val classFiles = repo.files.filter { (it.module == "shared" || it.module == "composeApp") && it.sourceSet == "commonMain" }
    val classMap = ClassMap(parseClassBoxes(classFiles, facts.expects))
    // The commit line changes only together with real content: if everything but the line is as on disk,
    // the old line stays, so re-running after a commit (or without code changes) gives no diff.
    val previous = File(out, "README.md").takeIf { it.isFile }?.readText()
        ?.let { Regex("from commit `([0-9a-f]+)`").find(it)?.groupValues?.get(1) }
    facts.commit = previous ?: commit
    var generated = generatedMarkdown(facts, mind, wall, classMap)
    if (previous != null && previous != commit && generated.any { (name, text) -> !Writer.sameAsFile(File(out, name), text) }) {
        facts.commit = commit
        generated = generatedMarkdown(facts, mind, wall, classMap)
    }
    generated.forEach { (name, text) -> writer.write(File(out, name), text) }
    // Wall map tiles; old tiles of a bigger grid are removed.
    writePoster(File(out, "wallmap"), wall, writer)
    writePoster(File(out, "classmap"), classMap, writer)

    val warnings = mutableListOf<String>()
    wall.problems().forEach { warnings += "wall map: $it" }
    classMap.problems().forEach { warnings += "class map: $it" }
    val passwordFile = File(root, "docs.password")
    if (!passwordFile.isFile) {
        warnings += "docs.password not found in the repository root: skipped the encrypted portal docs/dev/index.html. " +
            "Create the file (one line, the password; it is git-ignored) and run ./gradlew :tools:docgen:run again."
    } else {
        val password = passwordFile.readText().trim()
        if (password.length < 8) warnings += "docs.password is shorter than 8 characters: skipped docs/dev/index.html."
        else writePortal(root, facts, mind, wall, classMap, generated, password, writer, warnings)
    }
    return Result(writer.written, writer.unchanged, wall.cols, wall.rows, classMap.cols, classMap.rows, warnings)
}

private fun writePortal(
    root: File, facts: Facts, mind: Node, wall: WallMap, classMap: ClassMap, generated: Map<String, String>,
    password: String, writer: Writer, warnings: MutableList<String>,
) {
    val vendor = File(root, "tools/docgen/vendor")
    val missing = Portal.VENDOR_FILES.filter { !File(vendor, it).isFile }
    if (missing.isNotEmpty()) { warnings += "missing vendored scripts in tools/docgen/vendor: $missing; skipped docs/dev/index.html."; return }
    val docs = mutableListOf<PortalDoc>()
    val readme = File(root, "documentation/README.md")
    if (readme.isFile) docs += PortalDoc("documentation/README.md", "Start here", readme.readText())
    DOCS.forEach { (file, title) -> File(root, "documentation/$file").takeIf { it.isFile }?.let { docs += PortalDoc("documentation/$file", title, it.readText()) } }
    File(root, "documentation/testing.md").takeIf { it.isFile }?.let { docs += PortalDoc("documentation/testing.md", "Testing", it.readText()) }
    GENERATED.forEach { (file, title) -> generated[file]?.let { docs += PortalDoc("documentation/generated/$file", "$title (generated)", it) } }
    val portal = Portal(repoUrl(root), facts.commit)
    val payload = portal.payload(docs, mind, wall, classMap)
    val page = File(root, "docs/dev/index.html")
    // Same content as the page already holds? Keep its envelope, so the file doesn't change.
    val envelope = Portal.envelopeOf(page)?.takeIf { Crypto.decrypt(it, password) == payload } ?: Crypto.encrypt(payload, password)
    writer.write(page, Portal.html(envelope.toJson(), facts.commit))
    Portal.VENDOR_FILES.forEach { name -> writer.copy(File(vendor, name), File(root, "docs/dev/vendor/$name")) }
}

private fun generatedMarkdown(facts: Facts, mind: Node, wall: WallMap, classMap: ClassMap): Map<String, String> = linkedMapOf(
    "README.md" to generatedIndex(facts, wall, classMap),
    "models.md" to modelsMarkdown(facts),
    "navigation.md" to navigationMarkdown(facts),
    "pages.md" to pagesMarkdown(facts),
    "platforms.md" to platformsMarkdown(facts),
    "repositories.md" to repositoriesMarkdown(facts),
    "structure.md" to structureMarkdown(facts),
    "mindmap.md" to mindMapMarkdown(mind, facts),
)

private fun generatedIndex(f: Facts, wall: WallMap, classMap: ClassMap): String = buildString {
    append(header("Generated documentation", f,
        "These files are written by `tools/docgen` from the source code. Never edit them by hand; change the code " +
            "(or the generator) and run `./gradlew :tools:docgen:run`. The hand-written chapters are in [`documentation/`](../README.md)."))
    append("| File | What |\n|---|---|\n")
    append("| [models.md](models.md) | Class diagram of every `@Serializable` model and `LocalState` |\n")
    append("| [navigation.md](navigation.md) | Routes and every `navigate(...)` in the NavHost |\n")
    append("| [pages.md](pages.md) | Route → composable → ViewModel → targets, tabs, embedded screens |\n")
    append("| [platforms.md](platforms.md) | Every `expect` and its `actual`s per source set and platform |\n")
    append("| [repositories.md](repositories.md) | What `AppContainer` builds, dependencies, models per repository |\n")
    append("| [structure.md](structure.md) | Modules, source sets and packages with file counts |\n")
    append("| [mindmap.md](mindmap.md) | The whole app as a [markmap](https://markmap.js.org/) mind map |\n")
    append("| [wallmap/](wallmap/) | The mind map as ").append(wall.tileCount).append(" A4 tiles (")
        .append(wall.cols).append(" × ").append(wall.rows).append(") plus `assembly.svg` (page 1) and `full.svg` |\n")
    append("| [classmap/](classmap/) | UML class diagram of every class, file and `expect` (fields, functions, lines) as ")
        .append(classMap.tileCount).append(" A4 tiles (").append(classMap.cols).append(" × ").append(classMap.rows)
        .append(") plus `assembly.svg` (page 1, with the legend) and `full.svg` |\n\n")
    append("## Numbers\n\n| What | Count |\n|---|--:|\n")
    append("| Model classes | ").append(f.models.size).append(" |\n")
    append("| Routes | ").append(f.nav.routes.size).append(" (").append(f.nav.destinations.size).append(" in the NavHost) |\n")
    append("| ViewModels | ").append(f.viewModels.size).append(" |\n")
    append("| Container components | ").append(f.container.components.size).append(" |\n")
    append("| expect declarations | ").append(f.expects.size).append(" |\n")
    append("| Mind map nodes | ").append(buildMindMap(f).count()).append(" |\n")
    append("| Class map boxes / lines | ").append(classMap.boxes.size).append(" / ").append(classMap.edges.size).append(" |\n\n")
    append("## Printing the wall map\n\nOpen the portal (`docs/dev/`, tab *Wall map*, button *Print wall map*) and print, or print `wallmap/assembly.svg` ")
    append("and the `tile-*.svg` files at 100 % on A4 portrait. Cut the left and top margin of each sheet at the cut marks, ")
    append("keep the shaded 5 mm strip on the right and bottom, and lay the next sheet over it. The label in the corner ")
    append("(e.g. `B3`: column B, row 3) and the arrows to the neighbours tell where each sheet goes.\n\n")
    append("## Printing the class map\n\nThe same way: portal tab *Class map*, button *Print class map*, or `classmap/assembly.svg` and the `tile-*.svg` ")
    append("files at 100 % on A4 portrait. The assembly page explains the boxes and lines.\n")
}

/** Writes a poster's pages into [dir] and removes old tiles of a bigger grid. */
private fun writePoster(dir: File, poster: TiledPoster, writer: Writer) {
    val files = poster.files()
    files.forEach { (name, text) -> writer.write(File(dir, name), text) }
    dir.listFiles()?.filter { it.name !in files }?.forEach { it.delete(); writer.written++ }
}

/** Writes files only when their content changes, and counts. */
class Writer {
    var written = 0
    var unchanged = 0

    fun write(file: File, text: String) {
        val normalized = text.replace("\r\n", "\n")
        if (file.isFile && file.readText().replace("\r\n", "\n") == normalized) { unchanged++; return }
        file.parentFile.mkdirs()
        file.writeText(normalized)
        written++
    }

    companion object {
        /** The file holds [text] already (line endings ignored: git may check files out with CRLF). */
        fun sameAsFile(file: File, text: String): Boolean =
            file.isFile && file.readText().replace("\r\n", "\n") == text.replace("\r\n", "\n")
    }

    fun copy(from: File, to: File) {
        if (to.isFile && to.readBytes().contentEquals(from.readBytes())) { unchanged++; return }
        to.parentFile.mkdirs()
        from.copyTo(to, overwrite = true)
        written++
    }
}

/** Output of a git command, or `null` if git isn't available. */
fun git(root: File, vararg args: String): String? = runCatching {
    val p = ProcessBuilder(listOf("git") + args).directory(root).redirectErrorStream(true).start()
    val text = p.inputStream.bufferedReader().readText().trim()
    if (!p.waitFor(20, TimeUnit.SECONDS) || p.exitValue() != 0) null else text.ifEmpty { null }
}.getOrNull()

/** `https://github.com/<owner>/<repo>` from the `origin` remote. */
fun repoUrl(root: File): String {
    val remote = git(root, "config", "--get", "remote.origin.url") ?: return "https://github.com/AnnaH00k/Challengor"
    return remote.removeSuffix(".git").replace(Regex("""^git@github\.com:"""), "https://github.com/")
}
