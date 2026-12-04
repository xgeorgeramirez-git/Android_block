package ru.atlas404.androidblock.domain

enum class Transition { NONE, TURNED_OFF, TURNED_ON }

/**
 * FR-6: сторож сравнивает прошлое и текущее состояние контроля.
 * Событие журнала и уведомление — только при смене, а не на каждой проверке.
 */
object ControlTransition {
    /** [previous] null — состояние ещё ни разу не записывалось. */
    fun of(previous: Boolean?, current: Boolean): Transition = when {
        previous == current -> Transition.NONE
        current -> Transition.TURNED_ON
        else -> Transition.TURNED_OFF
    }
}
