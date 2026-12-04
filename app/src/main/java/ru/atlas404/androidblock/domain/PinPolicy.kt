package ru.atlas404.androidblock.domain

/** Почему PIN не подходит (R10: 4–8 цифр). */
enum class PinProblem { TOO_SHORT, TOO_LONG, NOT_DIGITS }

object PinPolicy {
    const val MIN_LENGTH = 4
    const val MAX_LENGTH = 8

    /** null — PIN подходит. */
    fun validate(pin: String): PinProblem? = when {
        pin.length < MIN_LENGTH -> PinProblem.TOO_SHORT
        pin.length > MAX_LENGTH -> PinProblem.TOO_LONG
        pin.any { it !in '0'..'9' } -> PinProblem.NOT_DIGITS
        else -> null
    }
}
