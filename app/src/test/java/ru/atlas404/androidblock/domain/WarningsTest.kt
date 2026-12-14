package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * R4, FR-14, R-4 (G1, G2, G9, G10): предупреждения за 5 и за 1 минуту, по одному разу;
 * после бонуса — снова (ключ содержит «дано»). Ловит: повтор, предупреждение не на экране группы,
 * ночь/перерыв для «Учёбы», две плашки при перескоке.
 */
class WarningsTest {
    private val games = GroupDef(1, "Игры", GroupKind.GAMES)
    private val study = GroupDef(3, "Учёба", GroupKind.STUDY)
    private val day = "2026-12-09"
    private val none: Upcoming? = null
    private fun gamesUsed(sec: Long, bonus: Int = 0) = GroupToday(games, 60, bonus, 0, sec)

    @Test
    fun g1At55MinutesFirstWarning() {
        val w = Warnings.due(gamesUsed(3_300L), none, none, 5, emptySet(), day)
        assertEquals(listOf(Warning(WarnKind.LIMIT, 1L, 5, 300L, "2026-12-09:L:1:60:5")), w)
    }

    @Test
    fun g1AlreadyFiredNotRepeated() {
        assertEquals(emptyList<Warning>(), Warnings.due(gamesUsed(3_320L), none, none, 5, setOf("2026-12-09:L:1:60:5"), day))
    }

    @Test
    fun g1At59MinutesOneMinuteWarning() {
        val w = Warnings.due(gamesUsed(3_540L), none, none, 5, setOf("2026-12-09:L:1:60:5"), day)
        assertEquals(listOf(Warning(WarnKind.LIMIT, 1L, 1, 60L, "2026-12-09:L:1:60:1", listOf("2026-12-09:L:1:60:5"))), w)
    }

    @Test
    fun g1AfterBonusWarningsComeAgain() {
        val fired = setOf("2026-12-09:L:1:60:5", "2026-12-09:L:1:60:1")
        val w = Warnings.due(gamesUsed(4_200L, bonus = 15), none, none, 5, fired, day)
        assertEquals(listOf(Warning(WarnKind.LIMIT, 1L, 5, 300L, "2026-12-09:L:1:75:5")), w)
    }

    @Test
    fun jumpFromSixMinutesToThirtySecondsOnlyOneMinute() {
        assertEquals(emptyList<Warning>(), Warnings.due(gamesUsed(3_240L), none, none, 5, emptySet(), day))
        val w = Warnings.due(gamesUsed(3_570L), none, none, 5, emptySet(), day)
        assertEquals(listOf(Warning(WarnKind.LIMIT, 1L, 1, 30L, "2026-12-09:L:1:60:1", listOf("2026-12-09:L:1:60:5"))), w)
    }

    @Test
    fun justAboveThresholdNothing() {
        assertEquals(emptyList<Warning>(), Warnings.due(gamesUsed(3_299L), none, none, 5, emptySet(), day))
    }

    @Test
    fun notOnScreenGroupNothing() {
        assertEquals(emptyList<Warning>(), Warnings.due(null, Upcoming(300L, "x"), Upcoming(300L, "1"), 5, emptySet(), day))
    }

    @Test
    fun timeUpOrClosedNoLimitWarning() {
        assertEquals(emptyList<Warning>(), Warnings.due(gamesUsed(3_600L), none, none, 5, emptySet(), day))
        assertEquals(emptyList<Warning>(), Warnings.due(GroupToday(games, 0, 0, 0, 0L), none, none, 5, emptySet(), day))
    }

    @Test
    fun firstWarningSettingTenMinutes() {
        val w = Warnings.due(gamesUsed(3_000L), none, none, 10, emptySet(), day)
        assertEquals(listOf(Warning(WarnKind.LIMIT, 1L, 10, 600L, "2026-12-09:L:1:60:10")), w)
    }

    @Test
    fun firstWarningSettingOneMinuteNoAlsoMark() {
        val w = Warnings.due(gamesUsed(3_540L), none, none, 1, emptySet(), day)
        assertEquals(listOf(Warning(WarnKind.LIMIT, 1L, 1, 60L, "2026-12-09:L:1:60:1")), w)
    }

    @Test
    fun g9NightFiveMinutesInRoblox() {
        val w = Warnings.due(gamesUsed(2_400L), Upcoming(300L, "29425380"), none, 5, emptySet(), day)
        assertEquals(listOf(Warning(WarnKind.NIGHT, 1L, 5, 300L, "2026-12-09:N:29425380:5")), w)
    }

    @Test
    fun g9NightOneMinutePlate() {
        val w = Warnings.due(gamesUsed(2_640L), Upcoming(59L, "29425380"), none, 5, setOf("2026-12-09:N:29425380:5"), day)
        assertEquals(listOf(Warning(WarnKind.NIGHT, 1L, 1, 59L, "2026-12-09:N:29425380:1", listOf("2026-12-09:N:29425380:5"))), w)
    }

    /** FB4-1 (14.12.2026): запретные часы закрывают и учёбу — о них предупреждаем; перерыв учёбу не трогает. */
    @Test
    fun g9StudyGetsNightButNotBreakWarning() {
        val uchi = GroupToday(study, 120, 0, 0, 600L)
        assertEquals(
            listOf(Warning(WarnKind.NIGHT, 3L, 5, 300L, "2026-12-09:N:29425380:5")),
            Warnings.due(uchi, Upcoming(300L, "29425380"), Upcoming(300L, "1"), 5, emptySet(), day),
        )
    }

    @Test
    fun studyStillGetsLimitWarning() {
        val uchi = GroupToday(study, 120, 0, 0, 6_900L)
        assertEquals(listOf(Warning(WarnKind.LIMIT, 3L, 5, 300L, "2026-12-09:L:3:120:5")), Warnings.due(uchi, none, none, 5, emptySet(), day))
    }

    @Test
    fun g10BreakFiveMinutesAt1640() {
        val w = Warnings.due(gamesUsed(2_400L), none, Upcoming(300L, "1"), 5, emptySet(), day)
        assertEquals(listOf(Warning(WarnKind.BREAK, 1L, 5, 300L, "2026-12-09:B:1:5")), w)
    }

    @Test
    fun secondBreakHasNewKey() {
        val w = Warnings.due(gamesUsed(600L), none, Upcoming(300L, "2"), 5, setOf("2026-12-09:B:1:5", "2026-12-09:B:1:1"), day)
        assertEquals(listOf(Warning(WarnKind.BREAK, 1L, 5, 300L, "2026-12-09:B:2:5")), w)
    }

    @Test
    fun limitAndNightTogether() {
        val w = Warnings.due(gamesUsed(3_300L), Upcoming(300L, "29425380"), none, 5, emptySet(), day)
        assertEquals(
            listOf(
                Warning(WarnKind.LIMIT, 1L, 5, 300L, "2026-12-09:L:1:60:5"),
                Warning(WarnKind.NIGHT, 1L, 5, 300L, "2026-12-09:N:29425380:5"),
            ),
            w,
        )
    }

    @Test
    fun briefSignatureWithPlainSecondsStillWorks() {
        // Совместимость с сигнатурой брифа (секунды без отличия событий): ключ с id «0».
        val toNight: Long? = 300L
        val toBreak: Long? = null
        assertEquals(
            listOf(Warning(WarnKind.NIGHT, 1L, 5, 300L, "2026-12-09:N:0:5")),
            Warnings.due(gamesUsed(2_400L), toNight, toBreak, 5, emptySet(), day),
        )
    }

    @Test
    fun secondNightIntervalSameDayWarnsAgain() {
        // 08:30 и 21:00 в один день (пример R17): у каждого начала свой ключ.
        val fired = setOf("2026-12-09:N:29424690:5", "2026-12-09:N:29424690:1")
        val w = Warnings.due(gamesUsed(600L), Upcoming(300L, "29425380"), none, 5, fired, day)
        assertEquals(listOf(Warning(WarnKind.NIGHT, 1L, 5, 300L, "2026-12-09:N:29425380:5")), w)
    }

    // FB4-1: запретные часы закрывают и свободные приложения вне групп — им тоже «через 5 минут» и плашка за 1 минуту.
    // Ловит: Warnings.due выходит сразу, если приложение на экране не из группы.
    @Test
    fun freeAppGetsNightWarningFiveMinutes() {
        val w = Warnings.due(null, fgFree = true, night = Upcoming(300L, "100"), breakSoon = Upcoming(300L, "1"), firstMin = 5, fired = emptySet(), day = day)
        assertEquals(listOf(Warning(WarnKind.NIGHT, null, 5, 300L, "2026-12-09:N:100:5")), w)
    }

    @Test
    fun freeAppNightOneMinuteAfterFive() {
        val w = Warnings.due(null, fgFree = true, night = Upcoming(59L, "100"), breakSoon = none, firstMin = 5, fired = setOf("2026-12-09:N:100:5"), day = day)
        assertEquals(listOf(Warning(WarnKind.NIGHT, null, 1, 59L, "2026-12-09:N:100:1", listOf("2026-12-09:N:100:5"))), w)
    }

    @Test
    fun freeAppSameNightKeyAsGroupNoRepeat() {
        // Ребёнок ушёл из игры в калькулятор: предупреждение о той же ночи уже было — второго нет
        val fired = Warnings.due(gamesUsed(0L), Upcoming(290L, "100"), none, 5, emptySet(), day).map { it.key }.toSet()
        assertEquals(emptyList<Warning>(), Warnings.due(null, fgFree = true, night = Upcoming(280L, "100"), breakSoon = none, firstMin = 5, fired = fired, day = day))
    }

    @Test
    fun notFreeAndNotGroupNothing() {
        // Защищённое (звонилка) или системное окно без значка — предупреждений нет
        assertEquals(emptyList<Warning>(), Warnings.due(null, fgFree = false, night = Upcoming(300L, "100"), breakSoon = none, firstMin = 5, fired = emptySet(), day = day))
    }
}
