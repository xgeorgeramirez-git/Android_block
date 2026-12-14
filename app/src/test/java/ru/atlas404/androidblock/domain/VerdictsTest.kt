package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * R-5 плана, R7, R8, R17, R18: вердикт несёт все причины сразу. Ловит: «Учёба» закрыта ночью/перерывом,
 * защищённое закрыто лимитом, копилка/«+15» предлагаются, когда не помогут.
 */
class VerdictsTest {
    private val games = GroupDef(1, "Игры", GroupKind.GAMES)
    private val social = GroupDef(2, "Соцсети", GroupKind.SOCIAL)
    private val study = GroupDef(3, "Учёба", GroupKind.STUDY)
    private val roblox = "com.roblox.client"
    private val youtube = "com.google.android.youtube"
    private val uchi = "ru.uchi.app"
    private val dialer = "com.google.android.dialer"
    private val calc = "com.android.calculator2"
    private val night = 1_000_000L
    private val brk = 2_000_000L

    private fun input(
        pkg: String,
        gamesUsed: Long = 0L,
        studyUsed: Long = 0L,
        socialLimit: Int = 45,
        nightUntil: Long? = null,
        breakUntil: Long? = null,
        parentMode: Boolean = false,
        blocked: Set<String> = emptySet(),
        pkgToGroup: Map<String, Long> = mapOf(roblox to 1L, youtube to 2L, uchi to 3L),
    ) = VerdictInput(
        pkg = pkg,
        protected = setOf(dialer),
        blocked = blocked,
        pkgToGroup = pkgToGroup,
        groups = mapOf(
            1L to GroupToday(games, 60, 0, 0, gamesUsed),
            2L to GroupToday(social, socialLimit, 0, 0, 0L),
            3L to GroupToday(study, 120, 0, 0, studyUsed),
        ),
        nightUntilMs = nightUntil,
        breakUntilMs = breakUntil,
        parentMode = parentMode,
        launchable = setOf(roblox, youtube, uchi, calc, dialer),
    )

    @Test
    fun groupAppWithTimeLeftAllowed() {
        val v = Verdicts.of(input(roblox, gamesUsed = 600L))
        assertTrue(v.allowed)
        assertNull(v.main)
    }

    @Test
    fun timeUpOnly_PiggyAndBonusHelp() {
        val v = Verdicts.of(input(roblox, gamesUsed = 3_600L))
        assertEquals(setOf(Reason.TIME_UP), v.reasons)
        assertEquals(Reason.TIME_UP, v.main)
        assertEquals(1L, v.groupId)
        assertTrue(v.piggyHelps)
        assertTrue(v.bonusHelps)
    }

    @Test
    fun closedTodayLimitZero() {
        val v = Verdicts.of(input(youtube, socialLimit = 0))
        assertEquals(setOf(Reason.CLOSED_TODAY), v.reasons)
        assertEquals(Reason.CLOSED_TODAY, v.main)
        assertTrue(v.bonusHelps)
    }

    /** FB4-1 (14.12.2026, заказчица: «запретные часы не только для игр, а для всего»): учёба ночью закрыта, перерыв её не трогает. */
    @Test
    fun studyClosedByNightButNotByBreak() {
        val v = Verdicts.of(input(uchi, studyUsed = 600L, nightUntil = night, breakUntil = brk))
        assertEquals(setOf(Reason.NIGHT), v.reasons)
        assertEquals(night, v.nightUntilMs)
        assertTrue(Verdicts.of(input(uchi, studyUsed = 600L, breakUntil = brk)).allowed)
    }

    @Test
    fun studyClosedByOwnLimit() {
        val v = Verdicts.of(input(uchi, studyUsed = 7_200L, nightUntil = night))
        // FB4-1 (решение заказчицы 14.12.2026): ночь закрывает и «Учёбу» — обе причины; главная — «время вышло»
        assertEquals(setOf(Reason.TIME_UP, Reason.NIGHT), v.reasons)
        assertEquals(Reason.TIME_UP, v.main)
        assertEquals(3L, v.groupId)
    }

    @Test
    fun protectedAppInGroupNeverBlocked() {
        val v = Verdicts.of(input(dialer, gamesUsed = 3_600L, nightUntil = night, pkgToGroup = mapOf(dialer to 1L)))
        assertTrue(v.allowed)
        val sys = Verdicts.of(input("com.android.systemui", gamesUsed = 3_600L, pkgToGroup = mapOf("com.android.systemui" to 1L)))
        assertTrue(sys.allowed)
    }

    @Test
    fun forbiddenIsMainAndNothingHelps() {
        val v = Verdicts.of(input(calc, blocked = setOf(calc), nightUntil = night))
        assertEquals(setOf(Reason.FORBIDDEN), v.reasons)
        assertEquals(Reason.FORBIDDEN, v.main)
        assertFalse(v.piggyHelps)
        assertFalse(v.bonusHelps)
    }

    /** FB4-1: свободное приложение (вне групп) ночью закрыто; перерыв и лимиты его не трогают. */
    @Test
    fun freeAppClosedAtNightOnly() {
        val v = Verdicts.of(input(calc, nightUntil = night, breakUntil = brk))
        assertEquals(setOf(Reason.NIGHT), v.reasons)
        assertNull(v.groupId)
        assertFalse(v.piggyHelps)
        assertFalse(v.bonusHelps)
        assertTrue(Verdicts.of(input(calc, breakUntil = brk)).allowed)
    }

    /** FB4-1: ночью закрываются приложения с иконкой; системные окна без иконки (разрешения, выбор файла) — нет. */
    @Test
    fun systemWindowWithoutIconNotClosedAtNight() {
        assertTrue(Verdicts.of(input("com.lbe.security.miui", nightUntil = night)).allowed)
    }

    @Test
    fun timeUpAndNightBothInSetMainTimeUpPiggyDoesNotHelp() {
        val v = Verdicts.of(input(roblox, gamesUsed = 3_600L, nightUntil = night))
        assertEquals(setOf(Reason.TIME_UP, Reason.NIGHT), v.reasons)
        assertEquals(Reason.TIME_UP, v.main)
        assertEquals(night, v.nightUntilMs)
        assertFalse(v.piggyHelps)
        assertFalse(v.bonusHelps)
    }

    @Test
    fun timeUpAndBreakPiggyDoesNotHelp() {
        val v = Verdicts.of(input(roblox, gamesUsed = 3_600L, breakUntil = brk))
        assertEquals(setOf(Reason.TIME_UP, Reason.BREAK), v.reasons)
        assertEquals(Reason.TIME_UP, v.main)
        assertEquals(brk, v.breakUntilMs)
        assertFalse(v.piggyHelps)
        assertFalse(v.bonusHelps)
    }

    @Test
    fun nightIsMainOverBreak() {
        val v = Verdicts.of(input(roblox, gamesUsed = 60L, nightUntil = night, breakUntil = brk))
        assertEquals(setOf(Reason.NIGHT, Reason.BREAK), v.reasons)
        assertEquals(Reason.NIGHT, v.main)
    }

    @Test
    fun breakOnly() {
        val v = Verdicts.of(input(roblox, gamesUsed = 60L, breakUntil = brk))
        assertEquals(Reason.BREAK, v.main)
        assertNull(v.nightUntilMs)
        assertFalse(v.piggyHelps)
    }

    @Test
    fun parentModeAllowsEverything() {
        assertTrue(Verdicts.of(input(roblox, gamesUsed = 3_600L, nightUntil = night, parentMode = true)).allowed)
        assertTrue(Verdicts.of(input(calc, blocked = setOf(calc), parentMode = true)).allowed)
    }

    /** Ревью M2, п. 3: копилка не открывает группу с лимитом 0 (R3, G3) — время добавляет только мама. */
    @Test
    fun closedTodayPiggyDoesNotHelpButParentBonusDoes() {
        val v = Verdicts.of(input(youtube, socialLimit = 0))
        assertEquals(setOf(Reason.CLOSED_TODAY), v.reasons)
        assertFalse(v.piggyHelps)
        assertTrue(v.bonusHelps)
    }
}
