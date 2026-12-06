package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * R18, R-3 (G10): перерыв 45/15 считается из интервалов дня детерминированно.
 * Ловит: пауза 5 мин не обнуляет счёт, время внутри перерыва считается игрой, досрочное окончание не действует.
 */
class BreakPlanTest {
    private val moscow = ZoneId.of("Europe/Moscow")
    private fun ms(time: String) = LocalDateTime.parse("2026-12-09T$time").atZone(moscow).toInstant().toEpochMilli()
    private val dayStart = ms("00:00:00")
    private val cfg = BreakConfig()
    private val minecraft = "com.mojang.minecraftpe"
    private val roblox = "com.roblox.client"
    private val g10 = listOf(Interval(minecraft, ms("16:00:00"), ms("16:40:00")), Interval(roblox, ms("16:40:00"), ms("16:45:00")))

    /** Интервалы, обрезанные по «сейчас» — как их отдаёт свёртка. */
    private fun upTo(list: List<Interval>, now: Long) =
        list.mapNotNull { if (it.startMs >= now) null else it.copy(endMs = minOf(it.endMs, now)) }

    @Test
    fun g10BreakAt1645Until1700() {
        val now = ms("16:50:00")
        val s = BreakPlan.compute(g10, dayStart, now, cfg, emptyList())
        assertEquals(ms("17:00:00"), s.activeUntilMs)
        assertEquals(1, s.count)
    }

    @Test
    fun g10BreakStartsExactlyAt1645() {
        val now = ms("16:45:00")
        assertEquals(ms("17:00:00"), BreakPlan.compute(upTo(g10, now), dayStart, now, cfg, emptyList()).activeUntilMs)
        val before = ms("16:44:59")
        val s = BreakPlan.compute(upTo(g10, before), dayStart, before, cfg, emptyList())
        assertNull(s.activeUntilMs)
        assertEquals(1L, BreakPlan.secondsToBreak(s, cfg))
    }

    @Test
    fun g10After1700NoBreakAndCountFromZero() {
        val now = ms("17:01:00")
        val s = BreakPlan.compute(g10, dayStart, now, cfg, emptyList())
        assertNull(s.activeUntilMs)
        assertEquals(0L, s.playedSec)
        assertEquals(ms("17:00:00"), s.lastBreakEndMs)
    }

    @Test
    fun g10At1640FiveMinutesToBreak() {
        val now = ms("16:40:00")
        val s = BreakPlan.compute(upTo(g10, now), dayStart, now, cfg, emptyList())
        assertEquals(2_400L, s.playedSec)
        assertEquals(300L, BreakPlan.secondsToBreak(s, cfg))
    }

    @Test
    fun g10ScreenOffSixMinutesResetsCount() {
        val list = listOf(
            Interval(minecraft, ms("16:00:00"), ms("16:30:00")),
            Interval(minecraft, ms("16:36:00"), ms("16:40:00")),
            Interval(roblox, ms("16:40:00"), ms("17:30:00")),
        )
        val at1645 = ms("16:45:00")
        val s1 = BreakPlan.compute(upTo(list, at1645), dayStart, at1645, cfg, emptyList())
        assertNull(s1.activeUntilMs)
        assertEquals(540L, s1.playedSec)
        val at1725 = ms("17:25:00")
        val s2 = BreakPlan.compute(upTo(list, at1725), dayStart, at1725, cfg, emptyList())
        assertEquals(ms("17:36:00"), s2.activeUntilMs)
    }

    @Test
    fun pauseUnderFiveMinutesKeepsCount() {
        val list = listOf(
            Interval(minecraft, ms("16:00:00"), ms("16:30:00")),
            Interval(minecraft, ms("16:34:00"), ms("16:50:00")),
        )
        val now = ms("16:50:00")
        val s = BreakPlan.compute(list, dayStart, now, cfg, emptyList())
        assertEquals(ms("17:04:00"), s.activeUntilMs) // 30 мин + 15 мин → перерыв в 16:49
    }

    @Test
    fun idleFiveMinutesAfterPlayResetsPlayed() {
        val list = listOf(Interval(minecraft, ms("16:00:00"), ms("16:30:00")))
        assertEquals(1_800L, BreakPlan.compute(list, dayStart, ms("16:34:00"), cfg, emptyList()).playedSec)
        assertEquals(0L, BreakPlan.compute(list, dayStart, ms("16:35:00"), cfg, emptyList()).playedSec)
    }

    @Test
    fun timeInsideBreakNotCounted() {
        // Игра шла и во время перерыва (до закрытия окна) — после перерыва счёт с нуля, а не с 16:45.
        val list = listOf(Interval(roblox, ms("16:00:00"), ms("17:10:00")))
        val now = ms("17:10:00")
        val s = BreakPlan.compute(list, dayStart, now, cfg, emptyList())
        assertNull(s.activeUntilMs)
        assertEquals(600L, s.playedSec)
    }

    @Test
    fun g10ParentEndsBreakEarly() {
        val now = ms("16:51:00")
        val s = BreakPlan.compute(g10, dayStart, now, cfg, listOf(ms("16:50:00")))
        assertNull(s.activeUntilMs)
        assertEquals(ms("16:50:00"), s.lastBreakEndMs)
        assertEquals(0L, s.playedSec)
    }

    @Test
    fun earlyEndOutsideBreakIgnored() {
        val s = BreakPlan.compute(g10, dayStart, ms("16:50:00"), cfg, listOf(ms("16:30:00")))
        assertEquals(ms("17:00:00"), s.activeUntilMs)
    }

    @Test
    fun g10DisabledNoBreak() {
        val s = BreakPlan.compute(g10, dayStart, ms("16:50:00"), cfg.copy(enabled = false), emptyList())
        assertEquals(BreakState(0L, null, null), s)
    }

    @Test
    fun zeroMinutesSettingDoesNotHangAndMeansNoBreak() {
        val s = BreakPlan.compute(g10, dayStart, ms("16:50:00"), BreakConfig(playMin = 0, restMin = 0), emptyList())
        assertEquals(BreakState(0L, null, null), s)
    }

    @Test
    fun overlappingIntervalsMergedNotDoubled() {
        val list = listOf(Interval(minecraft, ms("16:00:00"), ms("16:30:00")), Interval(roblox, ms("16:20:00"), ms("16:40:00")))
        assertEquals(2_400L, BreakPlan.compute(list, dayStart, ms("16:40:00"), cfg, emptyList()).playedSec)
    }

    @Test
    fun intervalsBeforeDayStartIgnored() {
        val list = listOf(Interval(minecraft, ms("00:00:00") - 1_800_000L, ms("00:20:00")))
        assertEquals(1_200L, BreakPlan.compute(list, dayStart, ms("00:20:00"), cfg, emptyList()).playedSec)
    }

    @Test
    fun secondBreakCounted() {
        val list = listOf(Interval(roblox, ms("16:00:00"), ms("16:45:00")), Interval(roblox, ms("17:00:00"), ms("17:45:00")))
        val s = BreakPlan.compute(list, dayStart, ms("17:50:00"), cfg, emptyList())
        assertEquals(ms("18:00:00"), s.activeUntilMs)
        assertEquals(2, s.count)
    }
}
