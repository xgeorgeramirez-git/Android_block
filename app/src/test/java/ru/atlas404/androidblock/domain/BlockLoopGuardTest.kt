package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Ловит: бесконечный показ окна блокировки (телефон «заклинило»), вечную паузу, паузу на обычной частоте. */
class BlockLoopGuardTest {
    @Test fun sixShowsAllowedSeventhPaused() {
        val g = BlockLoopGuard()
        repeat(6) { assertTrue(g.allow(1_000L + it)) }
        assertFalse(g.allow(1_010))
        assertTrue(g.isPaused(1_010))
    }

    @Test fun pauseEndsAfterOneMinute() {
        val g = BlockLoopGuard()
        repeat(7) { g.allow(1_000L + it) }
        assertFalse(g.allow(1_006 + 59_999))
        assertTrue(g.allow(1_006 + 60_000))
    }

    @Test fun normalRateNeverPauses() {
        val g = BlockLoopGuard()
        // ребёнок открывает запрещённое раз в 5 с целую минуту — каждый раз блокируем
        for (i in 0 until 12) assertTrue("показ $i", g.allow(i * 5_000L))
    }

    @Test fun oldShowsLeaveTheWindow() {
        val g = BlockLoopGuard()
        repeat(6) { g.allow(it.toLong()) }
        assertTrue(g.allow(20_000L))
    }

    @Test fun counts() {
        val g = BlockLoopGuard(maxShows = 2, windowMs = 100, pauseMs = 10)
        assertEquals(listOf(true, true, false, false, true), listOf(0L, 1L, 2L, 11L, 12L).map { g.allow(it) })
    }
}
