package tech.hookin.challengor.data.sync.auth

import com.russhwolf.settings.Settings

/**
 * Small secrets of this device, e.g. cloud login tokens. Never synced and never in [tech.hookin.challengor.data.LocalState].
 * Android: encrypted with a Keystore key · iOS: Keychain · desktop and web: plain [Settings] (see [SettingsSecretStore]).
 */
interface SecretStore {
    fun get(key: String): String?
    fun put(key: String, value: String)
    fun remove(key: String)
}

/** This platform's [SecretStore]. */
expect fun provideSecretStore(): SecretStore

/**
 * Secrets in plain [Settings] under a "secret_" prefix: java.util.prefs on desktop, localStorage in the
 * browser. Weaker than a keychain (other programs of the same user, or scripts on the same site, could
 * read them), but these platforms have nothing better without a native helper.
 */
class SettingsSecretStore(private val settings: Settings, private val prefix: String = "secret_") : SecretStore {
    override fun get(key: String): String? = settings.getStringOrNull(prefix + key)
    override fun put(key: String, value: String) = settings.putString(prefix + key, value)
    override fun remove(key: String) = settings.remove(prefix + key)
}

/** Keeps secrets in memory only; for tests. */
class MemorySecretStore : SecretStore {
    val values = HashMap<String, String>()
    override fun get(key: String): String? = values[key]
    override fun put(key: String, value: String) {
        values[key] = value
    }

    override fun remove(key: String) {
        values.remove(key)
    }
}
