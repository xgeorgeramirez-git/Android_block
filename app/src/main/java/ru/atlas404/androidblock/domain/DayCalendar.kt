package ru.atlas404.androidblock.domain

import java.time.Instant
import java.time.ZoneId

/** R5: день и день недели — по надёжному времени в местной зоне. */
object DayCalendar {
    fun dayKey(trustedMs: Long, zone: ZoneId): String = DayKey.of(trustedMs, zone)

    /** День недели ISO: Пн = 1 … Вс = 7. */
    fun weekday(trustedMs: Long, zone: ZoneId): Int = date(trustedMs, zone).dayOfWeek.value

    /** 00:00 этого дня (надёжное время). */
    fun dayStartMs(trustedMs: Long, zone: ZoneId): Long =
        date(trustedMs, zone).atStartOfDay(zone).toInstant().toEpochMilli()

    /** 00:00 следующего дня (надёжное время). */
    fun nextDayStartMs(trustedMs: Long, zone: ZoneId): Long =
        date(trustedMs, zone).plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    /** «Пол» окна UsageStats в настенных часах: начало дня по надёжным + сдвиг настенных часов на этот момент (R-1). */
    fun floorWallMs(dayStartTrustedMs: Long, wallMinusTrustedMs: Long): Long = dayStartTrustedMs + wallMinusTrustedMs

    private fun date(ms: Long, zone: ZoneId) = Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()
}
