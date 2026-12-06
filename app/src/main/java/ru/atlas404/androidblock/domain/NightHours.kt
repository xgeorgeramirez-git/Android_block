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

    /** Интервалы, начинающиеся в день недели [weekday], по времени начала — для «Нельзя с 21:00 до 07:00». */
    fun todayIntervals(list: List<NightInterval>, weekday: Int): List<NightInterval> =
        list.filter { it.weekday == weekday }.sortedBy { it.startMin }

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
