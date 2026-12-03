package tech.hookin.challengor

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.AppPreferences
import tech.hookin.challengor.data.isLightPage
import tech.hookin.challengor.data.provideSettings

/**
 * Whether the chosen theme has a light page, kept in a tiny preferences file of its own. The first frame
 * (system bar icons) and the launcher icon need it before the data is loaded; the main preferences file
 * also holds all stored data, and reading that on the main thread would delay the launch.
 */
internal object LightPageFlag {
    private const val FILE = "ui_prefs"
    private const val KEY = "light_page"

    /** The stored flag, from the small file; falls back to the main preferences (slow) until it was written once. */
    fun read(context: Context): Boolean {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (prefs.contains(KEY)) return prefs.getBoolean(KEY, false)
        val preferences = AppPreferences(provideSettings())
        return isLightPage(preferences.theme.value, preferences.customTheme.value).also { write(context, it) }
    }

    private fun write(context: Context, lightPage: Boolean) {
        val prefs = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (prefs.contains(KEY) && prefs.getBoolean(KEY, false) == lightPage) return
        prefs.edit().putBoolean(KEY, lightPage).apply()
    }

    /** Keeps the flag in step with the theme for the app's lifetime, once the shared container is loaded. */
    fun follow(context: Context, scope: CoroutineScope) {
        val appContext = context.applicationContext
        scope.launch {
            val preferences = AppContainer.awaitShared().preferences
            combine(preferences.theme, preferences.customTheme, ::isLightPage)
                .distinctUntilChanged()
                .collect { write(appContext, it) }
        }
    }
}
