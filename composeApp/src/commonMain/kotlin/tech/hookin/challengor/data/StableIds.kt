package tech.hookin.challengor.data

import org.kotlincrypto.hash.sha2.SHA256

/**
 * An id that is the same for the same [parts] on every device: "[prefix]-" and 32 hex digits of their
 * SHA-256. Made only of characters [isSafeId] accepts. Use it where two devices must make the same
 * record from the same data (imports, upgrade steps), so a later sync doesn't get two copies.
 */
internal fun hashedId(prefix: String, vararg parts: String): String {
    val digest = SHA256().digest(parts.joinToString("\u0000").encodeToByteArray())
    return "$prefix-" + digest.take(16).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
}
