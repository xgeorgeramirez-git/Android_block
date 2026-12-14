package ru.atlas404.androidblock.domain

/** Время запрета без дня недели: «21:00–07:00»; endMin ≤ startMin — через полночь. */
data class NightSpan(val startMin: Int, val endMin: Int) {
    val overnight: Boolean get() = endMin <= startMin
    val text: String get() = "${NightHours.hm(startMin)}–${NightHours.hm(endMin)}"
}

/**
 * FB4-5, макет plans/design-0.2.3/mock-night-editor.png: модель редактора запретных часов.
 * [days] — у каждого дня недели (1..7) свои интервалы, слитые и по началу. «Будни»/«Выходные» задают одно время
 * сразу на все дни группы — ЗАМЕНЯЯ прежнее (в 0.2.2 правка добавляла второй интервал — FB4-5).
 */
data class NightPlan(val days: Map<Int, List<NightSpan>>) {
    fun day(d: Int): List<NightSpan> = days[d].orEmpty()

    /** Главный (ночной) интервал дня: через полночь, иначе самый поздний. Дневной (уроки) — не главный (ревью FB4, I-2). */
    fun main(d: Int): NightSpan? = day(d).lastOrNull { it.overnight } ?: day(d).lastOrNull()

    /** Время группы дней: самое частое главное время среди дней с запретом (при равенстве — раньше в неделе). */
    fun common(range: IntRange): NightSpan? = mode(range.mapNotNull { main(it) })

    /** Кроме главного, у всех дней группы одинаково ещё (дневной интервал) — для подписи «Ещё днём: …». */
    fun extra(range: IntRange): List<NightSpan> =
        if (uniform(range)) day(range.first).filter { it != main(range.first) } else emptyList()

    /** У всех дней группы одно и то же — подпись «у дней разное время» не нужна. */
    fun uniform(range: IntRange): Boolean = range.all { day(it) == day(range.first) }

    fun isOn(range: IntRange): Boolean = range.any { day(it).isNotEmpty() }

    /** День отличается от большинства дней своей группы («изменено» в «Разное время по дням»). */
    fun edited(d: Int): Boolean {
        val g = groupOf(d)
        return day(d) != mode(g.map { day(it) })
    }

    /** Новое главное время на все дни группы — ЗАМЕНЯЕТ ночной интервал, дневные (уроки) остаются. */
    fun setGroup(range: IntRange, span: NightSpan): NightPlan =
        NightPlan(days + range.associateWith { d -> norm(d, day(d).filter { it != main(d) } + span) })

    /** Выключить запрет на все дни группы (и ночь, и дневные интервалы). */
    fun groupOff(range: IntRange): NightPlan = NightPlan(days + range.associateWith { emptyList<NightSpan>() })

    fun setDay(d: Int, spans: List<NightSpan>): NightPlan = NightPlan(days + (d to norm(d, spans)))

    /** Включить запрет дня: время группы, иначе 21:00–07:00. */
    fun dayOn(d: Int): NightPlan = setDay(d, listOf(common(groupOf(d)) ?: DEFAULT))

    /** «Добавить второй интервал» — дневной, на время уроков 08:30–13:30 (пример ТЗ R17). */
    fun addSecond(d: Int): NightPlan = setDay(d, day(d) + LESSONS)

    /** Те же запреты, что у [other] (сравнение по сохраняемым интервалам, а не по виду в редакторе — ревью FB4, M-1). */
    fun sameAs(other: NightPlan): Boolean = toIntervals() == other.toIntervals()

    fun toIntervals(): List<NightInterval> =
        NightHours.normalize((1..7).flatMap { d -> day(d).map { NightInterval(d, it.startMin, it.endMin) } })

    /** Что мешает сохранить, или null. */
    fun problem(): String? =
        if (days.values.flatten().any { it.startMin == it.endMin }) "Начало и конец совпадают — выберите другое время" else null

    companion object {
        val WEEKDAYS = 1..5
        val WEEKEND = 6..7
        val DEFAULT = NightSpan(21 * 60, 7 * 60)
        val LESSONS = NightSpan(8 * 60 + 30, 13 * 60 + 30)
        val MINUTES = listOf(0, 15, 30, 45)

        private fun <T> mode(items: List<T>): T? {
            if (items.isEmpty()) return null
            val counts = items.groupingBy { it }.eachCount()
            val best = counts.values.max()
            return items.first { counts[it] == best }
        }

        fun groupOf(d: Int): IntRange = if (d in WEEKEND) WEEKEND else WEEKDAYS

        fun of(list: List<NightInterval>): NightPlan =
            NightPlan(NightHours.normalize(list).groupBy { it.weekday }.mapValues { (_, l) -> l.map { NightSpan(it.startMin, it.endMin) } })

        private fun norm(d: Int, spans: List<NightSpan>): List<NightSpan> =
            if (spans.any { it.startMin == it.endMin }) spans.sortedBy { it.startMin } // покажет problem(), не прячем
            else NightHours.normalize(spans.map { NightInterval(d, it.startMin, it.endMin) }).map { NightSpan(it.startMin, it.endMin) }

        fun withHour(min: Int, hour: Int): Int = hour * 60 + min % 60
        fun withMinute(min: Int, minute: Int): Int = (min / 60) * 60 + minute
    }
}
