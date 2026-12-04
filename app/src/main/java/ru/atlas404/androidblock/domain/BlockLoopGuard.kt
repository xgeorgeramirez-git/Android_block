package ru.atlas404.androidblock.domain

/**
 * Защита от «заклинивания» (ревью M1, Critical): если запрещённое окно не уходит после «Домой»
 * (плавающее окно, закрепление экрана), окно блокировки показывалось бы бесконечно и закрыло бы телефон.
 * Больше [maxShows] показов за [windowMs] — пауза [pauseMs], телефон снова доступен.
 */
class BlockLoopGuard(
    private val maxShows: Int = 6,
    private val windowMs: Long = 20_000,
    private val pauseMs: Long = 60_000,
) {
    private val shows = ArrayDeque<Long>()
    private var pausedUntil = Long.MIN_VALUE

    /** Вызывается перед каждым показом. false — не показывать. [nowMs] — монотонное время. */
    fun allow(nowMs: Long): Boolean {
        if (nowMs < pausedUntil) return false
        while (shows.isNotEmpty() && nowMs - shows.first() >= windowMs) shows.removeFirst()
        if (shows.size >= maxShows) {
            pausedUntil = nowMs + pauseMs
            shows.clear()
            return false
        }
        shows.addLast(nowMs)
        return true
    }

    /** Только что сработала пауза (для записи в журнал один раз). */
    fun isPaused(nowMs: Long) = nowMs < pausedUntil
}
