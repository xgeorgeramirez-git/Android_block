package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * R5 ТЗ: день — календарные сутки по местному времени телефона, сброс в 00:00.
 * Ловит баг «день считается по UTC»: для Москвы 01:30 местного — это ещё
 * предыдущие сутки по UTC, и лимиты сбросились бы на 3 часа позже.
 */
class DayKeyTest {
    private val moscow = ZoneId.of("Europe/Moscow")
    private fun ms(text: String, zone: ZoneId = moscow) =
        LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun lastSecondBeforeMidnightBelongsToOldDay() {
        assertEquals("2026-12-04", DayKey.of(ms("2026-12-04T23:59:59"), moscow))
    }

    @Test
    fun midnightStartsNewDay() {
        assertEquals("2026-12-05", DayKey.of(ms("2026-12-05T00:00:00"), moscow))
    }

    @Test
    fun usesLocalZoneNotUtc() {
        // 01:30 по Москве = 22:30 предыдущего дня по UTC
        assertEquals("2026-12-05", DayKey.of(ms("2026-12-05T01:30:00"), moscow))
    }

    @Test
    fun newYearRollover() {
        assertEquals("2027-01-01", DayKey.of(ms("2027-01-01T00:00:01"), moscow))
    }
}
