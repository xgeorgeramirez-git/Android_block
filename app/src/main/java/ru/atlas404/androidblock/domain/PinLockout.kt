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
    fun remainingLockMs(state: LockoutState, now: Now): Long = TODO()

    fun onFailure(state: LockoutState, now: Now): LockoutState = TODO()

    fun onSuccess(): LockoutState = TODO()

    /** Сколько неверных попыток осталось до ближайшей блокировки. */
    fun attemptsLeft(state: LockoutState): Int = TODO()
}
