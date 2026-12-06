package ru.atlas404.androidblock.domain

/** Группа сегодня: лимит дня, бонусы родителя (R9), взятое из копилки (R16), использовано (секунды). */
data class GroupToday(val group: GroupDef, val limitMin: Int, val parentBonusMin: Int, val piggyMin: Int, val usedSec: Long) {
    /** «Дано сегодня» = лимит + бонусы + копилка (R2). */
    val givenMin: Int get() = limitMin + parentBonusMin + piggyMin
    val remainingSec: Long get() = maxOf(0L, givenMin * 60L - usedSec)
    /** «Сегодня нельзя» (R3): дано 0; бонус открывает (G3). */
    val closedToday: Boolean get() = givenMin == 0
    val timeUp: Boolean get() = givenMin > 0 && usedSec >= givenMin * 60L
}

/** Бонус на день [day] (`YYYY-MM-DD`) группе [groupId]; [fromPiggy] — взят ребёнком из копилки. */
data class BonusEntry(val day: String, val groupId: Long, val minutes: Int, val fromPiggy: Boolean)

/** R1, R2, R9: учёт по группе и бонусы только на свой день. */
object Budget {
    /** Использовано по группам: сумма секунд приложений группы; приложения вне групп не считаются. */
    fun usedByGroup(usedSecByPkg: Map<String, Long>, pkgToGroup: Map<String, Long>): Map<Long, Long> {
        val result = LinkedHashMap<Long, Long>()
        for ((pkg, sec) in usedSecByPkg) {
            val g = pkgToGroup[pkg] ?: continue
            result[g] = (result[g] ?: 0L) + sec
        }
        return result
    }

    /** Сумма бонусов группы за день [day]: родительских ([fromPiggy] = false) или из копилки (true). */
    fun bonusFor(day: String, groupId: Long, bonuses: List<BonusEntry>, fromPiggy: Boolean = false): Int =
        bonuses.filter { it.day == day && it.groupId == groupId && it.fromPiggy == fromPiggy }.sumOf { it.minutes }

    /** Группа на день [day] с бонусами только этого дня (G6). */
    fun groupToday(group: GroupDef, limitMin: Int, day: String, bonuses: List<BonusEntry>, usedSec: Long): GroupToday =
        GroupToday(
            group = group,
            limitMin = limitMin,
            parentBonusMin = bonusFor(day, group.id, bonuses, fromPiggy = false),
            piggyMin = bonusFor(day, group.id, bonuses, fromPiggy = true),
            usedSec = usedSec,
        )
}
