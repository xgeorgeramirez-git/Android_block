package ru.atlas404.androidblock.domain

import java.security.SecureRandom

/**
 * Хеш секрета (PIN, код восстановления): PBKDF2-HMAC-SHA256 с солью.
 * Формат хранения: `pbkdf2$<итерации>$<соль base64>$<хеш base64>`.
 */
object SecretHasher {
    const val DEFAULT_ITERATIONS = 120_000

    fun create(secret: String, random: SecureRandom = SecureRandom(), iterations: Int = DEFAULT_ITERATIONS): String = TODO()

    /** Ложь при любом повреждённом формате, без исключений. */
    fun verify(secret: String, stored: String): Boolean = TODO()
}
