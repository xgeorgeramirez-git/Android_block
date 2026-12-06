package ru.atlas404.androidblock.domain

import java.time.LocalTime

/** Формат времени для экранов (ТЗ 8.0): «1 ч 25 мин», «45 мин», «14:59», «5 минут». */
object TimeText {
    /** 0 → «0 мин», 85 → «1 ч 25 мин», 120 → «2 ч». */
    fun minutes(m: Int): String {
        if (m < 60) return "$m мин"
        val h = m / 60
        val r = m % 60
        return if (r == 0) "$h ч" else "$h ч $r мин"
    }

    /** Остаток в секундах — минутами с округлением вверх: 1195 с → «20 мин», 30 с → «1 мин». */
    fun seconds(s: Long): String = minutes(if (s <= 0) 0 else ((s + 59) / 60).toInt())

    /** Таймер «минуты:секунды»: 899 → «14:59», 3600 → «60:00». */
    fun countdown(s: Long): String {
        val v = maxOf(0L, s)
        return "${v / 60}:${(v % 60).toString().padStart(2, '0')}"
    }

    /** Число и правильная форма: «1 минута», «2 минуты», «5 минут», «21 минута». */
    fun minuteWord(n: Int): String {
        val word = when {
            n % 100 in 11..14 -> "минут"
            n % 10 == 1 -> "минута"
            n % 10 in 2..4 -> "минуты"
            else -> "минут"
        }
        return "$n $word"
    }

    /** «07:00». */
    fun hhmm(t: LocalTime): String = "${t.hour.toString().padStart(2, '0')}:${t.minute.toString().padStart(2, '0')}"
}
