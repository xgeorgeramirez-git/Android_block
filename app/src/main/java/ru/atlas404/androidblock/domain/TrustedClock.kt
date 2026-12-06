package ru.atlas404.androidblock.domain

import kotlin.math.abs

/** Последняя точка надёжных часов: настенные, монотонные (с загрузки) и надёжное время в этот момент. */
data class ClockAnchor(val wallMs: Long, val elapsedMs: Long, val trustedMs: Long)

/** Шаг надёжных часов: надёжное «сейчас», новая точка и признак «изменено время» (в журнал). */
data class ClockStep(val trustedMs: Long, val anchor: ClockAnchor, val changed: Boolean)

/**
 * R6: надёжные часы. В одной загрузке время идёт по монотонным часам — перевод настенных
 * часов (назад или дата вперёд) день не меняет. После перезагрузки — max(настенные, прошлое надёжное).
 */
object TrustedClock {
    /** Расхождение настенных и надёжных часов от 2 минут — «изменено время»; меньше — дрейф/синхронизация. */
    const val JUMP_MS = 120_000L

    fun advance(prev: ClockAnchor?, now: Now): ClockStep {
        if (prev == null) {
            return ClockStep(now.wallMs, ClockAnchor(now.wallMs, now.elapsedMs, now.wallMs), changed = false)
        }
        val trusted: Long
        val changed: Boolean
        if (now.elapsedMs >= prev.elapsedMs) {
            trusted = prev.trustedMs + (now.elapsedMs - prev.elapsedMs)
            val shift = (now.wallMs - trusted) - (prev.wallMs - prev.trustedMs)
            changed = abs(shift) >= JUMP_MS
        } else {
            // Перезагрузка: монотонные часы начались заново, назад надёжное время не уходит.
            trusted = maxOf(now.wallMs, prev.trustedMs)
            changed = now.wallMs < prev.trustedMs - JUMP_MS
        }
        return ClockStep(trusted, ClockAnchor(now.wallMs, now.elapsedMs, trusted), changed)
    }
}
