package ru.atlas404.androidblock.domain

import java.security.SecureRandom

/** R11: код восстановления — 12 символов, показывается как XXXX-XXXX-XXXX. */
object RecoveryCode {
    /** Без похожих символов: нет O, 0, I, 1. */
    const val ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    const val LENGTH = 12

    fun generate(random: SecureRandom = SecureRandom()): String = TODO()

    /**
     * Приводит ввод к 12 символам алфавита: регистр, пробелы, дефисы,
     * русские буквы-двойники (А→A, В→B, …). null — код введён неверно.
     */
    fun normalize(input: String): String? = TODO()
}
