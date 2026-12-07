package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Random
import ru.atlas404.androidblock.domain.UsageEventType as T

/**
 * R1, R-1а, R-2: свёртка событий UsageStats в интервалы «приложение на экране».
 * Ловит: счёт при погашенном экране и на рабочем столе, двойной счёт повторных событий
 * и разделённого экрана, счёт своего окна поверх, перетекание сеанса через полночь.
 */
class UsageFoldTest {
    private val moscow = ZoneId.of("Europe/Moscow")
    private fun ms(text: String) = LocalDateTime.parse(text).atZone(moscow).toInstant().toEpochMilli()
    private fun ev(time: String, type: Int, pkg: String? = null) = RawEvent(ms("2026-12-08T$time"), type, pkg)

    private val roblox = "com.roblox.client"
    private val minecraft = "com.mojang.minecraftpe"
    private val calc = "com.android.calculator2"
    private val uchi = "ru.uchi.app"
    private val launcher = "com.miui.home"
    private val ignore = setOf(launcher, "ru.atlas404.androidblock")
    private val dayStart = ms("2026-12-08T00:00:00")

    private fun seconds(events: List<RawEvent>, now: String, screenOn: Boolean = true): Map<String, Long> {
        val s = UsageFold.feed(UsageFold.start(dayStart), events, ignore)
        return UsageFold.secondsByPackage(UsageFold.intervals(s, ms("2026-12-08T$now"), screenOn))
    }

    @Test
    fun g7ScreenOffTwentyMinutesNotCounted() {
        val events = listOf(
            ev("10:00:00", T.RESUMED, roblox),
            ev("10:10:00", T.SCREEN_OFF),
            ev("10:10:00", T.KEYGUARD_SHOWN),
            ev("10:30:00", T.SCREEN_ON),
            ev("10:30:00", T.KEYGUARD_HIDDEN),
            ev("10:30:00", T.RESUMED, roblox),
            ev("10:40:00", T.PAUSED, roblox),
        )
        assertEquals(mapOf(roblox to 1_200L), seconds(events, "11:00:00"))
    }

    @Test
    fun g7HomeScreenStopsTime() {
        val events = listOf(
            ev("10:00:00", T.RESUMED, roblox),
            ev("10:10:00", T.PAUSED, roblox),
            ev("10:10:00", T.RESUMED, launcher),
        )
        assertEquals(mapOf(roblox to 600L), seconds(events, "10:40:00"))
    }

    @Test
    fun launcherResumedWithoutPauseClosesCurrent() {
        val events = listOf(ev("10:00:00", T.RESUMED, roblox), ev("10:05:00", T.RESUMED, launcher))
        assertEquals(mapOf(roblox to 300L), seconds(events, "10:40:00"))
    }

    /**
     * AB-56 (CI 07.12, API 34, S21): повторный запуск того же приложения — старое окно «пауза», новое «открыто»,
     * а «остановлено» старого окна приходит уже после открытия нового. Время нового окна не должно обрываться.
     */
    @Test
    fun relaunchOldActivityStoppedAfterNewResumedKeepsCounting() {
        val events = listOf(
            ev("10:00:00", T.RESUMED, roblox),
            ev("10:00:01", T.PAUSED, roblox),
            ev("10:00:01", T.RESUMED, roblox),
            ev("10:00:02", T.STOPPED, roblox),
        )
        assertEquals(mapOf(roblox to 71L), seconds(events, "10:01:11"))
    }

    /** То же, когда пачки событий приходят по частям (курсор между «пауза» и «остановлено»). */
    @Test
    fun relaunchStoppedInNextBatchKeepsCounting() {
        val first = listOf(ev("10:00:00", T.RESUMED, roblox), ev("10:00:01", T.PAUSED, roblox), ev("10:00:01", T.RESUMED, roblox))
        var st = UsageFold.feed(UsageFold.start(ms("2026-12-08T00:00:00")), first, emptySet())
        st = UsageFold.feed(st, listOf(ev("10:00:02", T.STOPPED, roblox)), emptySet())
        val sec = UsageFold.secondsByPackage(UsageFold.intervals(st, ms("2026-12-08T10:01:11"), true, emptyList()))
        assertEquals(mapOf(roblox to 71L), sec)
    }

    @Test
    fun g7CalculatorAndStudyCountedOnlyInThemselves() {
        val events = listOf(
            ev("11:00:00", T.RESUMED, calc),
            ev("11:30:00", T.PAUSED, calc),
            ev("11:30:00", T.RESUMED, uchi),
            ev("12:10:00", T.STOPPED, uchi),
        )
        assertEquals(mapOf(calc to 1_800L, uchi to 2_400L), seconds(events, "12:30:00"))
    }

    @Test
    fun g4SessionOverMidnightIsCutByDayWindow() {
        val events = listOf(RawEvent(ms("2026-12-12T23:50:00"), T.RESUMED, minecraft))
        val sunday = UsageFold.feed(UsageFold.start(ms("2026-12-13T00:00:00")), events, ignore)
        assertEquals(
            mapOf(minecraft to 1_200L),
            UsageFold.secondsByPackage(UsageFold.intervals(sunday, ms("2026-12-13T00:20:00"), true)),
        )
        val saturday = UsageFold.feed(UsageFold.start(ms("2026-12-12T00:00:00")), events, ignore)
        assertEquals(
            mapOf(minecraft to 600L),
            UsageFold.secondsByPackage(UsageFold.intervals(saturday, ms("2026-12-13T00:00:00"), true)),
        )
    }

    @Test
    fun openIntervalNotCountedWhenScreenIsOffNow() {
        assertEquals(emptyMap<String, Long>(), seconds(listOf(ev("10:00:00", T.RESUMED, roblox)), "10:30:00", screenOn = false))
    }

    @Test
    fun openIntervalCountedUpToNowWhenScreenOn() {
        assertEquals(mapOf(roblox to 1_800L), seconds(listOf(ev("10:00:00", T.RESUMED, roblox)), "10:30:00"))
    }

    @Test
    fun negativeOpenIntervalDropped() {
        // «Сейчас» раньше начала открытого интервала (часы) — не отрицательное время, а ничего.
        assertEquals(emptyMap<String, Long>(), seconds(listOf(ev("10:00:00", T.RESUMED, roblox)), "09:59:00"))
    }

    @Test
    fun eventOlderThanCursorIgnoredInNextBatch() {
        val first = UsageFold.feed(UsageFold.start(dayStart), listOf(ev("10:00:00", T.RESUMED, roblox)), ignore)
        val second = UsageFold.feed(first, listOf(ev("09:50:00", T.PAUSED, roblox)), ignore)
        assertEquals(
            mapOf(roblox to 1_200L),
            UsageFold.secondsByPackage(UsageFold.intervals(second, ms("2026-12-08T10:20:00"), true)),
        )
    }

    @Test
    fun sameBatchFedTwiceCountsOnce() {
        val events = listOf(ev("10:00:00", T.RESUMED, roblox), ev("10:20:00", T.PAUSED, roblox))
        val once = UsageFold.feed(UsageFold.start(dayStart), events, ignore)
        val twice = UsageFold.feed(once, events, ignore)
        assertEquals(
            mapOf(roblox to 1_200L),
            UsageFold.secondsByPackage(UsageFold.intervals(twice, ms("2026-12-08T11:00:00"), true)),
        )
    }

    @Test
    fun ownOverlayWindowSubtracted() {
        // Игра на экране 10 мин, из них 2 мин поверх — своё окно блокировки → 8 мин.
        val s = UsageFold.feed(UsageFold.start(dayStart), listOf(ev("10:00:00", T.RESUMED, roblox)), ignore)
        val overlay = ms("2026-12-08T10:03:00")..ms("2026-12-08T10:05:00")
        val list = UsageFold.intervals(s, ms("2026-12-08T10:10:00"), true, listOf(overlay))
        assertEquals(mapOf(roblox to 480L), UsageFold.secondsByPackage(list))
        assertEquals(2, list.size)
    }

    @Test
    fun splitScreenCountsOnlyLastResumed() {
        val events = listOf(
            ev("10:00:00", T.RESUMED, minecraft),
            ev("10:05:00", T.RESUMED, roblox),
            ev("10:07:00", T.PAUSED, minecraft),
        )
        assertEquals(mapOf(minecraft to 300L, roblox to 300L), seconds(events, "10:10:00"))
    }

    @Test
    fun shutdownClosesInterval() {
        val events = listOf(ev("10:00:00", T.RESUMED, roblox), ev("10:15:00", T.SHUTDOWN))
        assertEquals(mapOf(roblox to 900L), seconds(events, "11:00:00"))
    }

    // ---- свойства на случайных последовательностях ----

    private val types = intArrayOf(T.RESUMED, T.RESUMED, T.RESUMED, T.RESUMED, T.PAUSED, T.STOPPED, T.SCREEN_ON,
        T.SCREEN_OFF, T.KEYGUARD_SHOWN, T.KEYGUARD_HIDDEN, T.SHUTDOWN, T.STARTUP)
    private val pkgs = listOf("a", "b", "c", launcher)

    private fun randomEvents(rnd: Random, base: Long): List<RawEvent> {
        var ts = base
        return List(1 + rnd.nextInt(60)) {
            ts += rnd.nextInt(121) * 1_000L
            val type = types[rnd.nextInt(types.size)]
            val pkg = if (type == T.RESUMED || type == T.PAUSED || type == T.STOPPED) pkgs[rnd.nextInt(pkgs.size)] else null
            RawEvent(ts, type, pkg)
        }
    }

    @Test
    fun propertySumsMatchNoOverlapAndChunkedFeedEqualsWhole() {
        val rnd = Random(42)
        repeat(200) { n ->
            val base = dayStart + rnd.nextInt(3_600) * 1_000L
            val events = randomEvents(rnd, base)
            val from = base + rnd.nextInt(600) * 1_000L
            val now = events.last().ts + rnd.nextInt(300) * 1_000L
            val screenOn = rnd.nextBoolean()
            val exclude = List(rnd.nextInt(3)) {
                val a = base + rnd.nextInt(3_000) * 1_000L
                a..(a + rnd.nextInt(600) * 1_000L)
            }

            val whole = UsageFold.feed(UsageFold.start(from), events, ignore)
            val list = UsageFold.intervals(whole, now, screenOn, exclude)

            val totalSec = list.sumOf { it.ms } / 1_000L
            assertEquals("сумма по приложениям, последовательность $n", totalSec, UsageFold.secondsByPackage(list).values.sum())
            val sorted = list.sortedBy { it.startMs }
            for (i in sorted.indices) {
                assertTrue("в окне, последовательность $n", sorted[i].startMs >= from && sorted[i].endMs <= now)
                assertTrue("длина > 0, последовательность $n", sorted[i].ms > 0)
                if (i > 0) assertTrue("не пересекаются, последовательность $n", sorted[i].startMs >= sorted[i - 1].endMs)
                assertTrue("не своя программа, последовательность $n", sorted[i].pkg !in ignore)
            }

            // По частям, как двигатель: каждый следующий запрос повторяет хвост предыдущего (с курсора).
            var chunked = UsageFold.start(from)
            var i = 0
            while (i < events.size) {
                val end = minOf(events.size, i + 1 + rnd.nextInt(8))
                val back = maxOf(0, i - rnd.nextInt(4))
                chunked = UsageFold.feed(chunked, events.subList(back, end), ignore)
                i = end
            }
            assertEquals("по частям = одной пачкой, последовательность $n", list, UsageFold.intervals(chunked, now, screenOn, exclude))
        }
    }

    /** Ревью M2, п. 2 (G4): игра запущена до полуночи и не закрыта — в новом дне время идёт с 00:00. */
    @Test
    fun sessionStartedBeforeMidnightCountsInNewDay() {
        val newDay = ms("2026-12-09T00:00:00")
        val events = listOf(RawEvent(ms("2026-12-08T23:50:00"), T.RESUMED, roblox))
        val s = UsageFold.feed(UsageFold.start(newDay), events, ignore)
        val sec = UsageFold.secondsByPackage(UsageFold.intervals(s, ms("2026-12-09T00:20:00"), true))
        assertEquals(20 * 60L, sec[roblox])
    }

    /** Ревью M2, п. 6: батарея села (нет SHUTDOWN) — время выключения не засчитывается; конец — последняя «живая» точка. */
    @Test
    fun startupWithoutShutdownClosesAtLastAlivePoint() {
        val events = listOf(
            ev("14:00:00", T.RESUMED, roblox),
            ev("18:00:00", T.STARTUP),
        )
        val s = UsageFold.feed(UsageFold.start(dayStart), events, ignore, lastAliveMs = ms("2026-12-08T14:20:00"))
        val sec = UsageFold.secondsByPackage(UsageFold.intervals(s, ms("2026-12-08T18:05:00"), true))
        assertEquals(20 * 60L, sec[roblox])
    }

    @Test
    fun startupWithoutShutdownAndNoAliveHintCountsNothingAfterLastEvent() {
        val events = listOf(
            ev("14:00:00", T.RESUMED, roblox),
            ev("14:10:00", T.SCREEN_ON),
            ev("18:00:00", T.STARTUP),
        )
        val s = UsageFold.feed(UsageFold.start(dayStart), events, ignore)
        val sec = UsageFold.secondsByPackage(UsageFold.intervals(s, ms("2026-12-08T18:05:00"), true))
        assertEquals(10 * 60L, sec[roblox])
    }

    /** Ревью M2, п. 8: экран погас, события ещё нет — открытый интервал не выпадает (иначе потом двойной счёт). */
    @Test
    fun screenOffWithoutEventKeepsOpenIntervalUntilOffMoment() {
        val events = listOf(ev("10:00:00", T.RESUMED, roblox))
        val s = UsageFold.feed(UsageFold.start(dayStart), events, ignore)
        val off = UsageFold.intervals(s, ms("2026-12-08T10:12:00"), screenOnNow = false, offSinceMs = ms("2026-12-08T10:10:00"))
        assertEquals(10 * 60L, UsageFold.secondsByPackage(off)[roblox])
        // затем приходит SCREEN_OFF в 10:10 — итог тот же, не 20 мин
        val s2 = UsageFold.feed(s, listOf(ev("10:10:00", T.SCREEN_OFF)), ignore)
        assertEquals(10 * 60L, UsageFold.secondsByPackage(UsageFold.intervals(s2, ms("2026-12-08T10:12:00"), false))[roblox])
    }
}
