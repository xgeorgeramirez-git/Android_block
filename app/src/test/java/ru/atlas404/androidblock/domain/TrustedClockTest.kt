package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * R6 ТЗ, G5: надёжные часы. Ловит баги «перевод часов назад/даты вперёд меняет день»
 * и «после перезагрузки с часами назад надёжное время уходит в прошлое».
 */
class TrustedClockTest {
    private val moscow = ZoneId.of("Europe/Moscow")
    private fun ms(text: String) = LocalDateTime.parse(text).atZone(moscow).toInstant().toEpochMilli()

    private val wed15 = ms("2026-12-09T15:00:00")
    private val start = ClockAnchor(wallMs = wed15, elapsedMs = 1_000_000L, trustedMs = wed15)

    @Test
    fun firstStepTrustsWallClock() {
        val step = TrustedClock.advance(null, Now(wed15, 500L))
        assertEquals(wed15, step.trustedMs)
        assertFalse(step.changed)
        assertEquals(ClockAnchor(wed15, 500L, wed15), step.anchor)
    }

    @Test
    fun normalTickFollowsElapsedAndIsNotChange() {
        val step = TrustedClock.advance(start, Now(wed15 + 5_000L, 1_005_000L))
        assertEquals(ms("2026-12-09T15:00:05"), step.trustedMs)
        assertFalse(step.changed)
        assertEquals(ClockAnchor(wed15 + 5_000L, 1_005_000L, wed15 + 5_000L), step.anchor)
    }

    @Test
    fun drift30SecondsIsNotTimeChange() {
        // Прошла минута, а настенные часы ушли на 1 мин 30 с (синхронизация сети) — не «изменено время».
        val step = TrustedClock.advance(start, Now(wed15 + 90_000L, 1_060_000L))
        assertEquals(ms("2026-12-09T15:01:00"), step.trustedMs)
        assertFalse(step.changed)
    }

    @Test
    fun g5ClockBackOneHourKeepsTrustedTimeAndMarksChange() {
        val step = TrustedClock.advance(start, Now(ms("2026-12-09T14:00:10"), 1_010_000L))
        assertEquals(ms("2026-12-09T15:00:10"), step.trustedMs)
        assertTrue(step.changed)
        assertEquals("2026-12-09", DayKey.of(step.trustedMs, moscow))
    }

    @Test
    fun g5DateForwardToThursdayDoesNotStartNewDay() {
        val step = TrustedClock.advance(start, Now(ms("2026-12-10T15:00:20"), 1_020_000L))
        assertEquals(ms("2026-12-09T15:00:20"), step.trustedMs)
        assertTrue(step.changed)
        assertEquals("2026-12-09", DayKey.of(step.trustedMs, moscow))
    }

    @Test
    fun afterClockChangeNextTickIsStable() {
        val jumped = TrustedClock.advance(start, Now(ms("2026-12-09T14:00:10"), 1_010_000L))
        val next = TrustedClock.advance(jumped.anchor, Now(ms("2026-12-09T14:00:15"), 1_015_000L))
        assertEquals(ms("2026-12-09T15:00:15"), next.trustedMs)
        assertFalse(next.changed)
    }

    @Test
    fun trustedReachesRealMidnightByElapsedTime() {
        // После перевода часов назад новый день начинается в настоящую полночь.
        val jumped = TrustedClock.advance(start, Now(ms("2026-12-09T14:00:00"), 1_000_000L))
        val nineHoursLater = 1_000_000L + 9 * 3_600_000L
        val step = TrustedClock.advance(jumped.anchor, Now(ms("2026-12-09T23:00:00"), nineHoursLater))
        assertEquals(ms("2026-12-10T00:00:00"), step.trustedMs)
        assertEquals("2026-12-10", DayKey.of(step.trustedMs, moscow))
    }

    @Test
    fun rebootWithClockBackDoesNotMoveTrustedBack() {
        val step = TrustedClock.advance(start, Now(ms("2026-12-09T14:00:00"), 3_000L))
        assertEquals(wed15, step.trustedMs)
        assertTrue(step.changed)
        assertEquals(ClockAnchor(ms("2026-12-09T14:00:00"), 3_000L, wed15), step.anchor)
    }

    @Test
    fun normalRebootTrustsWallClock() {
        val step = TrustedClock.advance(start, Now(ms("2026-12-09T15:10:00"), 3_000L))
        assertEquals(ms("2026-12-09T15:10:00"), step.trustedMs)
        assertFalse(step.changed)
    }

    /** Ревью M2, п. 7: быстрая перезагрузка (elapsed снова больше прошлого) — по счётчику загрузок это новая загрузка. */
    @Test
    fun rebootDetectedByBootCountEvenIfElapsedIsLarger() {
        val prev = ClockAnchor(wallMs = wed15, elapsedMs = 60_000L, trustedMs = wed15, boot = 7)
        val threeHoursLater = wed15 + 3 * 3_600_000L
        val step = TrustedClock.advance(prev, Now(threeHoursLater, 120_000L), boot = 8)
        assertEquals(threeHoursLater, step.trustedMs)
        assertEquals(false, step.changed)
        assertEquals(8, step.anchor.boot)
    }

    @Test
    fun sameBootCountFollowsElapsed() {
        val prev = ClockAnchor(wallMs = wed15, elapsedMs = 60_000L, trustedMs = wed15, boot = 7)
        val step = TrustedClock.advance(prev, Now(wed15 + 3_600_000L, 60_000L + 60_000L), boot = 7)
        assertEquals(wed15 + 60_000L, step.trustedMs)
        assertEquals(true, step.changed)
    }
}
