package ru.atlas404.androidblock.domain

/** Настройка перерыва (R18): через [playMin] минут игры — отдых [restMin]; пауза от [resetGapMin] обнуляет счёт. */
data class BreakConfig(val enabled: Boolean = true, val playMin: Int = 45, val restMin: Int = 15, val resetGapMin: Int = 5)

/**
 * Состояние перерыва: сыграно подряд [playedSec], перерыв идёт до [activeUntilMs] (или null),
 * конец последнего перерыва [lastBreakEndMs], [count] — сколько перерывов началось за день (для ключа предупреждения).
 */
data class BreakState(val playedSec: Long, val activeUntilMs: Long?, val lastBreakEndMs: Long?, val count: Int = 0)

/** R18, R-3: перерыв считается из интервалов дня детерминированно — переживает перезапуск. */
object BreakPlan {
    /**
     * [intervals] — интервалы приложений ограничиваемых групп за день (любые пакеты); [dayStartMs] — начало окна.
     * [endedEarly] — моменты досрочного окончания перерыва родителем.
     */
    fun compute(intervals: List<Interval>, dayStartMs: Long, nowMs: Long, cfg: BreakConfig, endedEarly: List<Long>): BreakState {
        // 0 минут игры или отдыха — перерыва нет (иначе цикл не продвигается).
        if (!cfg.enabled || cfg.playMin <= 0 || cfg.restMin <= 0) return BreakState(0L, null, null)
        val play = cfg.playMin * 60_000L
        val rest = cfg.restMin * 60_000L
        val gap = cfg.resetGapMin * 60_000L

        var run = 0L
        var lastEnd: Long? = null
        var breakStart: Long? = null
        var breakEnd: Long? = null
        var count = 0

        for ((a, b) in merge(intervals, dayStartMs, nowMs)) {
            var s = if (breakEnd != null && a < breakEnd) breakEnd else a
            if (s >= b) continue
            if (lastEnd != null && s - lastEnd >= gap) run = 0L
            while (s < b) {
                if (run + (b - s) >= play) {
                    val t = s + (play - run)
                    val early = endedEarly.filter { it >= t && it < t + rest }.minOrNull()
                    val end = early ?: (t + rest)
                    breakStart = t
                    breakEnd = end
                    count++
                    run = 0L
                    s = maxOf(end, t)
                } else {
                    run += b - s
                    s = b
                }
            }
            lastEnd = b
        }

        val active = if (breakStart != null && breakEnd != null && nowMs >= breakStart && nowMs < breakEnd) breakEnd else null
        if (active != null) run = 0L
        if (lastEnd != null && nowMs - lastEnd >= gap) run = 0L
        return BreakState(run / 1_000L, active, breakEnd, count)
    }

    fun secondsToBreak(state: BreakState, cfg: BreakConfig): Long = cfg.playMin * 60L - state.playedSec

    /** Обрезка по [from, now], сортировка, слияние перекрытий и стыков. */
    private fun merge(list: List<Interval>, from: Long, now: Long): List<Pair<Long, Long>> {
        val clipped = list.mapNotNull {
            val a = maxOf(it.startMs, from)
            val b = minOf(it.endMs, now)
            if (b > a) a to b else null
        }.sortedBy { it.first }
        val out = ArrayList<Pair<Long, Long>>()
        for (p in clipped) {
            val last = out.lastOrNull()
            if (last != null && p.first <= last.second) {
                if (p.second > last.second) out[out.size - 1] = last.first to p.second
            } else {
                out += p
            }
        }
        return out
    }
}
