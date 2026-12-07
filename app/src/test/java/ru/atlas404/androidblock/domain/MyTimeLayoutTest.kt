package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * FB2-1 (07.12.2026, Meizu): на «Моё время» «Соцсети» были дважды — большой карточкой и в списке;
 * заказчица: «Игры выше всех». Большая карточка — «Игры», в списке под ней — остальные группы, без повтора.
 */
class MyTimeLayoutTest {
    private val games = GroupDef(1, "Игры", GroupKind.GAMES)
    private val social = GroupDef(2, "Соцсети", GroupKind.SOCIAL)
    private val study = GroupDef(3, "Учёба", GroupKind.STUDY)
    private val custom = GroupDef(4, "Мультики", GroupKind.CUSTOM)
    private fun t(g: GroupDef, given: Int, usedMin: Int = 0) = GroupToday(g, given, 0, 0, usedMin * 60L)

    @Test
    fun gamesOnTopEvenWhenSocialHasLessLeft() {
        val l = MyTimeLayout.of(listOf(t(social, 30), t(games, 90), t(study, 120)), heroIsGroup = true)
        assertEquals("Игры", l.hero?.group?.name)
        assertEquals(listOf("Соцсети", "Учёба"), l.list.map { it.group.name })
    }

    @Test
    fun gamesClosedTodayStillOnTop() {
        val l = MyTimeLayout.of(listOf(t(games, 0), t(social, 45)), heroIsGroup = true)
        assertEquals("Игры", l.hero?.group?.name)
        assertEquals(listOf("Соцсети"), l.list.map { it.group.name })
    }

    @Test
    fun withoutGamesClosestRestrictedThenOrderByKind() {
        val l = MyTimeLayout.of(listOf(t(study, 120), t(custom, 60, 50), t(social, 45)), heroIsGroup = true)
        assertEquals("Мультики", l.hero?.group?.name)
        assertEquals(listOf("Соцсети", "Учёба"), l.list.map { it.group.name })
    }

    @Test
    fun nightOrBreakInHeroListShowsAllGroupsGamesFirst() {
        val l = MyTimeLayout.of(listOf(t(study, 120), t(social, 45), t(games, 60)), heroIsGroup = false)
        assertNull(l.hero)
        assertEquals(listOf("Игры", "Соцсети", "Учёба"), l.list.map { it.group.name })
    }

    @Test
    fun noGroups() {
        val l = MyTimeLayout.of(emptyList(), heroIsGroup = true)
        assertNull(l.hero)
        assertEquals(emptyList<GroupToday>(), l.list)
    }
}
