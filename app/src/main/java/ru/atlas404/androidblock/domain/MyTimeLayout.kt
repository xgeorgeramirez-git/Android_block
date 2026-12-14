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

/**
 * Подписи большой карточки «Моё время» (FB3-2): «осталось» над крупным числом, под ним «потратил X из Y».
 * Без слова «осталось» «0 мин из 1 ч» читалось как «потрачено 0 из часа», хотя время вышло.
 */
data class HeroText(val label: String, val big: String, val sub: String) {
    companion object {
        fun of(g: GroupToday): HeroText = HeroText(
            "осталось",
            if (g.timeUp) "0 мин" else TimeText.seconds(g.remainingSec),
            "потратил ${TimeText.minutes((g.usedSec / 60).toInt())} из ${TimeText.minutes(g.givenMin)}",
        )

        /** Надпись на пустой полоске (FB3-3): «Время вышло»; «сегодня нельзя» подписано отдельно. */
        fun barLabel(g: GroupToday): String? = if (g.timeUp) "Время вышло" else null
    }
}
