package ru.atlas404.androidblock.domain

/** Событие UsageStats: время, тип ([UsageEventType]), пакет (у событий экрана — null). */
data class RawEvent(val ts: Long, val type: Int, val pkg: String?)

/** Коды UsageEvents.Event, которые нужны свёртке. */
object UsageEventType {
    const val RESUMED = 1
    const val PAUSED = 2
    const val STOPPED = 23
    const val SCREEN_ON = 15
    const val SCREEN_OFF = 16
    const val KEYGUARD_SHOWN = 17
    const val KEYGUARD_HIDDEN = 18
    const val SHUTDOWN = 26
    const val STARTUP = 27
}

/**
 * Состояние свёртки окна дня, начатого в [fromMs]: открытое приложение, закрытые интервалы
 * и курсор (последнее время и ключи событий на нём) — повтор событий не удваивает счёт.
 */
data class FoldState(
    val fromMs: Long,
    val currentPkg: String? = null,
    val currentStart: Long = 0,
    val closed: List<Interval> = emptyList(),
    val cursorTs: Long = Long.MIN_VALUE,
    val cursorKeys: Set<String> = emptySet(),
)

/**
 * R1, R-1а, R-2: инкрементная свёртка событий в интервалы «приложение на экране».
 * На экране считается одно приложение — последнее вышедшее вперёд (разделённый экран).
 */
object UsageFold {
    fun start(fromMs: Long): FoldState = FoldState(fromMs)

    /** Новые события в порядке системы; события с ts < cursorTs и уже виденные на ts == cursorTs (ключ "ts|type|pkg") пропускаются. */
    fun feed(s: FoldState, events: List<RawEvent>, ignore: Set<String>): FoldState {
        var pkg = s.currentPkg
        var start = s.currentStart
        val closed = s.closed.toMutableList()
        var cursorTs = s.cursorTs
        var keys = s.cursorKeys

        fun close(at: Long) {
            val p = pkg ?: return
            if (at > start && at > s.fromMs) closed += Interval(p, start, at)
            pkg = null
        }

        for (e in events) {
            val key = "${e.ts}|${e.type}|${e.pkg}"
            if (e.ts < cursorTs || (e.ts == cursorTs && key in keys)) continue
            if (e.ts > cursorTs) {
                cursorTs = e.ts
                keys = setOf(key)
            } else {
                keys = keys + key
            }
            when (e.type) {
                UsageEventType.RESUMED -> {
                    if (e.pkg != null && e.pkg == pkg) continue
                    close(e.ts)
                    if (e.pkg != null && e.pkg !in ignore) {
                        pkg = e.pkg
                        start = e.ts
                    }
                }
                UsageEventType.PAUSED, UsageEventType.STOPPED -> if (e.pkg != null && e.pkg == pkg) close(e.ts)
                UsageEventType.SCREEN_OFF, UsageEventType.KEYGUARD_SHOWN,
                UsageEventType.SHUTDOWN, UsageEventType.STARTUP -> close(e.ts)
                else -> Unit
            }
        }
        return FoldState(s.fromMs, pkg, if (pkg == null) 0 else start, closed, cursorTs, keys)
    }

    /**
     * Интервалы на момент [nowMs]: закрытые + открытый (до nowMs, если экран включён), обрезка по [fromMs, nowMs],
     * минус [exclude] — показ своих окон поверх. Диапазон exclude полуоткрытый: от first (включая) до last (не включая).
     */
    fun intervals(s: FoldState, nowMs: Long, screenOnNow: Boolean, exclude: List<LongRange> = emptyList()): List<Interval> {
        val all = if (s.currentPkg != null && screenOnNow) s.closed + Interval(s.currentPkg, s.currentStart, nowMs) else s.closed
        var result = all.mapNotNull { iv ->
            val a = maxOf(iv.startMs, s.fromMs)
            val b = minOf(iv.endMs, nowMs)
            if (b > a) Interval(iv.pkg, a, b) else null
        }
        for (r in exclude) {
            if (r.last <= r.first) continue
            result = result.flatMap { iv -> subtract(iv, r.first, r.last) }
        }
        return result
    }

    fun secondsByPackage(intervals: List<Interval>): Map<String, Long> {
        val msByPkg = LinkedHashMap<String, Long>()
        for (iv in intervals) msByPkg[iv.pkg] = (msByPkg[iv.pkg] ?: 0L) + iv.ms
        return msByPkg.mapValues { it.value / 1_000L }
    }

    private fun subtract(iv: Interval, from: Long, to: Long): List<Interval> {
        if (to <= iv.startMs || from >= iv.endMs) return listOf(iv)
        val parts = ArrayList<Interval>(2)
        if (from > iv.startMs) parts += Interval(iv.pkg, iv.startMs, from)
        if (to < iv.endMs) parts += Interval(iv.pkg, to, iv.endMs)
        return parts
    }
}
