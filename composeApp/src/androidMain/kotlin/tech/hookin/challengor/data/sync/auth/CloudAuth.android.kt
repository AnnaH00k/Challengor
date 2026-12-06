package tech.hookin.challengor.data.sync.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import tech.hookin.challengor.data.appContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

actual fun provideSecretStore(): SecretStore = KeystoreSecretStore(appContext())

actual fun provideOAuthLauncher(): OAuthLauncher = AndroidOAuthLauncher

/** Login pages in a Custom Tab, through [OAuthActivity]; needs only the app context. */
object AndroidOAuthLauncher : OAuthLauncher {
    override val isSupported = true

    override suspend fun authorize(redirectUri: String, urlFor: (redirectUri: String) -> String): OAuthResponse? {
        val redirect = OAuthActivity.browse(appContext(), urlFor(redirectUri)) ?: return null
        if (!redirect.startsWith(redirectUri)) return null
        return OAuthResponse(redirectUri, queryOf(redirect))
    }
}

/**
 * Secrets encrypted with an AES-GCM key that never leaves the Android Keystore, stored in their own
 * SharedPreferences file ("sync_secrets", left out of backups: the key can't move to another phone).
 * A value that can't be decrypted any more counts as missing.
 */
class KeystoreSecretStore(context: Context) : SecretStore {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun get(key: String): String? {
        val stored = prefs.getString(key, null) ?: return null
        return runCatching {
            val bytes = Base64.decode(stored, Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, bytes, 0, IV_BYTES))
            cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES).decodeToString()
        }.getOrElse {
            remove(key)
            null
        }
    }

    override fun put(key: String, value: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.iv + cipher.doFinal(value.encodeToByteArray())
        prefs.edit().putString(key, Base64.encodeToString(encrypted, Base64.NO_WRAP)).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private companion object {
        const val PREFS = "sync_secrets"
        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "challengor_sync_secrets"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
