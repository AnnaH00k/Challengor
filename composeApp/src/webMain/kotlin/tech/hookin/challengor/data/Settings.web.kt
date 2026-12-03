package tech.hookin.challengor.data

import com.russhwolf.settings.Settings
import com.russhwolf.settings.StorageSettings
import kotlinx.browser.window
import tech.hookin.challengor.WebDemo

actual fun provideSettings(): Settings {
    // The demo (app/?demo) lives in this tab only and never touches the real data.
    return if (WebDemo.enabled) StorageSettings(window.sessionStorage) else StorageSettings()
}
