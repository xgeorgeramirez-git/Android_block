package ru.atlas404.androidblock.domain

import java.time.LocalDate
import java.time.LocalDateTime

/** Запретный интервал дня недели [weekday] (ISO 1..7), минуты суток 0..1440; endMin ≤ startMin — через полночь. */
data class NightInterval(val weekday: Int, val startMin: Int, val endMin: Int)

/**
 * R17, R-6: запретные часы. Интервалы раскладываются на куски по календарным датам; куски на датах,
 * где родитель снял запрет, выпадают; стыкующиеся куски сливаются.
 */
object NightHours {
    private data class Seg(val start: LocalDateTime, val end: LocalDateTime)

    /** Конец действующего запрета (с учётом стыкующихся интервалов) или null. */
    fun activeUntil(list: List<NightInterval>, now: LocalDateTime, waived: Set<LocalDate>): LocalDateTime? =
        segments(list, now.toLocalDate(), waived).firstOrNull { !it.start.isAfter(now) && now.isBefore(it.end) }?.end

    /** Ближайшее начало запрета после [now], не дальше 24 ч, с учётом снятых дат. */
    fun nextStart(list: List<NightInterval>, now: LocalDateTime, waived: Set<LocalDate>): LocalDateTime? {
        val limit = now.plusHours(24)
        return segments(list, now.toLocalDate(), waived)
            .firstOrNull { it.start.isAfter(now) && !it.start.isAfter(limit) }?.start
    }

    /** Интервалы, начинающиеся в день недели [weekday], слитые (FB4-5), по времени начала — для «Нельзя с 21:00 до 07:00». */
    fun todayIntervals(list: List<NightInterval>, weekday: Int): List<NightInterval> =
        normalize(list.filter { it.weekday == weekday })

    /** Конец интервала в минутах от начала его дня (через полночь — больше 1440; start == end — сутки). */
    private fun extEnd(iv: NightInterval): Int = if (iv.endMin > iv.startMin) iv.endMin else iv.endMin + 1440

    /**
     * FB4-5: перекрывающиеся и стыкующиеся интервалы одного дня недели сливаются в один (21:00–08:00 + 21:00–13:00 →
     * 21:00–13:00); разные дни не сливаются; объединение в сутки и длиннее не сливается (один интервал «с … до …» его не выразит,
     * а «07:00–07:00» редактор считает ошибкой — ревью FB4, I-1; ничего не теряем). Порядок — по дню недели, затем по началу. Время, когда закрыто, не меняется.
     */
    fun normalize(list: List<NightInterval>): List<NightInterval> {
        val out = ArrayList<NightInterval>()
        for ((day, items) in list.groupBy { it.weekday }.toSortedMap()) {
            var curS = -1
            var curE = -1
            for (iv in items.sortedWith(compareBy({ it.startMin }, { extEnd(it) }))) {
                val s = iv.startMin
                val e = extEnd(iv)
                if (curS >= 0 && s <= curE && maxOf(curE, e) - curS < 1440) {
                    curE = maxOf(curE, e)
                } else {
                    if (curS >= 0) out += back(day, curS, curE)
                    curS = s
                    curE = e
                }
            }
            if (curS >= 0) out += back(day, curS, curE)
        }
        return out
    }

    private fun back(day: Int, s: Int, e: Int) = NightInterval(day, s, e % 1440)

    /** FB4-4: плитка «Нельзя» — один интервал сегодня: идущий или ближайший; если все прошли — последний. */
    fun tileInterval(list: List<NightInterval>, weekday: Int, nowMin: Int): NightInterval? {
        val today = todayIntervals(list, weekday)
        return today.firstOrNull { extEnd(it) > nowMin } ?: today.lastOrNull()
    }

    /** «21:00–13:00». */
    fun text(iv: NightInterval): String = "${hm(iv.startMin)}–${hm(iv.endMin)}"

    fun hm(min: Int): String = "%02d:%02d".format((min / 60) % 24, min % 60)

    private fun segments(list: List<NightInterval>, around: LocalDate, waived: Set<LocalDate>): List<Seg> {
        if (list.isEmpty()) return emptyList()
        val pieces = ArrayList<Seg>()
        for (d in -2L..9L) {
            val date = around.plusDays(d)
            val midnight = date.atStartOfDay()
            for (iv in list) {
                if (iv.weekday != date.dayOfWeek.value) continue
                val start = midnight.plusMinutes(iv.startMin.toLong())
                val end = if (iv.endMin > iv.startMin) {
                    midnight.plusMinutes(iv.endMin.toLong())
                } else {
                    midnight.plusDays(1).plusMinutes(iv.endMin.toLong())
                }
                var s = start
                while (s.isBefore(end)) {
                    val nextMidnight = s.toLocalDate().plusDays(1).atStartOfDay()
                    val e = if (end.isBefore(nextMidnight)) end else nextMidnight
                    if (s.toLocalDate() !in waived) pieces += Seg(s, e)
                    s = e
                }
            }
        }
        pieces.sortBy { it.start }
        val merged = ArrayList<Seg>()
        for (p in pieces) {
            val last = merged.lastOrNull()
            if (last != null && !p.start.isAfter(last.end)) {
                if (p.end.isAfter(last.end)) merged[merged.size - 1] = Seg(last.start, p.end)
            } else {
                merged += p
            }
        }
        return merged
    }
}
