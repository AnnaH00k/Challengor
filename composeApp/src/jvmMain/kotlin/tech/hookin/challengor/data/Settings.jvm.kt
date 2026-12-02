package tech.hookin.challengor.data

import com.russhwolf.settings.PropertiesSettings
import com.russhwolf.settings.Settings
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.prefs.Preferences

/**
 * Desktop settings live in a properties file in the user's home folder. Java `Preferences`, used before,
 * refuse values over 8 KB, and the stored app data is much larger than that.
 * One shared instance, so two copies can never overwrite each other's file.
 */
actual fun provideSettings(): Settings = desktopSettings

private val settingsFile = File(System.getProperty("user.home"), ".challengor/settings.properties")

private val desktopSettings: Settings by lazy {
    val properties = Properties()
    if (settingsFile.exists()) {
        settingsFile.inputStream().use(properties::load)
    } else {
        copyOldPreferences(properties)
        save(properties)
    }
    PropertiesSettings(properties, onModify = ::save)
}

/** Takes over what earlier versions kept in Java Preferences; they are left in place. */
private fun copyOldPreferences(into: Properties) {
    runCatching {
        val old = Preferences.userRoot().node("tech.hookin.challengor")
        old.keys().forEach { key -> old.get(key, null)?.let { into.setProperty(key, it) } }
    }
}

/** Writes to a temporary file first, so a crash mid-write never leaves a half-written file behind. */
@Synchronized
private fun save(properties: Properties) {
    settingsFile.parentFile.mkdirs()
    val temp = File(settingsFile.parentFile, settingsFile.name + ".tmp")
    temp.outputStream().use { properties.store(it, "Challengor settings") }
    Files.move(temp.toPath(), settingsFile.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}
