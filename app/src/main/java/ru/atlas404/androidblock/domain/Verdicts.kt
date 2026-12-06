package ru.atlas404.androidblock.domain

/** Причина блокировки: запрещено (R7), лимит 0 (R3), время вышло (R2), запретные часы (R17), перерыв (R18). */
enum class Reason { FORBIDDEN, CLOSED_TODAY, TIME_UP, NIGHT, BREAK }

/** Вердикт для приложения на экране: все причины сразу (R-5 плана). */
data class Verdict(val reasons: Set<Reason>, val groupId: Long?, val nightUntilMs: Long?, val breakUntilMs: Long?) {
    val allowed: Boolean get() = reasons.isEmpty()

    /** Заголовок окна: FORBIDDEN > TIME_UP/CLOSED_TODAY > NIGHT > BREAK. */
    val main: Reason?
        get() = ORDER.firstOrNull { it in reasons }

    /** Копилка поможет, только если нет запрета, запретных часов и перерыва; в группу с лимитом 0 — нет (R3, R16, ревью M2). */
    val piggyHelps: Boolean get() = !allowed && reasons.none { it in HOPELESS } && Reason.CLOSED_TODAY !in reasons

    /** «+N» от родителя поможет при тех же условиях (запрет, ночь и перерыв снимаются другими кнопками). */
    val bonusHelps: Boolean get() = !allowed && reasons.none { it in HOPELESS }

    private companion object {
        val ORDER = listOf(Reason.FORBIDDEN, Reason.TIME_UP, Reason.CLOSED_TODAY, Reason.NIGHT, Reason.BREAK)
        val HOPELESS = setOf(Reason.FORBIDDEN, Reason.NIGHT, Reason.BREAK)
    }
}

data class VerdictInput(
    val pkg: String,
    val protected: Set<String>,
    val blocked: Set<String>,
    val pkgToGroup: Map<String, Long>,
    val groups: Map<Long, GroupToday>,
    val nightUntilMs: Long?,
    val breakUntilMs: Long?,
    val parentMode: Boolean,
)

/** R7 > R2/R3 > R17 > R18; защищённое (R8) и «Ограничения сняты» (R14) — никогда. */
object Verdicts {
    private val NONE = Verdict(emptySet(), null, null, null)

    fun of(i: VerdictInput): Verdict {
        if (i.pkg in i.protected || i.pkg in ProtectedApps.ALWAYS || i.parentMode) return NONE
        if (i.pkg in i.blocked) return Verdict(setOf(Reason.FORBIDDEN), null, null, null)
        val groupId = i.pkgToGroup[i.pkg] ?: return NONE
        val g = i.groups[groupId] ?: return NONE
        val reasons = LinkedHashSet<Reason>()
        if (g.closedToday) reasons += Reason.CLOSED_TODAY
        if (g.timeUp) reasons += Reason.TIME_UP
        val night = if (g.group.restricted) i.nightUntilMs else null
        val brk = if (g.group.restricted) i.breakUntilMs else null
        if (night != null) reasons += Reason.NIGHT
        if (brk != null) reasons += Reason.BREAK
        return Verdict(reasons, groupId, night, brk)
    }
}
