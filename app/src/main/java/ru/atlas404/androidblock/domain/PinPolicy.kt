package ru.atlas404.androidblock.domain

/** Почему PIN не подходит (R10: 4–8 цифр). */
enum class PinProblem { TOO_SHORT, TOO_LONG, NOT_DIGITS }

object PinPolicy {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 8

    /** null — PIN подходит. */
    fun validate(pin: String): PinProblem? = TODO()
}
