package ru.atlas404.androidblock.domain

/**
 * FB2-7: наблюдение «какое приложение на экране» (служба спецвозможностей) → события для UsageFold.
 * Событие только при смене приложения; после погашенного экрана то же приложение даёт событие заново.
 * Не потокобезопасен — вызывать под одним замком.
 */
class ForegroundTrack {
    private var last: String? = null

    fun observe(pkg: String?, ts: Long): RawEvent? {
        if (pkg == null || pkg == last) return null
        last = pkg
        return RawEvent(ts, UsageEventType.RESUMED, pkg)
    }

    fun screenOff(ts: Long): RawEvent {
        last = null
        return RawEvent(ts, UsageEventType.SCREEN_OFF, null)
    }
}

/**
 * Учёт по двум источникам (FB2-7): статистика телефона видит только основной профиль, наблюдение окна — всё.
 * Приложения только из рабочего профиля ([workOnly]) берутся из наблюдения, обычные — из статистики.
 * Приложения в обоих профилях ([both]): наблюдение видит оба экземпляра, статистика — только обычный;
 * берётся источник, где времени больше (служба могла на время отключаться — тогда статистика не теряет обычное).
 */
object WorkUsage {
    fun merge(stats: List<Interval>, observed: List<Interval>, workOnly: Set<String>, both: Set<String> = emptySet()): List<Interval> {
        if (workOnly.isEmpty() && both.isEmpty()) return stats
        val statsSec = UsageFold.secondsByPackage(stats.filter { it.pkg in both })
        val seenSec = UsageFold.secondsByPackage(observed.filter { it.pkg in both })
        val bothFromSeen = both.filter { (seenSec[it] ?: 0L) > (statsSec[it] ?: 0L) }.toSet()
        return stats.filter { it.pkg !in workOnly && it.pkg !in bothFromSeen } +
            observed.filter { it.pkg in workOnly || it.pkg in bothFromSeen }
    }
}
