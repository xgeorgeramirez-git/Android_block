package ru.atlas404.androidblock.domain

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Хеш секрета (PIN, код восстановления): PBKDF2-HMAC-SHA256 с солью.
 * Формат хранения: `pbkdf2$<итерации>$<соль base64>$<хеш base64>`.
 */
object SecretHasher {
    const val DEFAULT_ITERATIONS = 120_000

    private const val PREFIX = "pbkdf2"
    private const val SALT_BYTES = 16
    private const val KEY_BITS = 256

    fun create(secret: String, random: SecureRandom = SecureRandom(), iterations: Int = DEFAULT_ITERATIONS): String {
        require(iterations > 0)
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val hash = derive(secret, salt, iterations)
        val b64 = Base64.getEncoder()
        return "$PREFIX$$iterations$${b64.encodeToString(salt)}$${b64.encodeToString(hash)}"
    }

    /** Ложь при любом повреждённом формате, без исключений. */
    fun verify(secret: String, stored: String): Boolean {
        val parts = stored.split("$")
        if (parts.size != 4 || parts[0] != PREFIX) return false
        val iterations = parts[1].toIntOrNull()?.takeIf { it > 0 } ?: return false
        return try {
            val salt = Base64.getDecoder().decode(parts[2])
            val expected = Base64.getDecoder().decode(parts[3])
            if (salt.isEmpty() || expected.isEmpty()) return false
            MessageDigest.isEqual(derive(secret, salt, iterations), expected)
        } catch (e: IllegalArgumentException) {
            false
        }
    }

    private fun derive(secret: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(secret.toCharArray(), salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
