package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R1–R3, R9 (G1, G2, G3, G6): общий лимит группы, бонус открывает «сегодня нельзя»,
 * бонус только на свой день. Ловит «лимит по приложению, а не по группе» и перенос бонуса.
 */
class BudgetTest {
    private val games = GroupDef(1, "Игры", GroupKind.GAMES)
    private val social = GroupDef(2, "Соцсети", GroupKind.SOCIAL)
    private val minecraft = "com.mojang.minecraftpe"
    private val roblox = "com.roblox.client"
    private val youtube = "com.google.android.youtube"
    private val calc = "com.android.calculator2"
    private val pkgToGroup = mapOf(minecraft to 1L, roblox to 1L, youtube to 2L)

    @Test
    fun g1LimitReachedThenBonusAddsFifteen() {
        val at60 = GroupToday(games, limitMin = 60, parentBonusMin = 0, piggyMin = 0, usedSec = 3_600L)
        assertTrue(at60.timeUp)
        assertEquals(0L, at60.remainingSec)
        val bonus = at60.copy(parentBonusMin = 15)
        assertEquals(75, bonus.givenMin)
        assertEquals(900L, bonus.remainingSec)
        assertFalse(bonus.timeUp)
        val at75 = bonus.copy(usedSec = 4_500L)
        assertTrue(at75.timeUp)
        assertEquals(0L, at75.remainingSec)
    }

    @Test
    fun g1FortyUsedTwentyLeft() {
        val g = GroupToday(games, 60, 0, 0, 2_400L)
        assertEquals(1_200L, g.remainingSec)
        assertFalse(g.timeUp)
        assertFalse(g.closedToday)
    }

    @Test
    fun g2UsageSummedPerGroupNotPerApp() {
        val used = Budget.usedByGroup(mapOf(minecraft to 1_800L, roblox to 1_500L, youtube to 600L, calc to 1_800L), pkgToGroup)
        assertEquals(mapOf(1L to 3_300L, 2L to 600L), used)
        assertEquals(300L, GroupToday(games, 60, 0, 0, 3_300L).remainingSec)
        assertEquals(2_100L, GroupToday(social, 45, 0, 0, 600L).remainingSec)
    }

    @Test
    fun g3LimitZeroIsClosedTodayAndBonusOpens() {
        val friday = GroupToday(social, 0, 0, 0, 0L)
        assertTrue(friday.closedToday)
        assertFalse(friday.timeUp)
        val plus30 = friday.copy(parentBonusMin = 30)
        assertFalse(plus30.closedToday)
        assertEquals(1_800L, plus30.remainingSec)
        assertTrue(plus30.copy(usedSec = 1_800L).timeUp)
    }

    @Test
    fun piggyMinutesCountInGiven() {
        assertEquals(90, GroupToday(games, 60, 0, 30, 0L).givenMin)
    }

    @Test
    fun g6BonusOnlyForItsDayAndGroup() {
        val bonuses = listOf(
            BonusEntry("2026-12-09", 1, 30, fromPiggy = false),
            BonusEntry("2026-12-09", 2, 15, fromPiggy = false),
            BonusEntry("2026-12-09", 1, 20, fromPiggy = true),
        )
        assertEquals(0, Budget.bonusFor("2026-12-10", 1, bonuses))
        assertEquals(30, Budget.bonusFor("2026-12-09", 1, bonuses))
        assertEquals(20, Budget.bonusFor("2026-12-09", 1, bonuses, fromPiggy = true))
        assertEquals(15, Budget.bonusFor("2026-12-09", 2, bonuses))
    }

    @Test
    fun g6ThursdayGivenSixtyAfterWednesdayBonus() {
        val bonuses = listOf(BonusEntry("2026-12-09", 1, 30, fromPiggy = false))
        val thursday = Budget.groupToday(games, limitMin = 60, day = "2026-12-10", bonuses = bonuses, usedSec = 0L)
        assertEquals(60, thursday.givenMin)
        val wednesday = Budget.groupToday(games, limitMin = 60, day = "2026-12-09", bonuses = bonuses, usedSec = 600L)
        assertEquals(90, wednesday.givenMin)
        assertEquals(30, wednesday.parentBonusMin)
        assertEquals(0, wednesday.piggyMin)
    }
}
