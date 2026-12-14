package ru.atlas404.androidblock.domain

/** Вид группы. STUDY — «Учёба»: не закрывается ночью и перерывом, не считается в копилку и перерыв. */
enum class GroupKind { GAMES, SOCIAL, STUDY, CUSTOM }

/** Группа приложений с общим дневным лимитом (R1). */
data class GroupDef(val id: Long, val name: String, val kind: GroupKind) {
    /** Закрывается перерывом, считается в копилку (всё, кроме «Учёбы»). Запретные часы закрывают всё (FB4-1). */
    val restricted: Boolean get() = kind != GroupKind.STUDY
}

/** Приложение [pkg] было на экране в [startMs, endMs). */
data class Interval(val pkg: String, val startMs: Long, val endMs: Long) {
    val ms: Long get() = endMs - startMs
}
