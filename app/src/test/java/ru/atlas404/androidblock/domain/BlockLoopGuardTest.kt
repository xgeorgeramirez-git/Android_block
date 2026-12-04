package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ловит: бесконечный показ окна над неуходящим окном (телефон «заклинило»), вечную паузу,
 * и паузу, которую можно включить частыми обычными запусками (обход ребёнком).
 */
class BlockLoopGuardTest {
    @Test fun neverPausedWithoutStuck() {
        val g = BlockLoopGuard()
        // 100 обычных запусков подряд не трогают предохранитель вообще
        for (i in 0 until 100) assertFalse(g.isPaused(i * 100L))
    }

    @Test fun threeStuckWithinWindowPause() {
        val g = BlockLoopGuard()
        assertFalse(g.recordStuck(1_000))
        assertFalse(g.recordStuck(2_000))
        assertTrue(g.recordStuck(3_000))
        assertTrue(g.isPaused(3_000))
    }

    @Test fun pauseEndsAfterOneMinute() {
        val g = BlockLoopGuard()
        listOf(1_000L, 2_000L, 3_000L).forEach { g.recordStuck(it) }
        assertTrue(g.isPaused(3_000 + 59_999))
        assertFalse(g.isPaused(3_000 + 60_000))
    }

    @Test fun stuckSpreadOutDoesNotPause() {
        val g = BlockLoopGuard()
        // раз в 15 с: в 20-секундном окне не больше двух
        listOf(0L, 15_000L, 30_000L, 45_000L).forEach { assertFalse(g.recordStuck(it)) }
    }

    @Test fun counterResetsAfterPause() {
        val g = BlockLoopGuard(maxStuck = 2, windowMs = 100, pauseMs = 10)
        assertEquals(listOf(false, true, false, true), listOf(0L, 1L, 20L, 21L).map { g.recordStuck(it) })
    }
}
