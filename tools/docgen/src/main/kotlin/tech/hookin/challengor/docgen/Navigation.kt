package tech.hookin.challengor.docgen

/** A typed destination from `Routes.kt`. */
data class Route(val name: String, val params: List<Field>, val doc: String?, val line: Int)

/** One `navigate(...)`/`resetTo(...)` found in the navigation host: from a route (or a global host element) to a route. */
data class NavEdge(val from: String, val to: String, val via: String)

/** A `composable<Route> { ... }` destination of the NavHost. */
data class Destination(val route: String, val composable: String?, val viewModel: String?, val line: Int)

/** A section (tab) of the dashboard and the screen it shows. */
data class DashboardTab(val name: String, val label: String, val composable: String?)

/** A `*Screen` composable that no route shows directly: a tab, a segment or a part of another screen. */
data class EmbeddedScreen(val composable: String, val file: SourceFile, val hosts: List<String>, val viewModels: List<String>, val doc: String?)

class Navigation(
    val routes: List<Route>,
    val destinations: List<Destination>,
    val edges: List<NavEdge>,
    val startRoutes: List<String>,
    val tabs: List<DashboardTab>,
    val embedded: List<EmbeddedScreen>,
    val routesFile: String?,
    val hostFile: String?,
) {
    val unreachedRoutes: List<Route> get() = routes.filter { r -> destinations.none { it.route == r.name } }
}

private const val UI = "composeApp/src/commonMain/kotlin/tech/hookin/challengor/ui"

fun parseNavigation(repo: Repo): Navigation {
    val routesFile = repo.files.firstOrNull { it.path.endsWith("ui/navigation/Routes.kt") && it.sourceSet == "commonMain" }
    val routes = mutableListOf<Route>()
    if (routesFile != null) {
        val re = Regex("""(?:data\s+)?(object|class)\s+(\w+Route)\b""")
        re.findAll(routesFile.masked).forEach { m ->
            var params = emptyList<Field>()
            val after = m.range.last + 1
            if (m.groupValues[1] == "class" && after < routesFile.masked.length && routesFile.masked[after] == '(') {
                val close = matchingClose(routesFile.masked, after)
                params = splitTopLevel(routesFile.masked.substring(after + 1, close)).mapNotNull { p ->
                    Regex("""(?:val|var)\s+(\w+)\s*:\s*([^=]+)(=.*)?""").find(stripAnnotations(p))?.let {
                        Field(it.groupValues[1], simplifyType(it.groupValues[2]), it.groupValues[3].isNotEmpty())
                    }
                }
            }
            routes += Route(m.groupValues[2], params, routesFile.kdocBefore(m.range.first), routesFile.lineOf(m.range.first))
        }
    }
    val routeNames = routes.map { it.name }.toSet()

    // The NavHost: the file with `composable<...Route>` calls.
    val host = repo.files.firstOrNull { it.module == "composeApp" && Regex("""composable<\w+Route>""").containsMatchIn(it.masked) }
    val destinations = mutableListOf<Destination>()
    val edges = sortedSetOf<NavEdge>(compareBy({ it.from }, { it.to }, { it.via }))
    val starts = sortedSetOf<String>()
    if (host != null) {
        val text = host.masked
        val blocks = Regex("""composable<(\w+)>\s*\{""").findAll(text).map { m ->
            val open = m.range.last
            Triple(m.groupValues[1], m.range.first, matchingClose(text, open))
        }.toList()
        for ((route, start, end) in blocks) {
            val body = text.substring(start, end)
            val composable = Regex("""\b([A-Z]\w*Screen)\s*\(""").find(body)?.groupValues?.get(1)
            val vm = Regex("""\b([A-Z]\w*ViewModel)\s*\(""").find(body)?.groupValues?.get(1)
            destinations += Destination(route, composable, vm, host.lineOf(start))
        }
        // Every navigation call, attributed to the destination block it sits in.
        val navRe = Regex("""\b(navigate|resetTo)\s*\(""")
        navRe.findAll(text).forEach { m ->
            val open = m.range.last
            val close = matchingClose(text, open)
            if (close < 0) return@forEach
            val args = text.substring(open + 1, close)
            val targets = routeTargets(args, routeNames)
            if (targets.isEmpty()) return@forEach
            val block = blocks.firstOrNull { m.range.first in it.second..it.third }
            val lineStart = text.lastIndexOf('\n', m.range.first) + 1
            val linePrefix = text.substring(lineStart, m.range.first)
            // The callback the call sits in, e.g. `onCreated = { id ->` (possibly on an earlier line).
            val window = text.substring(maxOf(block?.second ?: 0, lineStart - 300), m.range.first)
            val via = Regex("""(\w+)\s*=\s*\{[^{}]*$""").find(window)?.groupValues?.get(1)
                ?: Regex("""^\s*([A-Z]\w*)\s*\(""").find(linePrefix)?.groupValues?.get(1)
                ?: Regex("""val\s+(\w+)\s*=[^\n]*\n[^\n]*$""").find(text.substring(maxOf(0, lineStart - 300), m.range.first))?.groupValues?.get(1)
                ?: if (m.groupValues[1] == "resetTo") "user changed" else "link"
            val from = when {
                block != null -> block.first
                // A host element floating over every screen, e.g. RecordingBubble(onStopped = { navigate(...) }).
                Regex("""^\s*([A-Z]\w*)\s*\(""").find(linePrefix) != null ->
                    Regex("""^\s*([A-Z]\w*)\s*\(""").find(linePrefix)!!.groupValues[1]
                else -> "App"
            }
            targets.forEach { edges += NavEdge(from, it, via) }
        }
        Regex("""startDestination\s*=\s*([^\n]+)""").find(text)?.let { m ->
            starts += routeTargets(m.groupValues[1], routeNames)
        }
    }

    // Dashboard tabs: `enum class DashboardSection` and the `DashboardSection.X -> Screen(` branches.
    val tabs = mutableListOf<DashboardTab>()
    val dashboard = repo.files.firstOrNull { Regex("""enum\s+class\s+DashboardSection\b""").containsMatchIn(it.masked) }
    if (dashboard != null) {
        val m = Regex("""enum\s+class\s+DashboardSection[^{]*\{""").find(dashboard.masked)!!
        val close = matchingClose(dashboard.masked, m.range.last)
        val body = dashboard.raw.substring(m.range.last + 1, close)
        Regex("""^\s*([A-Z_]+)\s*\(\s*"([^"]*)"""", RegexOption.MULTILINE).findAll(body).forEach { e ->
            val name = e.groupValues[1]
            val screen = Regex("""DashboardSection\.$name\s*->\s*([A-Z]\w*)\s*\(""").find(dashboard.masked)?.groupValues?.get(1)
            tabs += DashboardTab(name, e.groupValues[2], screen)
        }
    }

    // Screens shown inside other screens (no route of their own).
    val shownByRoute = destinations.mapNotNull { it.composable }.toSet()
    val screenRe = Regex("""(?m)^(?:internal\s+|public\s+)?fun\s+([A-Z]\w*(?:Screen|Hub))\s*\(""")
    val uiFiles = repo.files.filter { it.path.startsWith(UI) }
    val embedded = mutableListOf<EmbeddedScreen>()
    uiFiles.forEach { f ->
        screenRe.findAll(f.masked).map { it.groupValues[1] to it.range.first }.distinctBy { it.first }.forEach { (name, at) ->
            if (name in shownByRoute) return@forEach
            val callRe = Regex("""\b$name\s*\(""")
            // Calls in the screen's own file are previews or overloads, not hosts.
            val hosts = uiFiles.filter { other -> other !== f }.filter { other ->
                callRe.findAll(other.masked).any { c -> !Regex("""fun\s+$""").containsMatchIn(other.masked.substring(maxOf(0, c.range.first - 6), c.range.first)) }
            }.map { it.name.removeSuffix(".kt") }.distinct().sorted()
            val vms = viewModelsOf(f, name, at)
            embedded += EmbeddedScreen(name, f, hosts, vms, f.kdocBefore(at))
        }
    }
    return Navigation(
        routes = routes,
        destinations = destinations.sortedBy { it.line },
        edges = edges.toList(),
        startRoutes = starts.toList(),
        tabs = tabs,
        embedded = embedded.sortedBy { it.composable },
        routesFile = routesFile?.path,
        hostFile = host?.path,
    )
}

/** Route names built in [args]: `FooRoute`, `FooRoute(...)` or a lower-case builder like `fooRoute(...)`. */
private fun routeTargets(args: String, routes: Set<String>): List<String> =
    Regex("""\b(\w+Route)\b""").findAll(args).map { it.value.replaceFirstChar { c -> c.uppercaseChar() } }
        .filter { it in routes }.distinct().toList()

/** ViewModel types used in the signature or body of the composable [name] declared at [at] in [f]. */
fun viewModelsOf(f: SourceFile, name: String, at: Int): List<String> {
    val text = f.masked
    val open = text.indexOf('(', at)
    val close = if (open >= 0) matchingClose(text, open) else -1
    val bodyOpen = if (close >= 0) text.indexOf('{', close) else -1
    val bodyClose = if (bodyOpen >= 0) matchingClose(text, bodyOpen) else -1
    val region = if (open >= 0 && bodyClose > 0) text.substring(open, bodyClose) else ""
    val used = Regex("""\b([A-Z]\w*ViewModel)\b""").findAll(region).map { it.value }.filter { it != "ViewModel" }
    // Convention: FooScreen next to FooViewModel.kt (the screen may create it in a nested composable).
    val prefix = name.removeSuffix("Screen").removeSuffix("Hub")
    val sibling = "${prefix}ViewModel".takeIf { java.io.File(f.file.parentFile, "$it.kt").isFile }
    return (used + listOfNotNull(sibling)).distinct().sorted().toList()
}
