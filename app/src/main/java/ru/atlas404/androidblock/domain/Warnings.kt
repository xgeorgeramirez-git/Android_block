package ru.atlas404.androidblock.domain

/** Вид предупреждения: лимит (R4), запретные часы (R17), перерыв (R18). */
enum class WarnKind { LIMIT, NIGHT, BREAK }

/**
 * Предупреждение порога [thresholdMin] (первое — из настройки, второе — 1 мин).
 * [key] — показан один раз; [alsoMark] — ключи, которые вызывающий тоже отмечает показанными
 * (перескок сразу ниже 1 мин: первое предупреждение уже не нужно).
 */
data class Warning(
    val kind: WarnKind,
    val groupId: Long?,
    val thresholdMin: Int,
    val secondsLeft: Long,
    val key: String,
    val alsoMark: List<String> = emptyList(),
)

/**
 * Предстоящее событие: сколько секунд до него и чем оно отличается от других за день —
 * [id] для ночи — начало запрета (например, эпоха в минутах), для перерыва — номер перерыва дня (BreakState.count + 1).
 */
data class Upcoming(val secondsLeft: Long, val id: String)

/** R4, FR-14, R-4: предупреждения для приложения на экране (группа; свободное — только ночь, FB4-1), каждое — один раз. */
object Warnings {
    /**
     * [fgGroup] — группа приложения на экране (null — не из группы или защищено). [firstMin] — «первое предупреждение»
     * (по умолчанию 5), второе всегда 1. [fired] — уже показанные ключи. [day] — ключ дня `YYYY-MM-DD`.
     */
    fun due(fgGroup: GroupToday?, night: Upcoming?, breakSoon: Upcoming?, firstMin: Int, fired: Set<String>, day: String): List<Warning> =
        due(fgGroup, false, night, breakSoon, firstMin, fired, day)

    /**
     * FB4-1: [fgFree] — на экране свободное приложение вне групп со значком, которое ночью закроется (не защищённое,
     * не запрещённое): ему — только предупреждение о запретных часах (groupId = null). Ключ ночи общий для всех
     * приложений — одна ночь предупреждается один раз, куда бы ребёнок ни перешёл.
     */
    fun due(fgGroup: GroupToday?, fgFree: Boolean, night: Upcoming?, breakSoon: Upcoming?, firstMin: Int, fired: Set<String>, day: String): List<Warning> {
        if (fgGroup == null) {
            if (!fgFree || night == null) return emptyList()
            return listOfNotNull(pick(WarnKind.NIGHT, null, night.secondsLeft, firstMin, fired, "$day:N:${night.id}"))
        }
        val gid = fgGroup.group.id
        val out = ArrayList<Warning>()
        if (!fgGroup.closedToday) {
            pick(WarnKind.LIMIT, gid, fgGroup.remainingSec, firstMin, fired, "$day:L:$gid:${fgGroup.givenMin}")?.let(out::add)
        }
        // FB4-1: запретные часы закрывают всё — предупреждение и для «Учёбы»; перерыв — только для ограничиваемых групп
        night?.let { pick(WarnKind.NIGHT, gid, it.secondsLeft, firstMin, fired, "$day:N:${it.id}")?.let(out::add) }
        if (fgGroup.group.restricted) {
            breakSoon?.let { pick(WarnKind.BREAK, gid, it.secondsLeft, firstMin, fired, "$day:B:${it.id}")?.let(out::add) }
        }
        return out
    }

    /**
     * Сигнатура брифа: секунды без отличия событий (id «0»). Два запретных интервала за день или два перерыва
     * получат один ключ — второе предупреждение не придёт; предпочтительна перегрузка с [Upcoming].
     */
    fun due(fgGroup: GroupToday?, secondsToNight: Long?, secondsToBreak: Long?, firstMin: Int, fired: Set<String>, day: String): List<Warning> =
        due(fgGroup, secondsToNight?.let { Upcoming(it, "0") }, secondsToBreak?.let { Upcoming(it, "0") }, firstMin, fired, day)

    private fun pick(kind: WarnKind, gid: Long?, left: Long, firstMin: Int, fired: Set<String>, prefix: String): Warning? {
        if (left <= 0) return null
        val keyOne = "$prefix:1"
        val keyFirst = "$prefix:$firstMin"
        return when {
            left <= 60 -> if (keyOne in fired) null else
                Warning(kind, gid, 1, left, keyOne, if (firstMin > 1) listOf(keyFirst) else emptyList())
            left <= firstMin * 60L -> if (keyFirst in fired) null else Warning(kind, gid, firstMin, left, keyFirst)
            else -> null
        }
    }
}
