package ru.atlas404.androidblock.domain

import java.time.Instant
import java.time.ZoneId

/** Ключ дня `YYYY-MM-DD` по местному времени (R5 ТЗ). */
object DayKey {
    fun of(epochMillis: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate().toString()
}
