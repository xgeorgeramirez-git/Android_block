package ru.atlas404.androidblock.domain

/** Прямоугольник на экране (в пикселях), как Rect у Android, но без зависимости от него. */
data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    val cx get() = (left + right) / 2
    val cy get() = (top + bottom) / 2

    fun contains(o: Box) = o.left >= left && o.top >= top && o.right <= right && o.bottom <= bottom
}

/**
 * Узел экрана недавних, у которого совпала надпись: текст, описание (contentDescription)
 * и рамки — самого узла и его предков, от узла к корню.
 */
data class RecentsNode(val text: String?, val desc: String?, val chain: List<Box>)

enum class Swipe { UP, RIGHT }

sealed interface CardPick {
    /** Карточка найдена: её рамка и порядок жестов (второй — если первый не убрал карточку). */
    data class Found(val card: Box, val swipes: List<Swipe>) : CardPick

    /** Сомнение — ничего не смахивать. */
    data class Doubt(val reason: String) : CardPick
}

/**
 * FB-17: какую карточку в недавних смахнуть после блокировки. Правило заказчицы: только карточку
 * с точным названием заблокированного приложения, целиком на экране; при любом сомнении — ничего.
 * У разных прошивок карточка устроена по-разному: у Meizu название в описании самой рамки,
 * у Launcher3 (эмулятор, Pixel) — в значке внутри рамки, поэтому рамку ищем среди предков.
 */
object RecentsCard {
    /**
     * Карточка — не меньше 40 % высоты и 25 % ширины экрана, но не весь экран (список, окно). Карточки
     * недавних: Meizu 69 %, HyperOS 55 %, Pixel 75 % высоты; виджет «Часы» HyperOS (21 %) — не карточка.
     */
    private const val MIN_H = 0.40
    private const val MIN_W = 0.25
    private const val MAX_W = 0.97

    /** Карточка почти во всю ширину — вертикальный список (MIUI), смахивается вбок. */
    private const val WIDE = 0.80

    const val NO_CARD = "карточки с таким названием нет"

    fun matches(s: String?, labels: Set<String>): Boolean {
        val n = SettingsGuard.normalize(s) ?: return false
        return labels.any { SettingsGuard.normalize(it) == n }
    }

    /**
     * FB-19 (HyperOS, журнал 06.12.2026): карточка недавних подписана «Telegram,Откреплено»,
     * «Google Play (рабочий профиль), Откреплено» — название, затем через запятую состояние.
     * Название карточки — до первой запятой, без пометки рабочего профиля.
     */
    fun cardTitle(desc: String?): String? {
        val head = desc?.substringBefore(',')?.trim() ?: return null
        val noProfile = head.replace(WORK_PROFILE, "").trim()
        return noProfile.takeIf { it.isNotEmpty() }
    }

    private val WORK_PROFILE = Regex("""\s*\((?:рабоч[^)]*|work[^)]*)\)\s*$""", RegexOption.IGNORE_CASE)

    /**
     * Узел — карточка этого приложения: описание (contentDescription) — точное название или подпись
     * HyperOS с этим названием. Узел с видимой надписью — это значок рабочего стола или подпись, не карточка
     * (на HyperOS значки рабочего стола остаются в дереве под недавними).
     */
    fun isCardOf(node: RecentsNode, labels: Set<String>): Boolean {
        if (SettingsGuard.normalize(node.text) != null) return false
        return matches(node.desc, labels) || matches(cardTitle(node.desc), labels)
    }

    fun onlyMatching(nodes: List<RecentsNode>, labels: Set<String>): List<RecentsNode> =
        nodes.filter { isCardOf(it, labels) }

    /**
     * Названия [pkg] для поиска карточки. Название, которое носит и другое приложение телефона,
     * не годится: по нему можно смахнуть чужую карточку (сомнение — ничего не делать).
     */
    fun labelsFor(pkg: String, own: Set<String>, apps: List<Pair<String, String>>): Set<String> {
        val others = apps.filter { it.first != pkg }.mapNotNull { SettingsGuard.normalize(it.second) }.toSet()
        return own.filter { l -> SettingsGuard.normalize(l)?.let { it !in others } == true }.toSet()
    }

    private fun cardOf(chain: List<Box>, screen: Box): Box? = chain.firstOrNull { b ->
        b.height >= screen.height * MIN_H && b.width >= screen.width * MIN_W && b.width <= screen.width * MAX_W
    }

    fun pick(nodes: List<RecentsNode>, labels: Set<String>, screen: Box): CardPick {
        if (labels.none { SettingsGuard.normalize(it) != null }) return CardPick.Doubt("нет названия приложения")
        val matched = onlyMatching(nodes, labels)
        if (matched.isEmpty()) return CardPick.Doubt(NO_CARD)
        val cards = matched.mapNotNull { cardOf(it.chain, screen) }.distinct()
        if (cards.isEmpty()) return CardPick.Doubt("надпись есть, рамки карточки нет")
        // Значок и рамка одной карточки — одна карточка: оставляем внешние рамки
        val outer = cards.filter { c -> cards.none { o -> o != c && o.contains(c) } }
        if (outer.size != 1) return CardPick.Doubt("$SEVERAL ${outer.size}")
        val card = outer.single()
        if (!screen.contains(card)) return CardPick.Doubt("карточка не целиком на экране")
        val swipes = if (card.width >= screen.width * WIDE) listOf(Swipe.RIGHT, Swipe.UP) else listOf(Swipe.UP, Swipe.RIGHT)
        return CardPick.Found(card, swipes)
    }

    /**
     * Сомнение окончательное (несколько карточек с одним названием) — от анимации недавних не зависит,
     * ждать дальше незачем. «Нет карточки», «нет рамки», «не целиком» могут быть от анимации или прокрутки.
     */
    fun isFinal(d: CardPick.Doubt): Boolean = d.reason.startsWith(SEVERAL)

    private const val SEVERAL = "карточек с таким названием"

    /** Начало и конец жеста: из середины карточки вверх за её край или вправо почти до края экрана. */
    fun path(card: Box, swipe: Swipe, screen: Box): Pair<Pair<Int, Int>, Pair<Int, Int>> {
        val from = card.cx to card.cy
        val to = when (swipe) {
            Swipe.UP -> card.cx to (screen.top + screen.height / 50).coerceAtMost(card.top - 1).coerceAtLeast(screen.top)
            Swipe.RIGHT -> (screen.right - 1 - screen.width / 50) to card.cy
        }
        return from to to
    }
}
