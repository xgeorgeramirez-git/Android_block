package ru.atlas404.androidblock.domain

/**
 * Раскладка экрана «Моё время» (FB2-1): [hero] — большая карточка, [list] — группы под ней, без повтора.
 * Наверху всегда «Игры»; без «Игр» — ограничиваемая группа, где осталось меньше всего. Список — по виду:
 * Игры, Соцсети, Учёба, остальные. Если большая карточка занята запретными часами или перерывом
 * ([heroIsGroup] = false), в списке все группы.
 */
data class MyTimeLayout(val hero: GroupToday?, val list: List<GroupToday>) {
    /** Талисман (FB2-3): по группе в большой карточке — с градацией Mascot; ночью — 104; без карточки-группы — по всем. */
    fun mascot(nightActive: Boolean): String = when {
        nightActive -> Mascot.of(emptyList(), true)
        hero != null -> Mascot.of(listOf(hero), false)
        else -> Mascot.of(list, false)
    }

    companion object {
        private val ORDER = listOf(GroupKind.GAMES, GroupKind.SOCIAL, GroupKind.STUDY, GroupKind.CUSTOM)

        fun of(groups: List<GroupToday>, heroIsGroup: Boolean): MyTimeLayout {
            val sorted = groups.sortedBy { ORDER.indexOf(it.group.kind) }
            if (!heroIsGroup) return MyTimeLayout(null, sorted)
            val hero = groups.firstOrNull { it.group.kind == GroupKind.GAMES }
                ?: groups.filter { it.givenMin > 0 && it.group.restricted }.minByOrNull { it.remainingSec }
                ?: groups.filter { it.givenMin > 0 }.minByOrNull { it.remainingSec }
            return MyTimeLayout(hero, sorted.filter { it !== hero })
        }
    }
}
