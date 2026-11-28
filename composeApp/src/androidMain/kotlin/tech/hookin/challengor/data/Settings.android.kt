package tech.hookin.challengor.data

import android.content.Context
import com.russhwolf.settings.Settings
import com.russhwolf.settings.SharedPreferencesSettings

private lateinit var appContext: Context

fun initAppContext(context: Context) {
    appContext = context.applicationContext
}

/** The application context, set by [initAppContext] at app start. */
fun appContext(): Context = appContext

actual fun provideSettings(): Settings {
    return SharedPreferencesSettings(appContext.getSharedPreferences("app_prefs", Context.MODE_PRIVATE))
}
