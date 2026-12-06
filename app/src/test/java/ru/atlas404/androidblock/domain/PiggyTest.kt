package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R16, R-7, R-8 (G8): копилка — N за каждые неистраченные 10 минут. Ловит: взятое из копилки
 * возвращается обратно, «Учёба» и лимит 0 копят, неполные 10 минут считаются, взять ночью/в перерыв.
 */
class PiggyTest {
    private val games = GroupDef(1, "Игры", GroupKind.GAMES)
    private val social = GroupDef(2, "Соцсети", GroupKind.SOCIAL)
    private val study = GroupDef(3, "Учёба", GroupKind.STUDY)

    @Test
    fun g8TuesdayUnspent25GivesTen() {
        val days = listOf(PiggyDay(games, 60, 0, 2_100L), PiggyDay(social, 45, 0, 2_700L))
        assertEquals(10, Piggy.accrual(days, 5))
    }

    @Test
    fun takenFromPiggyNotReturnedToPiggy() {
        // Лимит 60 + из копилки 30, потрачено 80 (вся норма + 20 из копилки, 10 из копилки не потрачено) → 0.
        val days = listOf(PiggyDay(games, 60, 0, 4_800L), PiggyDay(social, 45, 0, 2_700L))
        assertEquals(0, Piggy.accrual(days, 5))
    }

    @Test
    fun parentBonusCountsAsUnspent() {
        assertEquals(20, Piggy.accrual(listOf(PiggyDay(games, 60, 15, 2_100L)), 5))
    }

    @Test
    fun overspentGroupDoesNotSubtractFromOther() {
        val days = listOf(PiggyDay(games, 60, 0, 4_200L), PiggyDay(social, 45, 0, 1_200L))
        assertEquals(10, Piggy.accrual(days, 5))
    }

    @Test
    fun accountingOffGivesZero() {
        assertEquals(0, Piggy.accrual(listOf(PiggyDay(games, 60, 0, 0L)), 5, accountingOk = false))
    }

    @Test
    fun studyNotCounted() {
        val days = listOf(PiggyDay(study, 120, 0, 0L), PiggyDay(games, 60, 0, 3_600L))
        assertEquals(0, Piggy.accrual(days, 5))
    }

    @Test
    fun allLimitsZeroGiveZeroEvenWithBonus() {
        val days = listOf(PiggyDay(games, 0, 30, 0L), PiggyDay(social, 0, 0, 0L), PiggyDay(study, 120, 0, 0L))
        assertEquals(0, Piggy.accrual(days, 5))
    }

    @Test
    fun incompleteTenNotCounted() {
        assertEquals(0, Piggy.accrual(listOf(PiggyDay(games, 60, 0, 3_060L)), 5))
    }

    @Test
    fun perTenSettingUsed() {
        assertEquals(6, Piggy.accrual(listOf(PiggyDay(games, 60, 0, 2_100L)), 3))
    }

    @Test
    fun g8CanTake30From45() {
        assertEquals(Piggy.Take.Ok, Piggy.canTake(30, 45, games, null, null))
    }

    @Test
    fun g8Take60From45NotEnough() {
        assertEquals(Piggy.Take.NotEnough(45), Piggy.canTake(60, 45, games, null, null))
    }

    @Test
    fun g8NightBlocksTake() {
        assertEquals(Piggy.Take.Night(7_000L), Piggy.canTake(30, 45, games, 7_000L, null))
    }

    @Test
    fun breakBlocksTake() {
        assertEquals(Piggy.Take.Break, Piggy.canTake(30, 45, games, null, 9_000L))
    }

    @Test
    fun studyIsWrongGroup() {
        assertEquals(Piggy.Take.WrongGroup, Piggy.canTake(30, 45, study, 7_000L, null))
    }

    @Test
    fun zeroAmountNotEnough() {
        assertEquals(Piggy.Take.NotEnough(0), Piggy.canTake(0, 0, games, null, null))
    }

    @Test
    fun optionsByBalance() {
        assertEquals(listOf(15 to true, 30 to true, 60 to false, 45 to true), Piggy.options(45))
        assertEquals(listOf(15 to false, 30 to false, 60 to false), Piggy.options(0))
    }
}
