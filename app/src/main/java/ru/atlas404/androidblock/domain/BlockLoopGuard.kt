package ru.atlas404.androidblock.domain

/**
 * Защита от «заклинивания» (ревью M1, Critical): если запрещённое окно НЕ уходит после «Домой»
 * (плавающее окно, закрепление экрана), окно блокировки показывалось бы бесконечно и закрыло бы телефон.
 *
 * Считаются только «застрявшие» блокировки — окно приложения осталось через ~1,5 с после «Домой».
 * Обычные запуски (даже очень частые) сюда не попадают, поэтому ребёнок не может нарочно включить паузу (ревью M1, N1).
 * [maxStuck] застреваний за [windowMs] → пауза [pauseMs].
 */
class BlockLoopGuard(
    private val maxStuck: Int = 3,
    private val windowMs: Long = 20_000,
    private val pauseMs: Long = 60_000,
) {
    private val stuck = ArrayDeque<Long>()
    private var pausedUntil = Long.MIN_VALUE

    fun isPaused(nowMs: Long) = nowMs < pausedUntil

    /** Блокировка не смогла убрать окно. true — включилась пауза. [nowMs] — монотонное время. */
    fun recordStuck(nowMs: Long): Boolean {
        while (stuck.isNotEmpty() && nowMs - stuck.first() >= windowMs) stuck.removeFirst()
        stuck.addLast(nowMs)
        if (stuck.size >= maxStuck) {
            pausedUntil = nowMs + pauseMs
            stuck.clear()
            return true
        }
        return false
    }
}
