package tech.hookin.challengor.docgen

/** A node of the app mind map. [link] is relative to `documentation/generated/`. */
class Node(val label: String, val link: String? = null, val children: MutableList<Node> = mutableListOf()) {
    fun add(label: String, link: String? = null, build: Node.() -> Unit = {}): Node =
        Node(label, link).also { it.build(); children += it }

    fun count(): Int = 1 + children.sumOf { it.count() }
    fun leaves(): Int = if (children.isEmpty()) 1 else children.sumOf { it.leaves() }
}

private const val ARCH = "../02-architecture.md"

/** The whole app: modules → layers → screens → ViewModels → repositories → models → platforms, plus the docs. */
fun buildMindMap(f: Facts): Node {
    val root = Node("Challengor", "../README.md")
    root.add("Modules", "structure.md") {
        f.structure.forEach { m ->
            add("${m.name} (${m.files})", "structure.md#totals") {
                m.sourceSets.forEach { s -> add("${s.name} (${s.files})", "structure.md") }
            }
        }
    }
    root.add("Layers", "$ARCH#21-layers") {
        val common = f.repo.files.filter { it.module == "composeApp" && it.sourceSet == "commonMain" }
        fun pkgCount(prefix: String) = common.count { it.relPackage == prefix || it.relPackage.startsWith("$prefix/") }
        add("Presentation: composeApp/ui (${pkgCount("ui")})", "$ARCH#21-layers") {
            common.filter { it.relPackage.startsWith("ui") }.groupBy { it.relPackage.split('/').take(2).joinToString(".") }
                .toSortedMap().forEach { (p, l) -> add("$p (${l.size})", "structure.md") }
        }
        add("Data: composeApp/data (${pkgCount("data")})", "repositories.md") {
            common.filter { it.relPackage.startsWith("data") }.groupBy { it.relPackage.replace('/', '.') }
                .toSortedMap().forEach { (p, l) -> add("$p (${l.size})", "structure.md") }
            listOf("notifications", "focus", "worklapse").forEach { p -> if (pkgCount(p) > 0) add("$p (${pkgCount(p)})", "structure.md") }
        }
        val shared = f.repo.files.filter { it.module == "shared" && it.sourceSet == "commonMain" }
        add("Domain: shared/domain", "../04-flows.md#47-computing-progress-pure-domain") {
            shared.filter { it.relPackage == "domain" }.forEach { add(it.name.removeSuffix(".kt"), "../07-change-guide.md#72-change-a-rule-domain") }
        }
        add("Model: shared/model", "models.md") {
            shared.filter { it.relPackage == "model" }.forEach { add(it.name.removeSuffix(".kt"), "models.md") }
        }
        add("Platform source sets", "platforms.md") {
            f.repo.files.filter { it.module == "composeApp" && !it.sourceSet.endsWith("Test") && it.sourceSet != "commonMain" && it.sourceSet.isNotEmpty() }
                .groupBy { it.sourceSet }.toSortedMap(compareBy(::sourceSetSortKey)).forEach { (s, l) -> add("$s (${l.size})", "platforms.md") }
        }
    }
    root.add("Screens", "pages.md") {
        f.nav.destinations.forEach { d ->
            add(d.route + (d.composable?.let { " → $it" } ?: ""), "pages.md#${anchor(d.route)}") {
                pageViewModels(f, d).forEach { add("ViewModel: $it", "pages.md#${anchor(it)}") }
                if (d.route == "DashboardRoute") f.nav.tabs.forEach { t -> add("Tab ${t.label}" + (t.composable?.let { " → $it" } ?: ""), "pages.md#dashboard-tabs") }
                f.nav.edges.filter { it.from == d.route }.map { it.to }.distinct().sorted().forEach { add("→ $it", "pages.md#${anchor(it)}") }
            }
        }
        val embedded = f.nav.embedded.filter { it.hosts.isNotEmpty() }
        if (embedded.isNotEmpty()) add("Inside other screens", "pages.md#screens-inside-other-screens") {
            embedded.forEach { e -> add("${e.composable} (in ${e.hosts.joinToString()})", "pages.md#screens-inside-other-screens") }
        }
    }
    root.add("ViewModels", "pages.md#viewmodels") {
        f.viewModels.forEach { vm ->
            add(vm.name, "pages.md#${anchor(vm.name)}") {
                vm.uses.forEach { p -> add("$p: ${f.container.typeOf(p) ?: "?"}", f.container.typeOf(p)?.let { "repositories.md#${anchor(it)}" }) }
            }
        }
    }
    root.add("Repositories", "repositories.md") {
        f.container.components.forEach { c ->
            add("${c.property}: ${c.type}", "repositories.md#${anchor(c.type)}") {
                c.models.forEach { m -> add(m, "models.md#${anchor(f.models.firstOrNull { it.name == m }?.displayName ?: m)}") }
            }
        }
    }
    root.add("Models", "models.md") {
        f.models.groupBy { it.file.name.removeSuffix(".kt") }.toSortedMap().forEach { (file, list) ->
            add(file, "models.md") {
                list.forEach { m -> add(m.displayName + if (m.isEnum) " (enum)" else "", "models.md#${anchor(m.displayName)}") }
            }
        }
    }
    root.add("Platforms", "platforms.md") {
        f.expects.groupBy { it.file.path }.toSortedMap().forEach { (path, list) ->
            add(path.substringAfter("/src/").replace("/kotlin/tech/hookin/challengor/", ": "), "platforms.md#${anchor(":" + list.first().module)}") {
                list.forEach { e -> add("${e.name}: ${e.platforms.joinToString(", ").ifEmpty { "no platform" }}", "platforms.md#${anchor(":" + e.module)}") }
            }
        }
    }
    root.add("Docs", "../README.md") {
        DOCS.forEach { (file, title) -> add(title, "../$file") }
        add("Generated", "README.md") {
            GENERATED.forEach { (file, title) -> add(title, file) }
        }
    }
    return root
}

/** The hand-written chapters, in order. */
val DOCS = listOf(
    "01-overview.md" to "1. Overview",
    "02-architecture.md" to "2. Architecture",
    "03-data-model.md" to "3. Data model",
    "04-flows.md" to "4. Flows",
    "05-ui-navigation.md" to "5. UI and navigation",
    "06-platforms.md" to "6. Platforms",
    "07-change-guide.md" to "7. Change guide",
    "08-tests-build-release.md" to "8. Tests, build and release",
    "09-pages.md" to "9. Pages",
)

val GENERATED = listOf(
    "models.md" to "Data model",
    "navigation.md" to "Navigation",
    "pages.md" to "Pages",
    "platforms.md" to "Platform seams",
    "repositories.md" to "Repositories",
    "structure.md" to "Project structure",
    "mindmap.md" to "Mind map",
)

/** markmap markdown: headings for the first two levels, nested lists below. */
fun mindMapMarkdown(root: Node, f: Facts): String = buildString {
    append("---\ntitle: Challengor mind map\nmarkmap:\n  colorFreezeLevel: 2\n  initialExpandLevel: 2\n  maxWidth: 320\n---\n\n")
    append("<!-- Generated by tools/docgen")
    f.commit?.let { append(" from commit ").append(it) }
    append(". Do not edit: run ./gradlew :tools:docgen:run. Open with the markmap VS Code extension or https://markmap.js.org/repl, or use the portal docs/dev/. -->\n\n")
    fun link(n: Node) = if (n.link != null) "[${mdEscape(n.label)}](${n.link})" else mdEscape(n.label)
    append("# ").append(link(root)).append("\n\n")
    root.children.forEach { branch ->
        append("## ").append(link(branch)).append("\n\n")
        fun list(n: Node, depth: Int) {
            append("  ".repeat(depth)).append("- ").append(link(n)).append('\n')
            n.children.forEach { list(it, depth + 1) }
        }
        branch.children.forEach { list(it, 0) }
        append('\n')
    }
}

private fun mdEscape(s: String) = s.replace("[", "\\[").replace("]", "\\]")
