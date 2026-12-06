package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** FB-17: какую карточку недавних смахнуть. При любом сомнении — ничего (Doubt). */
class RecentsCardTest {
    private val screen = Box(0, 0, 1080, 2400)

    /** Карточка Launcher3: значок с подписью внутри большой рамки задачи внутри списка на весь экран. */
    private fun launcher3Icon(label: String, card: Box) = RecentsNode(
        text = null,
        desc = label,
        chain = listOf(Box(card.cx - 60, card.top - 150, card.cx + 60, card.top - 30), card, Box(0, 0, 1080, 2400)),
    )

    /** Карточка Meizu: FrameLayout с названием приложения в contentDescription — сама рамка. */
    private fun meizuCard(label: String, card: Box) = RecentsNode(text = null, desc = label, chain = listOf(card, Box(0, 300, 1080, 2100)))

    @Test
    fun exactLabelFindsCardAroundIcon() {
        val card = Box(180, 600, 900, 1900)
        val p = RecentsCard.pick(listOf(launcher3Icon("Контакты", card)), setOf("Контакты"), screen)
        assertEquals(CardPick.Found(card, listOf(Swipe.UP, Swipe.RIGHT)), p)
    }

    @Test
    fun meizuFrameIsTheCard() {
        val card = Box(160, 500, 920, 1800)
        val p = RecentsCard.pick(listOf(meizuCard("Likee", card)), setOf("Likee"), screen)
        assertEquals(card, (p as CardPick.Found).card)
    }

    @Test
    fun similarNamesAreNotTheSame() {
        val card = Box(180, 600, 900, 1900)
        val nodes = listOf(launcher3Icon("Контакты Google", card), launcher3Icon("Мои контакты", card))
        val p = RecentsCard.pick(nodes, setOf("Контакты"), screen)
        assertTrue(p is CardPick.Doubt)
    }

    @Test
    fun matchIgnoresCaseAndSpacesOnly() {
        assertTrue(RecentsCard.matches(" контакты ", setOf("Контакты")))
        assertTrue(!RecentsCard.matches("Контакты 2", setOf("Контакты")))
        assertTrue(!RecentsCard.matches(null, setOf("Контакты")))
        assertTrue(!RecentsCard.matches("", setOf("")))
    }

    @Test
    fun twoDifferentCardsWithTheSameNameIsDoubt() {
        val nodes = listOf(meizuCard("Likee", Box(40, 500, 520, 1800)), meizuCard("Likee", Box(560, 500, 1040, 1800)))
        assertTrue(RecentsCard.pick(nodes, setOf("Likee"), screen) is CardPick.Doubt)
    }

    @Test
    fun iconAndFrameOfOneCardAreOneCard() {
        // В одной карточке и значок, и сама рамка подписаны названием — это одна карточка, не две
        val card = Box(180, 600, 900, 1900)
        val nodes = listOf(launcher3Icon("Likee", card), RecentsNode(null, "Likee", listOf(card, screen)))
        assertEquals(card, (RecentsCard.pick(nodes, setOf("Likee"), screen) as CardPick.Found).card)
    }

    @Test
    fun cardPartlyOffScreenIsDoubt() {
        val card = Box(800, 600, 1500, 1900) // соседняя карточка, видна наполовину
        assertTrue(RecentsCard.pick(listOf(meizuCard("Likee", card)), setOf("Likee"), screen) is CardPick.Doubt)
    }

    @Test
    fun noCardIsDoubt() {
        assertTrue(RecentsCard.pick(emptyList(), setOf("Likee"), screen) is CardPick.Doubt)
    }

    @Test
    fun blankLabelIsDoubt() {
        val card = Box(160, 500, 920, 1800)
        assertTrue(RecentsCard.pick(listOf(meizuCard("", card)), setOf(""), screen) is CardPick.Doubt)
        assertTrue(RecentsCard.pick(listOf(meizuCard("Likee", card)), emptySet(), screen) is CardPick.Doubt)
    }

    @Test
    fun smallLabelWithoutBigFrameIsDoubt() {
        // Только подпись (например, в строке поиска недавних) — рамки карточки нет
        val n = RecentsNode("Likee", null, listOf(Box(100, 100, 300, 160), Box(0, 80, 1080, 200), screen))
        assertTrue(RecentsCard.pick(listOf(n), setOf("Likee"), screen) is CardPick.Doubt)
    }

    @Test
    fun wholeScreenIsNeverACard() {
        // Совпала надпись, но вокруг неё только окно целиком — это не карточка
        val n = RecentsNode(null, "Likee", listOf(screen))
        assertTrue(RecentsCard.pick(listOf(n), setOf("Likee"), screen) is CardPick.Doubt)
    }

    @Test
    fun fullWidthCardSwipesSideways() {
        // Вертикальный список недавних (MIUI): карточка почти во всю ширину — смахивается вбок
        val card = Box(30, 600, 1050, 1700)
        val p = RecentsCard.pick(listOf(meizuCard("Likee", card)), setOf("Likee"), screen) as CardPick.Found
        assertEquals(listOf(Swipe.RIGHT, Swipe.UP), p.swipes)
    }

    @Test
    fun swipeStaysOnScreen() {
        val card = Box(180, 600, 900, 1900)
        for (s in Swipe.entries) {
            val (from, to) = RecentsCard.path(card, s, screen)
            for ((x, y) in listOf(from, to)) {
                assertTrue("$s за экраном: $x,$y", x in 0 until screen.width && y in 0 until screen.height)
            }
            assertTrue("$s начинается не в карточке", from.first in card.left..card.right && from.second in card.top..card.bottom)
        }
        val up = RecentsCard.path(card, Swipe.UP, screen)
        assertTrue("вверх должен уводить выше карточки", up.second.second < card.top)
    }

    @Test
    fun sharedLabelIsNotUsed() {
        val apps = listOf("com.a.browser" to "Браузер", "com.b.browser" to "браузер ", "com.likee" to "Likee")
        assertEquals(emptySet<String>(), RecentsCard.labelsFor("com.a.browser", setOf("Браузер"), apps))
        assertEquals(setOf("Likee"), RecentsCard.labelsFor("com.likee", setOf("Likee", ""), apps))
        // То же приложение в рабочем пространстве — то же название, это не «другое приложение»
        assertEquals(setOf("Likee"), RecentsCard.labelsFor("com.likee", setOf("Likee"), apps + ("com.likee" to "Likee")))
    }

    // FB-19: подписи карточек HyperOS (журнал Xiaomi 06.12.2026)
    @Test
    fun hyperOsCardTitles() {
        assertEquals("Telegram", RecentsCard.cardTitle("Telegram,Откреплено"))
        assertEquals("Google Play", RecentsCard.cardTitle("Google Play (рабочий профиль), Откреплено"))
        assertEquals("Файлы", RecentsCard.cardTitle("Файлы,Откреплено"))
        assertEquals("Likee", RecentsCard.cardTitle("Likee"))
    }

    @Test
    fun hyperOsCardIsFound() {
        val card = Box(246, 535, 833, 1865)
        val nodes = listOf(
            RecentsNode(null, "Telegram,Откреплено", listOf(Box(0, 535, 218, 1865), screen)),
            RecentsNode(null, "Google Play (рабочий профиль), Откреплено", listOf(card, screen)),
        )
        assertEquals(card, (RecentsCard.pick(nodes, setOf("Google Play"), screen) as CardPick.Found).card)
    }

    @Test
    fun hyperOsSimilarTitleIsNotTheApp() {
        val card = Box(246, 535, 833, 1865)
        val p = RecentsCard.pick(listOf(RecentsNode(null, "Google Play Игры,Откреплено", listOf(card, screen))), setOf("Google Play"), screen)
        assertTrue(p is CardPick.Doubt)
    }

    @Test
    fun homeIconWithTextIsNotACard() {
        // Значок «Настройки» рабочего стола (надпись + описание) под недавними HyperOS — не карточка,
        // даже если его родитель большой
        val icon = RecentsNode("Настройки", "Настройки", listOf(Box(540, 1302, 794, 1577), Box(30, 700, 1040, 1800), screen))
        assertTrue(RecentsCard.pick(listOf(icon), setOf("Настройки"), screen) is CardPick.Doubt)
    }

    @Test
    fun hyperOsClockWidgetIsNotACard() {
        // Виджет «Часы» рабочего стола HyperOS (описание без надписи, 944x512) остаётся в дереве под недавними
        val widget = RecentsNode(null, "Часы", listOf(Box(68, 160, 1012, 672), screen))
        assertTrue(RecentsCard.pick(listOf(widget), setOf("Часы"), screen) is CardPick.Doubt)
    }

    @Test
    fun severalCardsIsAFinalDoubtOthersMayBeAnimation() {
        // FB-22: окно ждёт уборку ≤ 3 с — при окончательном сомнении искать дальше незачем
        val two = RecentsCard.pick(
            listOf(
                RecentsNode(null, "Контакты", listOf(Box(40, 600, 520, 1700), screen)),
                RecentsNode(null, "Контакты", listOf(Box(560, 600, 1040, 1700), screen)),
            ),
            setOf("Контакты"),
            screen,
        ) as CardPick.Doubt
        assertTrue(RecentsCard.isFinal(two))
        assertFalse(RecentsCard.isFinal(CardPick.Doubt(RecentsCard.NO_CARD)))
        assertFalse(RecentsCard.isFinal(CardPick.Doubt("надпись есть, рамки карточки нет")))
        assertFalse(RecentsCard.isFinal(CardPick.Doubt("карточка не целиком на экране")))
    }
}
