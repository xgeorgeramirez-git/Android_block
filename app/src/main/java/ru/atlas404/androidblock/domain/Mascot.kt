package ru.atlas404.androidblock.domain

/**
 * FR-13: код стикера-талисмана на «Моё время» по остатку самой «близкой к концу» группы:
 * 104 — запретные часы, 048 — время вышло, 033 — больше часа, 093 — 15–60 мин, 031 — до 15 мин.
 */
object Mascot {
    fun of(groups: List<GroupToday>, nightActive: Boolean): String {
        if (nightActive) return "104"
        val given = groups.filter { it.givenMin > 0 }
        // Талисман про игры: «Учёба» учитывается, только если других групп нет.
        val pool = if (given.any { it.group.restricted }) given.filter { it.group.restricted } else given
        val minLeft = pool.map { it.remainingSec }.filter { it > 0 }.minOrNull() ?: return "048"
        return when {
            minLeft > 3_600L -> "033"
            minLeft > 900L -> "093"
            else -> "031"
        }
    }
}
