package tech.hookin.challengor.docgen

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encryption of the portal content, matching the WebCrypto code in the page (see `Portal.kt`):
 * gzip → AES-256-GCM (128-bit tag appended to the ciphertext, as WebCrypto expects), key from
 * PBKDF2-HMAC-SHA256 over the password with a random 16-byte salt; random 12-byte IV.
 */
object Crypto {
    const val ITERATIONS = 310_000
    const val SALT_BYTES = 16
    const val IV_BYTES = 12
    const val KEY_BITS = 256
    const val TAG_BITS = 128

    /** What the page needs to decrypt; all binary values Base64. */
    data class Envelope(val iterations: Int, val salt: String, val iv: String, val ciphertext: String) {
        fun toJson(): String =
            "{\"v\":1,\"kdf\":\"PBKDF2-SHA256\",\"iter\":$iterations,\"cipher\":\"AES-256-GCM\",\"gzip\":true," +
                "\"salt\":\"$salt\",\"iv\":\"$iv\",\"ct\":\"$ciphertext\"}"

        companion object {
            fun fromJson(json: String): Envelope? {
                fun str(key: String) = Regex("\"$key\":\"([^\"]*)\"").find(json)?.groupValues?.get(1)
                val iter = Regex("\"iter\":(\\d+)").find(json)?.groupValues?.get(1)?.toIntOrNull() ?: return null
                return Envelope(iter, str("salt") ?: return null, str("iv") ?: return null, str("ct") ?: return null)
            }
        }
    }

    private val random = SecureRandom()

    fun deriveKey(password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, KEY_BITS)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }

    fun encrypt(plaintext: String, password: String, iterations: Int = ITERATIONS): Envelope {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(password, salt, iterations), GCMParameterSpec(TAG_BITS, iv))
        val ct = cipher.doFinal(gzip(plaintext.toByteArray(Charsets.UTF_8)))
        val b64 = Base64.getEncoder()
        return Envelope(iterations, b64.encodeToString(salt), b64.encodeToString(iv), b64.encodeToString(ct))
    }

    /** The plaintext, or `null` if the password is wrong or the data was changed. */
    fun decrypt(envelope: Envelope, password: String): String? = runCatching {
        val b64 = Base64.getDecoder()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, deriveKey(password, b64.decode(envelope.salt), envelope.iterations), GCMParameterSpec(TAG_BITS, b64.decode(envelope.iv)))
        String(gunzip(cipher.doFinal(b64.decode(envelope.ciphertext))), Charsets.UTF_8)
    }.getOrNull()

    fun gzip(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    fun gunzip(bytes: ByteArray): ByteArray = GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }
}
