package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** R14. Ловит: режим без конца, продление переводом часов, потеря режима после перезагрузки. */
class ParentModeTest {
    private val t0 = Now(wallMs = 2_000_000_000L, elapsedMs = 100_000L)
    private fun later(ms: Long) = Now(t0.wallMs + ms, t0.elapsedMs + ms)

    @Test fun defaultIsThirtyMinutes() = assertEquals(30 * 60_000L, ParentMode.remainingMs(ParentMode.start(t0), t0))
    @Test fun endsAfterThirtyMinutes() = assertEquals(0L, ParentMode.remainingMs(ParentMode.start(t0), later(30 * 60_000L)))
    @Test fun halfway() = assertEquals(15 * 60_000L, ParentMode.remainingMs(ParentMode.start(t0), later(15 * 60_000L)))
    @Test fun stoppedIsZero() = assertEquals(0L, ParentMode.remainingMs(ParentMode.stop(), t0))
    @Test fun neverStartedIsZero() = assertEquals(0L, ParentMode.remainingMs(ParentModeState(), t0))

    @Test fun clockBackDoesNotExtend() {
        // ребёнок перевёл часы на сутки назад; реально прошло 31 мин — режим закончился
        val now = Now(t0.wallMs - 86_400_000L, t0.elapsedMs + 31 * 60_000L)
        assertEquals(0L, ParentMode.remainingMs(ParentMode.start(t0), now))
    }

    @Test fun rebootUsesWallClock() {
        val now = Now(t0.wallMs + 10 * 60_000L, elapsedMs = 5_000L)
        assertEquals(20 * 60_000L, ParentMode.remainingMs(ParentMode.start(t0), now))
    }

    @Test fun rebootAndClockBackDoesNotGoBeyondDuration() {
        // после перезагрузки часы на сутки назад: остаток не больше исходных 30 мин
        val now = Now(t0.wallMs - 86_400_000L, elapsedMs = 5_000L)
        assertEquals(true, ParentMode.remainingMs(ParentMode.start(t0), now) <= 30 * 60_000L)
    }
}
