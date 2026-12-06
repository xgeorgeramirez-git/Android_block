package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * R17, R-6 (G9): запретные часы по дням недели, через полночь, стык интервалов, снятие на календарную дату.
 * Ловит: интервал пятницы не действует в субботу ночью, снятие на среду снимает и ночь четверга.
 */
class NightHoursTest {
    /** Будни 21:00–07:00. */
    private val weekdays = (1..5).map { NightInterval(it, 21 * 60, 7 * 60) }
    private fun t(text: String) = LocalDateTime.parse(text)
    private val none = emptySet<LocalDate>()

    @Test
    fun g9BeforeStartNotActiveNextStartAt21() {
        assertNull(NightHours.activeUntil(weekdays, t("2026-12-09T20:55:00"), none))
        assertEquals(t("2026-12-09T21:00:00"), NightHours.nextStart(weekdays, t("2026-12-09T20:55:00"), none))
    }

    @Test
    fun g9At21ActiveUntilThursday7() {
        assertEquals(t("2026-12-10T07:00:00"), NightHours.activeUntil(weekdays, t("2026-12-09T21:00:00"), none))
    }

    @Test
    fun endIsExclusive() {
        assertNull(NightHours.activeUntil(weekdays, t("2026-12-10T07:00:00"), none))
    }

    @Test
    fun g9FridayNightUntilSaturdayMorning() {
        assertEquals(t("2026-12-12T07:00:00"), NightHours.activeUntil(weekdays, t("2026-12-11T23:00:00"), none))
        assertEquals(t("2026-12-12T07:00:00"), NightHours.activeUntil(weekdays, t("2026-12-12T03:00:00"), none))
    }

    @Test
    fun g9SaturdayEveningFree() {
        assertNull(NightHours.activeUntil(weekdays, t("2026-12-12T23:00:00"), none))
    }

    @Test
    fun g9WaivedWednesdayOnlyUntilMidnight() {
        val waived = setOf(LocalDate.parse("2026-12-09"))
        assertNull(NightHours.activeUntil(weekdays, t("2026-12-09T22:00:00"), waived))
        assertEquals(t("2026-12-10T07:00:00"), NightHours.activeUntil(weekdays, t("2026-12-10T01:00:00"), waived))
        // Снятие на среду: ближайшее начало запрета — настоящая полночь четверга.
        assertEquals(t("2026-12-10T00:00:00"), NightHours.nextStart(weekdays, t("2026-12-09T20:55:00"), waived))
    }

    @Test
    fun adjacentIntervalsChain() {
        val list = listOf(NightInterval(1, 21 * 60, 24 * 60), NightInterval(2, 0, 7 * 60))
        assertEquals(t("2026-12-08T07:00:00"), NightHours.activeUntil(list, t("2026-12-07T22:00:00"), none))
    }

    @Test
    fun daytimeIntervalSameDay() {
        val list = listOf(NightInterval(3, 8 * 60 + 30, 13 * 60 + 30))
        assertEquals(t("2026-12-09T13:30:00"), NightHours.activeUntil(list, t("2026-12-09T08:30:00"), none))
        assertNull(NightHours.activeUntil(list, t("2026-12-10T09:00:00"), none))
    }

    @Test
    fun nextStartNotFurtherThan24Hours() {
        // Суббота 08:00: следующий запрет — понедельник 21:00, дальше суток.
        assertNull(NightHours.nextStart(weekdays, t("2026-12-12T08:00:00"), none))
        // Воскресенье 22:00: следующий — понедельник 21:00 (23 ч).
        assertEquals(t("2026-12-14T21:00:00"), NightHours.nextStart(weekdays, t("2026-12-13T22:00:00"), none))
    }

    @Test
    fun nextStartWhileActiveIsNextOne() {
        assertEquals(t("2026-12-10T21:00:00"), NightHours.nextStart(weekdays, t("2026-12-09T22:00:00"), none))
    }

    @Test
    fun emptyListNeverActive() {
        assertNull(NightHours.activeUntil(emptyList(), t("2026-12-09T22:00:00"), none))
        assertNull(NightHours.nextStart(emptyList(), t("2026-12-09T22:00:00"), none))
    }

    @Test
    fun todayIntervalsOnlyStartingThatDaySorted() {
        val list = listOf(NightInterval(3, 21 * 60, 7 * 60), NightInterval(3, 8 * 60 + 30, 13 * 60 + 30), NightInterval(4, 21 * 60, 7 * 60))
        assertEquals(
            listOf(NightInterval(3, 8 * 60 + 30, 13 * 60 + 30), NightInterval(3, 21 * 60, 7 * 60)),
            NightHours.todayIntervals(list, 3),
        )
        assertEquals(emptyList<NightInterval>(), NightHours.todayIntervals(list, 6))
    }
}
