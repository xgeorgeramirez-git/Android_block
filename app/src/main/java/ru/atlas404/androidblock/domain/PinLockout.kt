package ru.atlas404.androidblock.domain

/** Момент времени: настенные часы + монотонные (с загрузки телефона). */
data class Now(val wallMs: Long, val elapsedMs: Long)

/**
 * Состояние неверных попыток PIN (R10). Хранится в базе — переживает перезапуск.
 * Блокировка начата в [lockStartWallMs]/[lockStartElapsedMs] на [lockDurationMs].
 */
data class LockoutState(
    val failures: Int = 0,
    val lockStartWallMs: Long = 0,
    val lockStartElapsedMs: Long = 0,
    val lockDurationMs: Long = 0,
)

/** R10: после 5 неверных — 1 мин, после 10 (и каждых следующих 5) — 15 мин. */
object PinLockout {
    const val SHORT_LOCK_MS = 60_000L
    const val LONG_LOCK_MS = 15 * 60_000L

    /** Сколько ещё ждать до следующей попытки; 0 — можно вводить. */
    private const val STEP = 5

    fun remainingLockMs(state: LockoutState, now: Now): Long {
        if (state.lockDurationMs <= 0) return 0
        // Тот же сеанс работы телефона — верим только монотонным часам: перевод
        // настенных часов не ускоряет и не затягивает блокировку.
        val passed = if (now.elapsedMs >= state.lockStartElapsedMs) {
            now.elapsedMs - state.lockStartElapsedMs
        } else {
            // Была перезагрузка — монотонные часы начались заново, остаются настенные.
            (now.wallMs - state.lockStartWallMs).coerceAtLeast(0)
        }
        return (state.lockDurationMs - passed).coerceAtLeast(0)
    }

    fun onFailure(state: LockoutState, now: Now): LockoutState {
        val failures = state.failures + 1
        val duration = when {
            failures % STEP != 0 -> 0L
            failures == STEP -> SHORT_LOCK_MS
            else -> LONG_LOCK_MS
        }
        return if (duration == 0L) {
            state.copy(failures = failures)
        } else {
            LockoutState(failures, now.wallMs, now.elapsedMs, duration)
        }
    }

    fun onSuccess(): LockoutState = LockoutState()

    /** Сколько неверных попыток осталось до ближайшей блокировки. */
    fun attemptsLeft(state: LockoutState): Int = STEP - state.failures % STEP
}
