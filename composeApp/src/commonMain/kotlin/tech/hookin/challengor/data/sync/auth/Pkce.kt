package tech.hookin.challengor.data.sync.auth

import org.kotlincrypto.hash.sha2.SHA256
import kotlin.io.encoding.Base64
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * PKCE (RFC 7636) for public clients: the app sends a hash of a random [newVerifier] with the login
 * and the verifier itself with the code exchange, so a stolen code is useless.
 */
object Pkce {
    private val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)

    /**
     * 64 characters from the base64url alphabet. The bytes come from [Uuid.random], which uses the
     * platform's secure random (SecureRandom, SecRandom, crypto.getRandomValues) on every target.
     */
    fun newVerifier(): String = base64Url.encode(randomBytes(48))

    /** The "S256" code challenge of [verifier]: base64url(SHA-256(verifier)) without padding. */
    fun challenge(verifier: String): String = base64Url.encode(SHA256().digest(verifier.encodeToByteArray()))

    /** A random "state" to match the login answer to this login. */
    fun newState(): String = base64Url.encode(randomBytes(16))

    @OptIn(ExperimentalUuidApi::class)
    private fun randomBytes(count: Int): ByteArray {
        val out = ByteArray(count)
        var filled = 0
        while (filled < count) {
            val bytes = Uuid.random().toByteArray()
            // Bytes 6 and 8 carry the UUID version and variant bits; the rest is random.
            for (i in bytes.indices) {
                if (i == 6 || i == 8 || filled == count) continue
                out[filled++] = bytes[i]
            }
        }
        return out
    }
}
