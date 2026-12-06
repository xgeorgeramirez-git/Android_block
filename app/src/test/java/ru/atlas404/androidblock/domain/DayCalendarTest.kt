package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/** R5: день и неделя по надёжным часам; «пол» окна UsageStats в настенных координатах (R-1). */
class DayCalendarTest {
    private val moscow = ZoneId.of("Europe/Moscow")
    private fun ms(text: String) = LocalDateTime.parse(text).atZone(moscow).toInstant().toEpochMilli()

    @Test
    fun dayKeyIsLocalDate() {
        assertEquals("2026-12-09", DayCalendar.dayKey(ms("2026-12-09T23:59:59"), moscow))
    }

    @Test
    fun weekdayIsIsoMondayOne() {
        assertEquals(1, DayCalendar.weekday(ms("2026-12-07T10:00:00"), moscow))
        assertEquals(3, DayCalendar.weekday(ms("2026-12-09T10:00:00"), moscow))
        assertEquals(7, DayCalendar.weekday(ms("2026-12-13T23:59:00"), moscow))
    }

    @Test
    fun dayStartIsLocalMidnight() {
        assertEquals(ms("2026-12-09T00:00:00"), DayCalendar.dayStartMs(ms("2026-12-09T15:30:00"), moscow))
    }

    @Test
    fun nextDayStartIsNextLocalMidnight() {
        assertEquals(ms("2026-12-10T00:00:00"), DayCalendar.nextDayStartMs(ms("2026-12-09T15:30:00"), moscow))
        assertEquals(ms("2027-01-01T00:00:00"), DayCalendar.nextDayStartMs(ms("2026-12-31T23:59:59"), moscow))
    }

    @Test
    fun floorWallShiftsByClockOffset() {
        // Часы переведены назад на час: настенные − надёжные = −1 ч → окно дня начинается в 23:00 прошлых настенных суток.
        val floor = DayCalendar.floorWallMs(ms("2026-12-09T00:00:00"), -3_600_000L)
        assertEquals(ms("2026-12-08T23:00:00"), floor)
    }
}
