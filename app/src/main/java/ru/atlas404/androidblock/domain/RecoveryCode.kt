package ru.atlas404.androidblock.domain

import java.security.SecureRandom

/** R11: код восстановления — 12 символов, показывается как XXXX-XXXX-XXXX. */
object RecoveryCode {
    /** Без похожих символов: нет O, 0, I, 1. */
    const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    const val LENGTH = 12

    private val CYRILLIC_TWINS = mapOf(
        'А' to 'A', 'В' to 'B', 'Е' to 'E', 'К' to 'K', 'М' to 'M', 'Н' to 'H',
        'Р' to 'P', 'С' to 'C', 'Т' to 'T', 'Х' to 'X', 'У' to 'Y',
    )

    fun generate(random: SecureRandom = SecureRandom()): String {
        val raw = CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] }
        return String(raw).chunked(4).joinToString("-")
    }

    /**
     * Приводит ввод к 12 символам алфавита: регистр, пробелы, дефисы,
     * русские буквы-двойники (А→A, В→B, …). null — код введён неверно.
     */
    fun normalize(input: String): String? {
        val cleaned = input.uppercase()
            .filterNot { it.isWhitespace() || it == '-' }
            .map { CYRILLIC_TWINS[it] ?: it }
            .joinToString("")
        if (cleaned.length != LENGTH || cleaned.any { it !in ALPHABET }) return null
        return cleaned
    }
}
