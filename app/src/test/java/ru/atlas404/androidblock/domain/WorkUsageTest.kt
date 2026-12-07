package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * FB2-7 (07.12.2026): приложения только в рабочем профиле («с портфелем») — в группы. Статистика телефона
 * их не видит, поэтому время считается по наблюдению окна на экране (служба спецвозможностей):
 * ForegroundTrack превращает наблюдения в события, свёртка — та же UsageFold, WorkUsage берёт из неё
 * только рабочие приложения, остальное — из статистики.
 */
class WorkUsageTest {
    private val day = 1_000_000L
    private fun s(sec: Int) = day + sec * 1_000L

    @Test
    fun trackEmitsOnlyOnChangeAndAfterScreenOff() {
        val t = ForegroundTrack()
        assertEquals(RawEvent(s(0), UsageEventType.RESUMED, "work.game"), t.observe("work.game", s(0)))
        assertNull(t.observe("work.game", s(5)))
        assertEquals(RawEvent(s(10), UsageEventType.RESUMED, "launcher"), t.observe("launcher", s(10)))
        assertEquals(RawEvent(s(20), UsageEventType.SCREEN_OFF, null), t.screenOff(s(20)))
        // после погашенного экрана то же приложение снова даёт событие — отсчёт возобновляется
        t.observe("launcher", s(30))
        assertEquals(RawEvent(s(40), UsageEventType.RESUMED, "work.game"), t.observe("work.game", s(40)))
        assertNull(t.observe(null, s(45)))
    }

    @Test
    fun observedIntervalsCountedThroughUsageFold() {
        val t = ForegroundTrack()
        val events = listOfNotNull(
            t.observe("work.game", s(0)),
            t.observe("work.game", s(30)),
            t.observe("launcher", s(60)),
            t.observe("work.game", s(100)),
            t.screenOff(s(130)),
            t.observe("work.game", s(200)),
        )
        val fold = UsageFold.feed(UsageFold.start(day), events, setOf("launcher"))
        val sec = UsageFold.secondsByPackage(UsageFold.intervals(fold, s(230), true, emptyList()))
        assertEquals(60L + 30L + 30L, sec["work.game"])
    }

    @Test
    fun mergeTakesWorkOnlyFromObservationAndRestFromStats() {
        val stats = listOf(Interval("personal.game", s(0), s(100)), Interval("both.app", s(100), s(150)))
        val seen = listOf(
            Interval("personal.game", s(0), s(100)),
            Interval("both.app", s(100), s(150)),
            Interval("work.game", s(200), s(260)),
        )
        val merged = WorkUsage.merge(stats, seen, workOnly = setOf("work.game"))
        assertEquals(mapOf("personal.game" to 100L, "both.app" to 50L, "work.game" to 60L), UsageFold.secondsByPackage(merged))
    }

    @Test
    fun mergeWithoutWorkAppsIsStats() {
        val stats = listOf(Interval("a", s(0), s(10)))
        assertEquals(stats, WorkUsage.merge(stats, listOf(Interval("b", s(0), s(10))), emptySet()))
    }

    /**
     * Приложение в обоих профилях: статистика видит только обычный экземпляр, наблюдение окна — оба.
     * Берём источник, где времени больше (если служба на время отключалась — статистика не теряет обычное).
     */
    @Test
    fun bothProfilesTakesSourceWithMoreTime() {
        val stats = listOf(Interval("both.app", s(0), s(100)))
        val seenMore = listOf(Interval("both.app", s(0), s(100)), Interval("both.app", s(200), s(260)))
        assertEquals(160L, UsageFold.secondsByPackage(WorkUsage.merge(stats, seenMore, emptySet(), both = setOf("both.app")))["both.app"])
        val seenLess = listOf(Interval("both.app", s(0), s(40)))
        assertEquals(100L, UsageFold.secondsByPackage(WorkUsage.merge(stats, seenLess, emptySet(), both = setOf("both.app")))["both.app"])
    }
}
