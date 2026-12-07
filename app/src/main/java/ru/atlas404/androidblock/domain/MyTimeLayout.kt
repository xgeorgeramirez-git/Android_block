package ru.atlas404.androidblock.domain

/**
 * Раскладка экрана «Моё время» (FB2-1, FB2-5): [hero] — большая карточка со смайликом, [list] — группы под ней,
 * без повтора. Наверху всегда «Игры» — и в запретные часы, и в перерыв (тогда в карточке «Сейчас нельзя» / «Перерыв»);
 * без «Игр» — ограничиваемая группа, где осталось меньше всего. Список — по виду: Соцсети, Учёба, остальные.
 */
data class MyTimeLayout(val hero: GroupToday?, val list: List<GroupToday>) {
    /** Талисман (FB2-3): по группе в большой карточке — с градацией Mascot; ночью — 104; групп нет — по списку. */
    fun mascot(nightActive: Boolean): String = when {
        nightActive -> Mascot.of(emptyList(), true)
        hero != null -> Mascot.of(listOf(hero), false)
        else -> Mascot.of(list, false)
    }

    companion object {
        private val ORDER = listOf(GroupKind.GAMES, GroupKind.SOCIAL, GroupKind.STUDY, GroupKind.CUSTOM)

        fun of(groups: List<GroupToday>): MyTimeLayout {
            val sorted = groups.sortedBy { ORDER.indexOf(it.group.kind) }
            val hero = groups.firstOrNull { it.group.kind == GroupKind.GAMES }
                ?: groups.filter { it.givenMin > 0 && it.group.restricted }.minByOrNull { it.remainingSec }
                ?: groups.filter { it.givenMin > 0 }.minByOrNull { it.remainingSec }
            return MyTimeLayout(hero, sorted.filter { it !== hero })
        }
    }
}
