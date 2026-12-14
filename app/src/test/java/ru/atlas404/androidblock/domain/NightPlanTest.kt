package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * FB4-5, макет plans/design-0.2.3/mock-night-editor.png: редактор запретных часов — «Будни», «Выходные»,
 * «Разное время по дням». Изменение ЗАМЕНЯЕТ время (а не добавляет второе). Ловит: «старое и новое» после правки,
 * потерю дневного интервала соседнего дня, пометку «изменено» не у того дня.
 */
class NightPlanTest {
    private fun min(hhmm: String) = hhmm.substring(0, 2).toInt() * 60 + hhmm.substring(3, 5).toInt()
    private fun sp(a: String, b: String) = NightSpan(min(a), min(b))
    private fun iv(d: Int, a: String, b: String) = NightInterval(d, min(a), min(b))
    private val weekdays = (1..5).map { iv(it, "21:00", "07:00") }
    private val weekend = (6..7).map { iv(it, "22:00", "09:00") }

    @Test
    fun weekdaysAndWeekendReadFromList() {
        val p = NightPlan.of(weekdays + weekend)
        assertEquals(sp("21:00", "07:00"), p.common(NightPlan.WEEKDAYS))
        assertEquals(sp("22:00", "09:00"), p.common(NightPlan.WEEKEND))
        assertTrue(p.uniform(NightPlan.WEEKDAYS))
        assertTrue(p.uniform(NightPlan.WEEKEND))
        assertTrue(p.isOn(NightPlan.WEEKDAYS))
    }

    @Test
    fun customerCaseReadsAsOneTime() {
        // 21:00–08:00 и 21:00–13:00 на всех днях → везде одно время 21:00–13:00
        val list = (1..7).flatMap { listOf(iv(it, "21:00", "08:00"), iv(it, "21:00", "13:00")) }
        val p = NightPlan.of(list)
        assertEquals(sp("21:00", "13:00"), p.common(NightPlan.WEEKDAYS))
        assertTrue(p.uniform(NightPlan.WEEKDAYS))
        assertEquals((1..7).map { iv(it, "21:00", "13:00") }, p.toIntervals())
    }

    @Test
    fun changingWeekdaysReplacesNotAdds() {
        val p = NightPlan.of(weekdays + weekend).setGroup(NightPlan.WEEKDAYS, sp("21:30", "07:00"))
        assertEquals((1..5).map { iv(it, "21:30", "07:00") } + weekend, p.toIntervals())
    }

    @Test
    fun weekdaysOffLeavesWeekend() {
        val p = NightPlan.of(weekdays + weekend).groupOff(NightPlan.WEEKDAYS)
        assertEquals(weekend, p.toIntervals())
        assertFalse(p.isOn(NightPlan.WEEKDAYS))
        assertNull(p.common(NightPlan.WEEKDAYS))
    }

    @Test
    fun differentDaysAndEditedMark() {
        val p = NightPlan.of(weekdays + weekend).setDay(5, listOf(sp("23:00", "09:00")))
        assertEquals(sp("21:00", "07:00"), p.common(NightPlan.WEEKDAYS)) // большинство будней
        assertFalse(p.uniform(NightPlan.WEEKDAYS))
        assertTrue(p.edited(5))
        assertFalse(p.edited(4))
        assertFalse(p.edited(6))
    }

    @Test
    fun dayOffAndBackOnTakesCommonTime() {
        val off = NightPlan.of(weekdays + weekend).setDay(7, emptyList())
        assertEquals(emptyList<NightSpan>(), off.day(7))
        assertTrue(off.edited(7))
        val on = off.dayOn(7)
        assertEquals(listOf(sp("22:00", "09:00")), on.day(7))
    }

    @Test
    fun dayOnWithoutAnyTimeUsesDefault() {
        assertEquals(listOf(NightPlan.DEFAULT), NightPlan.of(emptyList()).dayOn(2).day(2))
        assertEquals(sp("21:00", "07:00"), NightPlan.DEFAULT)
    }

    @Test
    fun secondIntervalForLessonsKeptSeparate() {
        val p = NightPlan.of(weekdays).addSecond(3)
        assertEquals(listOf(sp("08:30", "13:30"), sp("21:00", "07:00")), p.day(3))
        assertTrue(p.edited(3))
    }

    @Test
    fun lessonsIntervalKeptWhenWeekdaysNightChanged() {
        // Ревью FB4 (I-2): у будней ночь 21:00–07:00 и уроки 08:30–13:30 (пример ТЗ R17). Карточка «Будни» — про ночь;
        // правка ночи заменяет ночь и НЕ трогает уроки (было: показывались уроки, правка стирала ночь).
        val list = (1..5).flatMap { listOf(iv(it, "21:00", "07:00"), iv(it, "08:30", "13:30")) }
        val p = NightPlan.of(list)
        assertEquals(sp("21:00", "07:00"), p.common(NightPlan.WEEKDAYS))
        assertTrue(p.uniform(NightPlan.WEEKDAYS))
        assertEquals(listOf(sp("08:30", "13:30")), p.extra(NightPlan.WEEKDAYS))
        assertFalse(p.edited(3))
        val q = p.setGroup(NightPlan.WEEKDAYS, sp("22:00", "07:00"))
        assertEquals((1..5).flatMap { listOf(iv(it, "08:30", "13:30"), iv(it, "22:00", "07:00")) }, q.toIntervals())
    }

    @Test
    fun weekdaysOffClearsLessonsToo() {
        val list = (1..5).flatMap { listOf(iv(it, "21:00", "07:00"), iv(it, "08:30", "13:30")) }
        assertEquals(emptyList<NightInterval>(), NightPlan.of(list).groupOff(NightPlan.WEEKDAYS).toIntervals())
    }

    @Test
    fun secondIntervalOnOneDayMarksOnlyThatDay() {
        val p = NightPlan.of(weekdays).addSecond(3)
        assertTrue(p.edited(3))
        assertFalse(p.edited(2))
        assertFalse(p.uniform(NightPlan.WEEKDAYS))
        assertEquals(sp("21:00", "07:00"), p.common(NightPlan.WEEKDAYS))
    }

    @Test
    fun sameIntervalsMeansNotChanged() {
        // Ревью FB4 (M-1): включить и выключить «Выходные» — изменений нет
        val p = NightPlan.of(weekdays)
        assertTrue(p.sameAs(p.setGroup(NightPlan.WEEKEND, NightPlan.DEFAULT).groupOff(NightPlan.WEEKEND)))
        assertFalse(p.sameAs(p.setGroup(NightPlan.WEEKEND, NightPlan.DEFAULT)))
    }

    @Test
    fun overlappingSpansOfDayMergeOnSave() {
        val p = NightPlan.of(weekdays).setDay(2, listOf(sp("21:00", "07:00"), sp("06:00", "08:00")))
        // 06:00–08:00 того же дня не пересекается с 21:00–07:00 того же дня (утро понедельника ≠ утро вторника)
        assertEquals(listOf(iv(2, "06:00", "08:00"), iv(2, "21:00", "07:00")), p.toIntervals().filter { it.weekday == 2 })
        val q = NightPlan.of(weekdays).setDay(2, listOf(sp("21:00", "07:00"), sp("22:00", "08:00")))
        assertEquals(listOf(iv(2, "21:00", "08:00")), q.toIntervals().filter { it.weekday == 2 })
    }

    @Test
    fun startEqualsEndIsAProblem() {
        val p = NightPlan.of(weekdays).setGroup(NightPlan.WEEKDAYS, sp("07:00", "07:00"))
        assertEquals("Начало и конец совпадают — выберите другое время", p.problem())
        assertNull(NightPlan.of(weekdays).problem())
    }

    @Test
    fun spanTextAndOvernight() {
        assertEquals("21:00–07:00", sp("21:00", "07:00").text)
        assertTrue(sp("21:00", "07:00").overnight)
        assertFalse(sp("08:30", "13:30").overnight)
    }

    @Test
    fun pickerOptions() {
        // Лист выбора: час 00–23, минуты :00/:15/:30/:45; выбор заменяет только час или только минуты
        assertEquals(min("21:30"), NightPlan.withHour(min("07:30"), 21))
        assertEquals(min("07:45"), NightPlan.withMinute(min("07:30"), 45))
        assertEquals(listOf(0, 15, 30, 45), NightPlan.MINUTES)
    }
}
