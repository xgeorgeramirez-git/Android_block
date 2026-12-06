package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * R12, R-12 (согласованное предложение 3): игры → «Игры», соцсети и видео → «Соцсети», остальное — «Свободно».
 * Ловит: мессенджер (связь с родителями) сам уходит в «Соцсети».
 */
class CategorizeTest {
    private val game = 0
    private val video = 2
    private val socialCat = 4
    private val productivity = 7
    private val undefined = -1

    @Test
    fun messengersStayFreeEvenWithSocialCategory() {
        assertNull(Categorize.suggest("org.telegram.messenger", socialCat, false))
        assertNull(Categorize.suggest("com.whatsapp", socialCat, false))
        assertNull(Categorize.suggest("ru.oneme.app", socialCat, false))
        assertNull(Categorize.suggest("com.vk.im", socialCat, false))
        assertNull(Categorize.suggest("com.discord", socialCat, false))
        assertNull(Categorize.suggest("com.viber.voip", socialCat, false))
    }

    @Test
    fun knownVideoAppsGoToSocialWhateverCategory() {
        assertEquals(GroupKind.SOCIAL, Categorize.suggest("com.google.android.youtube", video, false))
        assertEquals(GroupKind.SOCIAL, Categorize.suggest("video.like", undefined, false))
        assertEquals(GroupKind.SOCIAL, Categorize.suggest("com.zhiliaoapp.musically", undefined, false))
    }

    @Test
    fun gameCategoryOrLegacyFlagGoesToGames() {
        assertEquals(GroupKind.GAMES, Categorize.suggest("com.roblox.client", game, false))
        assertEquals(GroupKind.GAMES, Categorize.suggest("com.mojang.minecraftpe", undefined, true))
    }

    @Test
    fun socialOrVideoCategoryGoesToSocial() {
        assertEquals(GroupKind.SOCIAL, Categorize.suggest("com.example.chat", socialCat, false))
        assertEquals(GroupKind.SOCIAL, Categorize.suggest("com.example.player", video, false))
    }

    @Test
    fun otherCategoriesStayFree() {
        assertNull(Categorize.suggest("com.android.calculator2", undefined, false))
        assertNull(Categorize.suggest("ru.uchi.app", productivity, false))
        assertNull(Categorize.suggest("ru.sotaconnect", undefined, false))
    }
}
