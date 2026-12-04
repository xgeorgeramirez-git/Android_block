package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R10. Ловит: неверные пороги 5/10, обход блокировки переводом часов назад или вперёд,
 * обход перезагрузкой, сброс счётчика без успешного входа.
 */
class PinLockoutTest {
    private val t0 = Now(wallMs = 1_000_000_000L, elapsedMs = 50_000L)
    private fun later(ms: Long, from: Now = t0) = Now(from.wallMs + ms, from.elapsedMs + ms)

    private fun fail(times: Int, start: LockoutState = LockoutState(), now: Now = t0): LockoutState {
        var s = start
        repeat(times) { s = PinLockout.onFailure(s, now) }
        return s
    }

    @Test fun fourFailuresNoLock() = assertEquals(0L, PinLockout.remainingLockMs(fail(4), t0))
    @Test fun fiveFailuresLockOneMinute() = assertEquals(60_000L, PinLockout.remainingLockMs(fail(5), t0))
    @Test fun lockEndsAfterOneMinute() = assertEquals(0L, PinLockout.remainingLockMs(fail(5), later(60_000)))
    @Test fun lockHalfwayRemaining() = assertEquals(30_000L, PinLockout.remainingLockMs(fail(5), later(30_000)))

    @Test fun tenFailuresLockFifteenMinutes() {
        val after5 = fail(5)
        val s = fail(5, after5, later(61_000))
        assertEquals(15 * 60_000L, PinLockout.remainingLockMs(s, later(61_000)))
    }

    @Test fun fifteenFailuresLockFifteenMinutesAgain() {
        assertEquals(15 * 60_000L, PinLockout.remainingLockMs(fail(15), t0))
    }

    @Test fun clockMovedForwardDoesNotUnlock() {
        val s = fail(5)
        // часы переведены на час вперёд, а реально прошло 10 с
        val now = Now(t0.wallMs + 3_600_000L, t0.elapsedMs + 10_000L)
        assertEquals(50_000L, PinLockout.remainingLockMs(s, now))
    }

    @Test fun clockMovedBackDoesNotExtendForever() {
        val s = fail(5)
        // часы назад на сутки, реально прошло 70 с — блокировка уже прошла
        val now = Now(t0.wallMs - 86_400_000L, t0.elapsedMs + 70_000L)
        assertEquals(0L, PinLockout.remainingLockMs(s, now))
    }

    @Test fun rebootFallsBackToWallClock() {
        val s = fail(5)
        // перезагрузка: монотонные часы начались заново (меньше, чем при старте блокировки)
        val now = Now(t0.wallMs + 20_000L, elapsedMs = 5_000L)
        assertEquals(40_000L, PinLockout.remainingLockMs(s, now))
    }

    @Test fun successResetsEverything() {
        assertEquals(LockoutState(), PinLockout.onSuccess())
    }

    @Test fun attemptsLeftCountsDown() {
        assertEquals(5, PinLockout.attemptsLeft(LockoutState()))
        assertEquals(1, PinLockout.attemptsLeft(fail(4)))
        assertEquals(5, PinLockout.attemptsLeft(fail(5)))
        assertEquals(2, PinLockout.attemptsLeft(fail(8)))
    }

    @Test fun failuresNeverDecrease() {
        var s = LockoutState()
        for (i in 1..30) {
            val next = PinLockout.onFailure(s, later(i * 1_000_000L))
            assertEquals(s.failures + 1, next.failures)
            s = next
        }
    }
}
