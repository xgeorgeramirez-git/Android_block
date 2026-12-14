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
        val l = MyTimeLayout.of(listOf(t(social, 30), t(games, 90), t(study, 120)))
        assertEquals("Игры", l.hero?.group?.name)
        assertEquals(listOf("Соцсети", "Учёба"), l.list.map { it.group.name })
    }

    @Test
    fun gamesClosedTodayStillOnTop() {
        val l = MyTimeLayout.of(listOf(t(games, 0), t(social, 45)))
        assertEquals("Игры", l.hero?.group?.name)
        assertEquals(listOf("Соцсети"), l.list.map { it.group.name })
    }

    @Test
    fun withoutGamesClosestRestrictedThenOrderByKind() {
        val l = MyTimeLayout.of(listOf(t(study, 120), t(custom, 60, 50), t(social, 45)))
        assertEquals("Мультики", l.hero?.group?.name)
        assertEquals(listOf("Соцсети", "Учёба"), l.list.map { it.group.name })
    }

    /** FB2-5 (07.12 21:22): «сверху со смайликом всегда про игры … и без дублей» — и в запретные часы, и в перерыв. */
    @Test
    fun nightOrBreakStillGamesOnTopWithoutDuplicates() {
        val l = MyTimeLayout.of(listOf(t(study, 120), t(social, 45), t(games, 60)))
        assertEquals("Игры", l.hero?.group?.name)
        assertEquals(listOf("Соцсети", "Учёба"), l.list.map { it.group.name })
    }

    @Test
    fun noGroups() {
        val l = MyTimeLayout.of(emptyList())
        assertNull(l.hero)
        assertEquals(emptyList<GroupToday>(), l.list)
    }

    /**
     * FB2-3 (07.12.2026, Meizu): «Игры» 0 мин, а талисман улыбается — он смотрел на «Соцсети» (30 мин).
     * Талисман — по группе в большой карточке, с градацией 033 > 1 ч, 093 15–60 мин, 031 < 15 мин, 048 вышло.
     */
    @Test
    fun mascotFollowsHeroGroupWithGradation() {
        fun m(gamesUsed: Int) = MyTimeLayout.of(listOf(t(games, 90, gamesUsed), t(social, 30))).mascot(nightActive = false)
        assertEquals("048", m(90))
        assertEquals("048", m(107))
        assertEquals("031", m(80))
        assertEquals("093", m(60))
        assertEquals("033", m(0))
    }

    @Test
    fun mascotNightAndClosedToday() {
        val night = MyTimeLayout.of(listOf(t(games, 90)))
        assertEquals("104", night.mascot(nightActive = true))
        val closed = MyTimeLayout.of(listOf(t(games, 0), t(social, 30)))
        assertEquals("048", closed.mascot(nightActive = false))
    }

    /**
     * FB3-2 (14.12.2026): «лимит час, отыграл час — блокируется, а в меню пишет 0 минут из 1 часа».
     * Большая карточка показывала остаток без слова «осталось» — «0 мин из 1 ч» читалось как «потрачено 0».
     */
    @Test
    fun heroSaysLeftAndSpent() {
        assertEquals(HeroText("осталось", "0 мин", "потратил 1 ч из 1 ч"), HeroText.of(t(games, 60, 60)))
        assertEquals(HeroText("осталось", "20 мин", "потратил 40 мин из 1 ч"), HeroText.of(t(games, 60, 40)))
        assertEquals(HeroText("осталось", "1 ч 30 мин", "потратил 0 мин из 1 ч 30 мин"), HeroText.of(t(games, 90)))
        // Бонус родителя входит в «дано» (G1: дано 75, использовано 60, осталось 15)
        assertEquals(HeroText("осталось", "15 мин", "потратил 1 ч из 1 ч 15 мин"), HeroText.of(GroupToday(games, 60, 15, 0, 3600)))
    }

    /** FB3-3 (14.12.2026): «может добавить „время вышло“ — надпись там, где полоска». */
    @Test
    fun emptyBarSaysTimeIsUp() {
        assertEquals("Время вышло", HeroText.barLabel(t(games, 60, 60)))
        assertEquals("Время вышло", HeroText.barLabel(t(social, 30, 31)))
        assertNull(HeroText.barLabel(t(games, 60, 59)))
        assertNull("«сегодня нельзя» — своя надпись", HeroText.barLabel(t(social, 0)))
    }
}
