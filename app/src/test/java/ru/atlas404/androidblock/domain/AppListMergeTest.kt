package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** FB-5. Ловит: приложения рабочего пространства не видны, дубли Маркета двумя строками, сама программа в списке. */
class AppListMergeTest {
    private val own = "ru.atlas404.androidblock"

    @Test fun workOnlyAppIsListedAsWork() {
        val r = AppListMerge.merge(listOf(ProfileEntry("com.browser", "Браузер", work = true)), own)
        assertEquals(listOf(MergedApp("com.browser", "Браузер", AppPlace.WORK)), r)
    }

    @Test fun sameAppInBothProfilesIsOneRow() {
        val r = AppListMerge.merge(
            listOf(
                ProfileEntry("com.android.vending", "Play Маркет", work = false),
                ProfileEntry("com.android.vending", "Play Маркет", work = true),
            ),
            own,
        )
        assertEquals(listOf(MergedApp("com.android.vending", "Play Маркет", AppPlace.BOTH)), r)
    }

    @Test fun personalOnly() {
        val r = AppListMerge.merge(listOf(ProfileEntry("com.game", "Игра", work = false)), own)
        assertEquals(AppPlace.PERSONAL, r.single().place)
    }

    @Test fun ownPackageExcludedInAnyProfile() {
        val r = AppListMerge.merge(listOf(ProfileEntry(own, "Android_block", false), ProfileEntry(own, "Android_block", true)), own)
        assertEquals(emptyList<MergedApp>(), r)
    }

    @Test fun sortedByLabelIgnoringCase() {
        val r = AppListMerge.merge(
            listOf(ProfileEntry("b", "яблоко", false), ProfileEntry("a", "Арбуз", true), ProfileEntry("c", "банан", false)),
            own,
        )
        assertEquals(listOf("Арбуз", "банан", "яблоко"), r.map { it.label })
    }

    @Test fun personalLabelPreferred() {
        val r = AppListMerge.merge(listOf(ProfileEntry("x", "Рабочий X", true), ProfileEntry("x", "X", false)), own)
        assertEquals("X", r.single().label)
    }
}
