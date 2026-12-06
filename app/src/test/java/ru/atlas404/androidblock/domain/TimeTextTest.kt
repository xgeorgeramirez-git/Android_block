package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

/** Формат времени (ТЗ 8.0, Global Constraints плана): «1 ч 25 мин», «45 мин», правильная форма слова «минута». */
class TimeTextTest {
    @Test
    fun minutesUnderHour() {
        assertEquals("0 мин", TimeText.minutes(0))
        assertEquals("45 мин", TimeText.minutes(45))
    }

    @Test
    fun minutesHourAndMore() {
        assertEquals("1 ч", TimeText.minutes(60))
        assertEquals("1 ч 25 мин", TimeText.minutes(85))
        assertEquals("2 ч", TimeText.minutes(120))
        assertEquals("1 ч 30 мин", TimeText.minutes(90))
    }

    @Test
    fun secondsRoundUpToMinute() {
        assertEquals("20 мин", TimeText.seconds(1_195L))
        assertEquals("1 мин", TimeText.seconds(30L))
        assertEquals("20 мин", TimeText.seconds(1_200L))
        assertEquals("0 мин", TimeText.seconds(0L))
        assertEquals("1 ч 40 мин", TimeText.seconds(6_000L))
    }

    @Test
    fun countdownMinutesColonSeconds() {
        assertEquals("0:59", TimeText.countdown(59L))
        assertEquals("14:59", TimeText.countdown(899L))
        assertEquals("60:00", TimeText.countdown(3_600L))
        assertEquals("0:00", TimeText.countdown(0L))
        assertEquals("0:00", TimeText.countdown(-5L))
    }

    @Test
    fun minuteWordForms() {
        assertEquals("1 минута", TimeText.minuteWord(1))
        assertEquals("2 минуты", TimeText.minuteWord(2))
        assertEquals("5 минут", TimeText.minuteWord(5))
        assertEquals("11 минут", TimeText.minuteWord(11))
        assertEquals("14 минут", TimeText.minuteWord(14))
        assertEquals("21 минута", TimeText.minuteWord(21))
        assertEquals("22 минуты", TimeText.minuteWord(22))
        assertEquals("15 минут", TimeText.minuteWord(15))
        assertEquals("111 минут", TimeText.minuteWord(111))
    }

    @Test
    fun hhmmPadsZeros() {
        assertEquals("07:00", TimeText.hhmm(LocalTime.of(7, 0)))
        assertEquals("21:05", TimeText.hhmm(LocalTime.of(21, 5)))
    }
}
