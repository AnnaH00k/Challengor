package tech.hookin.challengor

/**
 * The web app runs as a demo when opened as `app/?demo` (the landing page embeds it).
 * Then it keeps its data in sessionStorage, so a visitor's real web-app data in localStorage
 * is never touched and every tab starts fresh with the demo user "Charlotte".
 * Set by main() before anything reads the settings.
 */
object WebDemo {
    var enabled = false
        internal set

    /** True if the query string (e.g. `?demo` or `?x=1&demo=1`) has a `demo` parameter, like URLSearchParams.has. */
    fun isDemoQuery(search: String): Boolean =
        search.removePrefix("?").split('&').any { it.substringBefore('=') == "demo" }
}
