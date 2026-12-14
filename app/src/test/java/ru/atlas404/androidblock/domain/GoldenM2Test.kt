package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import ru.atlas404.androidblock.domain.UsageEventType as T

/**
 * Эталоны docs/GOLDEN_M2.md (G1–G10) сквозняком: события UsageStats → UsageFold → TimeLedger →
 * Budget / Verdicts / Warnings / NightHours / BreakPlan / Piggy. Ожидания — цифры из GOLDEN_M2.md.
 * Расхождение — ошибка программы.
 */
class GoldenM2Test {
    private val zone = ZoneId.of("Europe/Moscow")
    private fun t(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()

    private val minecraft = "com.mojang.minecraftpe"
    private val roblox = "com.roblox.client"
    private val youtube = "com.google.android.youtube"
    private val likee = "video.like"
    private val uchi = "ru.uchi.app"
    private val calc = "com.android.calculator2"
    private val dialer = "com.google.android.dialer"
    private val launcher = "com.miui.home"
    private val ignore = setOf(launcher, "ru.atlas404.androidblock")

    private val games = GroupDef(1, "Игры", GroupKind.GAMES)
    private val social = GroupDef(2, "Соцсети", GroupKind.SOCIAL)
    private val study = GroupDef(3, "Учёба", GroupKind.STUDY)
    private val groups = listOf(games, social, study)
    private val pkgToGroup = mapOf(minecraft to 1L, roblox to 1L, youtube to 2L, likee to 2L, uchi to 3L)

    /** Таблица лимитов GOLDEN_M2.md: Игры Пн–Пт 60, Сб–Вс 120; Соцсети Пн–Чт 45, Пт 0, Сб–Вс 90; Учёба 120. */
    private fun limit(g: GroupDef, weekday: Int): Int = when (g.kind) {
        GroupKind.GAMES -> if (weekday <= 5) 60 else 120
        GroupKind.SOCIAL -> when (weekday) { in 1..4 -> 45; 5 -> 0; else -> 90 }
        else -> 120
    }

    private val none: Upcoming? = null

    private fun ev(at: String, type: Int, pkg: String? = null) = RawEvent(t(at), type, pkg)
    private fun open(at: String, pkg: String) = ev(at, T.RESUMED, pkg)
    private fun home(at: String, pkg: String) = listOf(ev(at, T.PAUSED, pkg), ev(at, T.RESUMED, launcher))

    /** День глазами двигателя: каждый тик заново подаёт все события до «сейчас» (курсор не даёт удвоить). */
    private inner class Day(val date: String, val events: List<RawEvent>) {
        private var fold = UsageFold.start(t("${date}T00:00:00"))
        private var ledger = Ledger()
        val bonuses = ArrayList<BonusEntry>()
        var lastIntervals: List<Interval> = emptyList()

        fun tick(at: String, screenOn: Boolean = true, exclude: List<LongRange> = emptyList()): Map<Long, GroupToday> {
            val now = t(at)
            fold = UsageFold.feed(fold, events.filter { it.ts <= now }, ignore)
            lastIntervals = UsageFold.intervals(fold, now, screenOn, exclude)
            ledger = TimeLedger.apply(ledger, UsageFold.secondsByPackage(lastIntervals))
            return today(now)
        }

        fun today(now: Long): Map<Long, GroupToday> {
            val used = Budget.usedByGroup(ledger.usedSec, pkgToGroup)
            val key = DayCalendar.dayKey(now, zone)
            val wd = DayCalendar.weekday(now, zone)
            return groups.associate { it.id to Budget.groupToday(it, limit(it, wd), key, bonuses, used[it.id] ?: 0L) }
        }

        /** Интервалы приложений ограничиваемых групп (не «Учёба») — для перерыва. */
        fun restrictedIntervals() = lastIntervals.filter { iv ->
            val gid = pkgToGroup[iv.pkg]
            gid != null && groups.single { it.id == gid }.restricted
        }
    }

    private fun verdict(pkg: String, g: Map<Long, GroupToday>, night: Long? = null, brk: Long? = null) =
        Verdicts.of(VerdictInput(pkg, setOf(dialer), emptySet(), pkgToGroup, g, night, brk, parentMode = false, launchable = pkgToGroup.keys + calc + dialer))

    // ---------------- G1 ----------------

    @Test
    fun g1_motherAddsFifteenMinutesWarningsComeAgain() {
        val d = Day(
            "2026-12-09",
            listOf(open("2026-12-09T16:00:00", minecraft)) + home("2026-12-09T16:40:00", minecraft) +
                open("2026-12-09T18:00:00", roblox) +
                // 18:20 — блок, «Домой»; после «+15» программа снова открывает Roblox.
                home("2026-12-09T18:20:00", roblox) + open("2026-12-09T18:20:00", roblox),
        )
        val day = "2026-12-09"
        val fired = HashSet<String>()

        val at1700 = d.tick("2026-12-09T17:00:00")[1L]!!
        assertEquals(2_400L, at1700.usedSec)
        assertEquals("20 мин", TimeText.seconds(at1700.remainingSec))

        val at1815 = d.tick("2026-12-09T18:15:00")[1L]!!
        val w5 = Warnings.due(at1815, none, none, 5, fired, day)
        assertEquals(listOf(Warning(WarnKind.LIMIT, 1L, 5, 300L, "2026-12-09:L:1:60:5")), w5)
        w5.forEach { fired += it.key; fired += it.alsoMark }

        val at1819 = d.tick("2026-12-09T18:19:00")[1L]!!
        val w1 = Warnings.due(at1819, none, none, 5, fired, day)
        assertEquals(1, w1.single().thresholdMin)
        assertEquals("1 минута", TimeText.minuteWord(w1.single().thresholdMin))
        w1.forEach { fired += it.key; fired += it.alsoMark }

        val at1820 = d.tick("2026-12-09T18:20:00")
        assertEquals(3_600L, at1820[1L]!!.usedSec)
        val blocked = verdict(roblox, at1820)
        assertEquals(Reason.TIME_UP, blocked.main)
        assertTrue(blocked.bonusHelps)

        d.bonuses += BonusEntry(day, 1L, 15, fromPiggy = false)
        val afterBonus = d.today(t("2026-12-09T18:20:00"))
        assertEquals(75, afterBonus[1L]!!.givenMin)
        assertEquals(3_600L, afterBonus[1L]!!.usedSec)
        assertEquals(900L, afterBonus[1L]!!.remainingSec)
        assertTrue(verdict(roblox, afterBonus).allowed)

        val at1830 = d.tick("2026-12-09T18:30:00")[1L]!!
        val again5 = Warnings.due(at1830, none, none, 5, fired, day)
        assertEquals(listOf(Warning(WarnKind.LIMIT, 1L, 5, 300L, "2026-12-09:L:1:75:5")), again5)
        again5.forEach { fired += it.key }

        val at1834 = d.tick("2026-12-09T18:34:00")[1L]!!
        assertEquals("2026-12-09:L:1:75:1", Warnings.due(at1834, none, none, 5, fired, day).single().key)

        val at1835 = d.tick("2026-12-09T18:35:00")
        val g = at1835[1L]!!
        assertEquals(75, g.givenMin)
        assertEquals(4_500L, g.usedSec)
        assertEquals(0L, g.remainingSec)
        assertEquals(Reason.TIME_UP, verdict(roblox, at1835).main)
    }

    // ---------------- G2 ----------------

    @Test
    fun g2_limitIsSharedByGroup() {
        val d = Day(
            "2026-12-07",
            listOf(open("2026-12-07T10:00:00", minecraft)) + home("2026-12-07T10:30:00", minecraft) +
                open("2026-12-07T10:30:00", roblox) + home("2026-12-07T11:00:00", roblox),
        )
        val at1055 = d.tick("2026-12-07T10:55:00")
        assertEquals(3_300L, at1055[1L]!!.usedSec)
        assertEquals(
            listOf(Warning(WarnKind.LIMIT, 1L, 5, 300L, "2026-12-07:L:1:60:5")),
            Warnings.due(at1055[1L], none, none, 5, emptySet(), "2026-12-07"),
        )

        val at1100 = d.tick("2026-12-07T11:00:00")
        assertEquals(Reason.TIME_UP, verdict(minecraft, at1100).main)
        assertEquals(Reason.TIME_UP, verdict(roblox, at1100).main)
        assertTrue(verdict(youtube, at1100).allowed)
        assertEquals(2_700L, at1100[2L]!!.remainingSec)
    }

    // ---------------- G3 ----------------

    @Test
    fun g3_limitZeroClosedTodayBonusOpensThirtyMinutes() {
        val d = Day("2026-12-11", listOf(open("2026-12-11T15:00:00", youtube)) + home("2026-12-11T15:30:00", youtube))
        val morning = d.tick("2026-12-11T10:00:00")
        assertTrue(morning[2L]!!.closedToday)
        assertEquals(setOf(Reason.CLOSED_TODAY), verdict(youtube, morning).reasons)
        assertEquals(setOf(Reason.CLOSED_TODAY), verdict(likee, morning).reasons)
        assertTrue(verdict(minecraft, morning).allowed)

        d.bonuses += BonusEntry("2026-12-11", 2L, 30, fromPiggy = false)
        val at1500 = d.tick("2026-12-11T15:00:00")
        assertTrue(verdict(youtube, at1500).allowed)
        assertEquals(1_800L, at1500[2L]!!.remainingSec)

        val at1530 = d.tick("2026-12-11T15:30:00")
        assertEquals(setOf(Reason.TIME_UP), verdict(youtube, at1530).reasons)
    }

    // ---------------- G4 ----------------

    @Test
    fun g4_sessionOverMidnightSplitsBetweenDays() {
        val events = listOf(open("2026-12-12T10:00:00", minecraft)) + home("2026-12-12T11:40:00", minecraft) +
            open("2026-12-12T23:50:00", minecraft) + home("2026-12-13T00:20:00", minecraft)

        val saturday = Day("2026-12-12", events)
        val at2350 = saturday.tick("2026-12-12T23:50:00")
        assertEquals(6_000L, at2350[1L]!!.usedSec)
        val endOfSaturday = saturday.tick("2026-12-13T00:00:00")
        assertEquals(6_600L, endOfSaturday[1L]!!.usedSec)
        assertFalse(endOfSaturday[1L]!!.timeUp)

        val sunday = Day("2026-12-13", events)
        val at0020 = sunday.tick("2026-12-13T00:20:00")[1L]!!
        assertEquals(120, at0020.givenMin)
        assertEquals(1_200L, at0020.usedSec)
        assertEquals(6_000L, at0020.remainingSec)
        assertEquals("2026-12-13", DayCalendar.dayKey(t("2026-12-13T00:20:00"), zone))
    }

    @Test
    fun g4_variantBlockAt2345AndOpenAtMidnight() {
        val events = listOf(open("2026-12-12T10:00:00", minecraft)) + home("2026-12-12T11:55:00", minecraft) +
            open("2026-12-12T23:40:00", roblox)
        val saturday = Day("2026-12-12", events)
        val at2345 = saturday.tick("2026-12-12T23:45:00")
        assertEquals(7_200L, at2345[1L]!!.usedSec)
        assertEquals(Reason.TIME_UP, verdict(roblox, at2345).main)

        val sunday = Day("2026-12-13", events)
        assertTrue(verdict(roblox, sunday.tick("2026-12-13T00:00:00")).allowed)
    }

    // ---------------- G5 ----------------

    @Test
    fun g5_childChangesClockNothingChanges() {
        val at15 = TrustedClock.advance(null, Now(t("2026-12-09T15:00:00"), 50_000_000L))
        val ledger = TimeLedger.apply(Ledger(), mapOf(roblox to 3_000L))
        fun gamesAt(trustedMs: Long, l: Ledger) = Budget.groupToday(
            games, limit(games, DayCalendar.weekday(trustedMs, zone)), DayCalendar.dayKey(trustedMs, zone), emptyList(),
            Budget.usedByGroup(l.usedSec, pkgToGroup)[1L] ?: 0L,
        )
        assertEquals(600L, gamesAt(at15.trustedMs, ledger).remainingSec)

        // Часы назад на 14:00: «изменено время», использовано 50, осталось 10 (даже если свёртка уменьшилась).
        val back = TrustedClock.advance(at15.anchor, Now(t("2026-12-09T14:00:05"), 50_005_000L))
        assertTrue(back.changed)
        val ledgerBack = TimeLedger.apply(ledger, mapOf(roblox to 0L))
        val gBack = gamesAt(back.trustedMs, ledgerBack)
        assertEquals(3_000L, gBack.usedSec)
        assertEquals("10 мин", TimeText.seconds(gBack.remainingSec))

        // Дата вперёд на четверг: новый день не начинается, осталось 10.
        val forward = TrustedClock.advance(back.anchor, Now(t("2026-12-10T14:00:10"), 50_010_000L))
        assertTrue(forward.changed)
        assertEquals("2026-12-09", DayCalendar.dayKey(forward.trustedMs, zone))
        assertEquals(600L, gamesAt(forward.trustedMs, ledgerBack).remainingSec)
    }

    // ---------------- G6 ----------------

    @Test
    fun g6_bonusOnlyForToday() {
        val bonuses = listOf(BonusEntry("2026-12-09", 1L, 30, fromPiggy = false))
        val wednesday = Budget.groupToday(games, 60, "2026-12-09", bonuses, 4_200L)
        assertEquals(90, wednesday.givenMin)
        assertEquals(1_200L, wednesday.remainingSec)
        val thursday = Budget.groupToday(games, limit(games, 4), "2026-12-10", bonuses, 0L)
        assertEquals(60, thursday.givenMin)
    }

    // ---------------- G7 ----------------

    @Test
    fun g7_whatIsNotCounted() {
        val d = Day(
            "2026-12-08",
            listOf(
                open("2026-12-08T10:00:00", roblox),
                ev("2026-12-08T10:10:00", T.SCREEN_OFF),
                ev("2026-12-08T10:10:00", T.KEYGUARD_SHOWN),
                ev("2026-12-08T10:30:00", T.SCREEN_ON),
                ev("2026-12-08T10:30:00", T.KEYGUARD_HIDDEN),
                open("2026-12-08T10:30:00", roblox),
            ) + home("2026-12-08T10:40:00", roblox) +
                open("2026-12-08T11:00:00", calc) + home("2026-12-08T11:30:00", calc) +
                open("2026-12-08T11:30:00", uchi) + home("2026-12-08T12:10:00", uchi),
        )
        val g = d.tick("2026-12-08T12:30:00")
        assertEquals(1_200L, g[1L]!!.usedSec)
        assertEquals(0L, g[2L]!!.usedSec)
        assertEquals(2_400L, g[3L]!!.usedSec)
        assertEquals("1 ч 20 мин", TimeText.seconds(g[3L]!!.remainingSec))
        assertEquals(4_800L, g[3L]!!.remainingSec)
    }

    // ---------------- G8 ----------------

    @Test
    fun g8_piggyBank() {
        val tuesday = listOf(PiggyDay(games, 60, 0, 2_100L), PiggyDay(social, 45, 0, 2_700L), PiggyDay(study, 120, 0, 0L))
        val accrued = Piggy.accrual(tuesday, 5)
        assertEquals(10, accrued)

        val balance = accrued + 35
        assertEquals(45, balance)
        assertEquals(Piggy.Take.Ok, Piggy.canTake(30, balance, games, null, null))
        val bonuses = listOf(BonusEntry("2026-12-09", 1L, 30, fromPiggy = true))
        val wed = Budget.groupToday(games, limit(games, 3), "2026-12-09", bonuses, 0L)
        assertEquals(90, wed.givenMin)
        assertEquals(30, wed.piggyMin)
        assertEquals(15, balance - 30)

        val weekdays = (1..5).map { NightInterval(it, 21 * 60, 7 * 60) }
        val nightUntil = NightHours.activeUntil(weekdays, LocalDateTime.parse("2026-12-09T21:30:00"), emptySet())!!
        val untilMs = nightUntil.atZone(zone).toInstant().toEpochMilli()
        assertEquals(Piggy.Take.Night(t("2026-12-10T07:00:00")), Piggy.canTake(15, 15, games, untilMs, null))
    }

    // ---------------- G9 ----------------

    @Test
    fun g9_forbiddenHours() {
        val weekdays = (1..5).map { NightInterval(it, 21 * 60, 7 * 60) }
        val d = Day("2026-12-09", listOf(open("2026-12-09T20:20:00", roblox)))
        val day = "2026-12-09"
        fun upcoming(at: String): Upcoming? {
            val now = LocalDateTime.parse(at)
            val start = NightHours.nextStart(weekdays, now, emptySet()) ?: return null
            val startMs = start.atZone(zone).toInstant().toEpochMilli()
            return Upcoming((startMs - t(at)) / 1_000L, (startMs / 60_000L).toString())
        }

        val at2055 = d.tick("2026-12-09T20:55:00")
        assertNull(NightHours.activeUntil(weekdays, LocalDateTime.parse("2026-12-09T20:55:00"), emptySet()))
        val w5 = Warnings.due(at2055[1L], upcoming("2026-12-09T20:55:00"), none, 5, emptySet(), day)
        assertEquals(WarnKind.NIGHT, w5.single().kind)
        assertEquals(5, w5.single().thresholdMin)
        // FB4-1 (14.12.2026, ТЗ v0.13 R17, G9): ночь закрывает и «Учёбу» — ей тоже «через 5 минут»
        assertEquals(WarnKind.NIGHT, Warnings.due(at2055[3L], upcoming("2026-12-09T20:55:00"), none, 5, emptySet(), day).single().kind)

        val at2059 = d.tick("2026-12-09T20:59:01")
        val w1 = Warnings.due(at2059[1L], upcoming("2026-12-09T20:59:01"), none, 5, setOf(w5.single().key), day).single()
        assertEquals(1, w1.thresholdMin)
        assertEquals("0:59", TimeText.countdown(w1.secondsLeft))

        val at2100 = d.tick("2026-12-09T21:00:00")
        val until = NightHours.activeUntil(weekdays, LocalDateTime.parse("2026-12-09T21:00:00"), emptySet())!!
        assertEquals("07:00", TimeText.hhmm(until.toLocalTime()))
        val untilMs = until.atZone(zone).toInstant().toEpochMilli()
        val rb = verdict(roblox, at2100, night = untilMs)
        assertEquals(setOf(Reason.NIGHT), rb.reasons)
        assertFalse(rb.piggyHelps)
        assertFalse(rb.bonusHelps)
        assertEquals(setOf(Reason.NIGHT), verdict(youtube, at2100, night = untilMs).reasons)
        // FB4-1 (14.12.2026): ночью закрыто всё — и учёба, и свободные; работают звонки, SMS, будильник (защищённые)
        assertEquals(setOf(Reason.NIGHT), verdict(uchi, at2100, night = untilMs).reasons)
        assertEquals(setOf(Reason.NIGHT), verdict(calc, at2100, night = untilMs).reasons)
        assertTrue(verdict(dialer, at2100, night = untilMs).allowed)
        // В «Играх» оставалось 20 мин — не сгорают, но и не доступны.
        assertEquals(1_200L, at2100[1L]!!.remainingSec)

        // «Сегодня запретные часы не действуют» — на дату.
        val waived = setOf(LocalDate.parse("2026-12-09"))
        assertNull(NightHours.activeUntil(weekdays, LocalDateTime.parse("2026-12-09T21:00:00"), waived))
    }

    // ---------------- G10 ----------------

    @Test
    fun g10_breakAfter45Minutes() {
        val cfg = BreakConfig(enabled = true, playMin = 45, restMin = 15, resetGapMin = 5)
        val d = Day(
            "2026-12-09",
            listOf(open("2026-12-09T16:00:00", minecraft)) + home("2026-12-09T16:40:00", minecraft) +
                open("2026-12-09T16:40:00", roblox),
        )
        val dayStart = t("2026-12-09T00:00:00")
        val overlay = t("2026-12-09T16:45:00")..t("2026-12-09T17:00:00")

        val at1640 = d.tick("2026-12-09T16:40:00")
        val s1640 = BreakPlan.compute(d.restrictedIntervals(), dayStart, t("2026-12-09T16:40:00"), cfg, emptyList())
        val toBreak = BreakPlan.secondsToBreak(s1640, cfg)
        assertEquals(300L, toBreak)
        val w = Warnings.due(at1640[1L], none, Upcoming(toBreak, (s1640.count + 1).toString()), 5, emptySet(), "2026-12-09")
        assertEquals(listOf(Warning(WarnKind.BREAK, 1L, 5, 300L, "2026-12-09:B:1:5")), w)

        val at1645 = d.tick("2026-12-09T16:45:01", exclude = listOf(overlay))
        val s1645 = BreakPlan.compute(d.restrictedIntervals(), dayStart, t("2026-12-09T16:45:01"), cfg, emptyList())
        assertEquals(t("2026-12-09T17:00:00"), s1645.activeUntilMs)
        assertEquals("14:59", TimeText.countdown((s1645.activeUntilMs!! - t("2026-12-09T16:45:01")) / 1_000L))
        assertEquals(setOf(Reason.BREAK), verdict(roblox, at1645, brk = s1645.activeUntilMs).reasons)
        assertTrue(verdict(uchi, at1645, brk = s1645.activeUntilMs).allowed)

        // Окно перерыва поверх Roblox 16:45–17:00 — лимит не тратится: использовано 45, а не 60.
        val at1700 = d.tick("2026-12-09T17:00:00", exclude = listOf(overlay))
        assertEquals(2_700L, at1700[1L]!!.usedSec)
        val s1700 = BreakPlan.compute(d.restrictedIntervals(), dayStart, t("2026-12-09T17:00:00"), cfg, emptyList())
        assertNull(s1700.activeUntilMs)
        assertEquals(0L, s1700.playedSec)
    }

    @Test
    fun g10_screenOffSixMinutesResetsBreakCount() {
        val cfg = BreakConfig()
        val d = Day(
            "2026-12-09",
            listOf(
                open("2026-12-09T16:00:00", minecraft),
                ev("2026-12-09T16:30:00", T.SCREEN_OFF),
                ev("2026-12-09T16:36:00", T.SCREEN_ON),
                open("2026-12-09T16:36:00", minecraft),
            ) + home("2026-12-09T16:40:00", minecraft) + open("2026-12-09T16:40:00", roblox),
        )
        d.tick("2026-12-09T16:45:00")
        val s = BreakPlan.compute(d.restrictedIntervals(), t("2026-12-09T00:00:00"), t("2026-12-09T16:45:00"), cfg, emptyList())
        assertNull(s.activeUntilMs)
        assertEquals(540L, s.playedSec)
    }
}
