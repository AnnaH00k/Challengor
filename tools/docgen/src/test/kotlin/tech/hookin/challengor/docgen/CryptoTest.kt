package tech.hookin.challengor.docgen

import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CryptoTest {
    private val text = "{\"hello\":\"Grüße – ✔ </script>\"}".repeat(50)

    @Test
    fun roundTrip() {
        val envelope = Crypto.encrypt(text, "correct horse battery staple")
        assertEquals(text, Crypto.decrypt(envelope, "correct horse battery staple"))
    }

    @Test
    fun wrongPasswordGivesNothing() {
        val envelope = Crypto.encrypt(text, "right password")
        assertNull(Crypto.decrypt(envelope, "wrong password"))
    }

    @Test
    fun usesTheParametersThePageExpects() {
        val envelope = Crypto.encrypt(text, "pw-12345678")
        val b64 = Base64.getDecoder()
        assertTrue(envelope.iterations >= 200_000)
        assertEquals(16, b64.decode(envelope.salt).size)
        assertEquals(12, b64.decode(envelope.iv).size)
        // The JSON the page reads round-trips.
        val parsed = Crypto.Envelope.fromJson(envelope.toJson())
        assertEquals(envelope, parsed)
        assertTrue(envelope.toJson().contains("\"gzip\":true"))
    }

    /**
     * Decrypts the way the page's WebCrypto code does, step by step: PBKDF2-SHA256 (iterations and salt
     * from the envelope) → AES-GCM with a 128-bit tag at the end of the ciphertext → gunzip → UTF-8.
     */
    @Test
    fun decryptsLikeWebCrypto() {
        val envelope = Crypto.encrypt(text, "pw-12345678")
        val b64 = Base64.getDecoder()
        val key = Crypto.deriveKey("pw-12345678", b64.decode(envelope.salt), envelope.iterations)
        assertEquals(32, key.encoded.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, b64.decode(envelope.iv)))
        val plain = cipher.doFinal(b64.decode(envelope.ciphertext))
        assertEquals(text, String(Crypto.gunzip(plain), Charsets.UTF_8))
    }

    @Test
    fun freshSaltAndIvEveryTime() {
        val a = Crypto.encrypt(text, "pw-12345678")
        val b = Crypto.encrypt(text, "pw-12345678")
        assertNotEquals(a.salt, b.salt)
        assertNotEquals(a.iv, b.iv)
    }
}
