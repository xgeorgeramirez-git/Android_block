package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Random

/**
 * FB4-5 (заказчица 14.12.2026: «записываются 2 раза, старое и новое, а надо, чтобы менялось»): перекрывающиеся
 * запретные интервалы одного дня сливаются в один. Ловит: два интервала на показе («Нельзя с 21:00 до 08:00,
 * Нельзя с 21:00 до 13:00»), слияние разных дней, потерю времени запрета при слиянии.
 */
class NightNormalizeTest {
    private fun iv(d: Int, a: String, b: String) = NightInterval(d, min(a), min(b))
    private fun min(hhmm: String) = hhmm.substring(0, 2).toInt() * 60 + hhmm.substring(3, 5).toInt()

    @Test
    fun customerCaseTwoNightsBecomeOne() {
        // У заказчицы сейчас 21:00–08:00 и 21:00–13:00 → 21:00–13:00
        assertEquals(listOf(iv(1, "21:00", "13:00")), NightHours.normalize(listOf(iv(1, "21:00", "08:00"), iv(1, "21:00", "13:00"))))
    }

    @Test
    fun separateIntervalsStaySortedByStart() {
        val list = listOf(iv(3, "21:00", "07:00"), iv(3, "08:30", "13:30"))
        assertEquals(listOf(iv(3, "08:30", "13:30"), iv(3, "21:00", "07:00")), NightHours.normalize(list))
    }

    @Test
    fun touchingIntervalsMerge() {
        assertEquals(listOf(iv(2, "08:30", "15:00")), NightHours.normalize(listOf(iv(2, "13:30", "15:00"), iv(2, "08:30", "13:30"))))
    }

    @Test
    fun overlapInsideSameDayMerges() {
        assertEquals(listOf(iv(5, "08:00", "14:00")), NightHours.normalize(listOf(iv(5, "08:00", "12:00"), iv(5, "10:00", "14:00"))))
    }

    @Test
    fun differentWeekdaysNotMerged() {
        val list = listOf(iv(1, "21:00", "08:00"), iv(2, "21:00", "13:00"))
        assertEquals(list, NightHours.normalize(list))
    }

    @Test
    fun duplicatesRemovedAndWeekdaysOrdered() {
        val list = listOf(iv(6, "22:00", "09:00"), iv(1, "21:00", "07:00"), iv(1, "21:00", "07:00"))
        assertEquals(listOf(iv(1, "21:00", "07:00"), iv(6, "22:00", "09:00")), NightHours.normalize(list))
    }

    @Test
    fun unionLongerThanDayIsNotMergedSoNothingIsLost() {
        // 08:00–21:00 и 20:00–09:00 вместе длиннее суток — один интервал такого не выразит, оставляем оба
        val list = listOf(iv(4, "08:00", "21:00"), iv(4, "20:00", "09:00"))
        assertEquals(list, NightHours.normalize(list))
    }

    @Test
    fun unionOfExactlyOneDayIsNotMerged() {
        // Ревью FB4 (I-1): 21:00–07:00 + 07:00–21:00 = ровно сутки → было «07:00–07:00» и «Начало и конец совпадают»
        val list = listOf(iv(1, "07:00", "21:00"), iv(1, "21:00", "07:00"))
        assertEquals(list, NightHours.normalize(list))
        assertEquals(null, NightPlan.of(list).problem())
    }

    @Test
    fun todayIntervalsAreMergedForDisplay() {
        val list = listOf(iv(1, "21:00", "08:00"), iv(1, "21:00", "13:00"))
        assertEquals(listOf(iv(1, "21:00", "13:00")), NightHours.todayIntervals(list, 1))
    }

    @Test
    fun tileShowsActiveOrNextIntervalOfToday() {
        val list = listOf(iv(3, "21:00", "07:00"), iv(3, "08:30", "13:30"))
        assertEquals(iv(3, "08:30", "13:30"), NightHours.tileInterval(list, 3, min("10:00")))
        assertEquals(iv(3, "08:30", "13:30"), NightHours.tileInterval(list, 3, min("07:30")))
        assertEquals(iv(3, "21:00", "07:00"), NightHours.tileInterval(list, 3, min("15:00")))
        assertEquals(iv(3, "21:00", "07:00"), NightHours.tileInterval(list, 3, min("23:30")))
        assertEquals(null, NightHours.tileInterval(list, 4, min("10:00")))
    }

    @Test
    fun tileForCustomerCaseIsOneMergedInterval() {
        val list = listOf(iv(1, "21:00", "08:00"), iv(1, "21:00", "13:00"))
        assertEquals("21:00–13:00", NightHours.tileInterval(list, 1, min("16:00"))?.let { NightHours.text(it) })
    }

    /** Свойства: слияние не меняет, когда закрыто (минута в минуту за 2 недели), и повтор слияния ничего не меняет. */
    @Test
    fun propertyCoverageSameAndIdempotent() {
        val rnd = Random(20261214)
        val start = LocalDateTime.of(2026, 12, 7, 0, 0) // понедельник
        repeat(300) { case ->
            val list = List(1 + rnd.nextInt(5)) {
                val a = rnd.nextInt(96) * 15
                var b = rnd.nextInt(96) * 15
                if (b == a) b = (a + 15) % 1440
                NightInterval(1 + rnd.nextInt(7), a, b)
            }
            val norm = NightHours.normalize(list)
            assertEquals("повтор слияния, случай $case: $list", norm, NightHours.normalize(norm))
            var t = start
            val end = start.plusDays(14)
            while (t.isBefore(end)) {
                val a = NightHours.activeUntil(list, t, emptySet<LocalDate>()) != null
                val b = NightHours.activeUntil(norm, t, emptySet<LocalDate>()) != null
                assertEquals("закрыто в $t, случай $case: $list → $norm", a, b)
                t = t.plusMinutes(15)
            }
        }
    }
}
