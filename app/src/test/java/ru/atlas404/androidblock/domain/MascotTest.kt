package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * FR-13, UX-сценарий 1 плана: талисман по остатку самой «близкой к концу» группы —
 * 033 больше часа, 093 15–60 мин, 031 до 15 мин, 048 время вышло, 104 запретные часы.
 */
class MascotTest {
    private val games = GroupDef(1, "Игры", GroupKind.GAMES)
    private val social = GroupDef(2, "Соцсети", GroupKind.SOCIAL)
    private val study = GroupDef(3, "Учёба", GroupKind.STUDY)
    private fun left(g: GroupDef, given: Int, remainingMin: Int) = GroupToday(g, given, 0, 0, (given - remainingMin) * 60L)

    @Test
    fun nightWins() {
        assertEquals("104", Mascot.of(listOf(left(games, 60, 50)), nightActive = true))
    }

    @Test
    fun noGroupsOrAllUsedIsSad() {
        assertEquals("048", Mascot.of(emptyList(), false))
        assertEquals("048", Mascot.of(listOf(left(games, 60, 0), left(social, 45, 0)), false))
    }

    @Test
    fun s13TwentyMinutesLeft() {
        assertEquals("093", Mascot.of(listOf(left(games, 60, 20)), false))
    }

    @Test
    fun boundaries() {
        assertEquals("033", Mascot.of(listOf(left(games, 120, 61)), false))
        assertEquals("093", Mascot.of(listOf(left(games, 120, 60)), false))
        assertEquals("093", Mascot.of(listOf(left(games, 60, 16)), false))
        assertEquals("031", Mascot.of(listOf(left(games, 60, 15)), false))
    }

    @Test
    fun minimumPositiveRemainingAmongGroups() {
        assertEquals("093", Mascot.of(listOf(left(games, 60, 0), left(social, 45, 20)), false))
        assertEquals("031", Mascot.of(listOf(left(games, 120, 90), left(social, 45, 10)), false))
    }

    @Test
    fun studyIgnoredWhenOtherGroupsExist() {
        assertEquals("033", Mascot.of(listOf(left(study, 120, 10), left(games, 120, 90)), false))
    }

    @Test
    fun onlyStudyUsed() {
        assertEquals("031", Mascot.of(listOf(left(study, 120, 10)), false))
    }

    @Test
    fun closedTodayGroupIgnored() {
        assertEquals("033", Mascot.of(listOf(GroupToday(social, 0, 0, 0, 0L), left(games, 120, 90)), false))
    }
}
