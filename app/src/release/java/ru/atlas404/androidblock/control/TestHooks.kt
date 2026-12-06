package ru.atlas404.androidblock.control

import ru.atlas404.androidblock.domain.Interval

/** Выпускная сборка: крючков S-сценариев нет (B-14) — значения постоянные, запись ничего не меняет. */
object RecentsTestHook {
    var openRecents: (() -> Boolean)?
        get() = null
        set(@Suppress("UNUSED_PARAMETER") v) = Unit
    var extraPackages: Set<String>
        get() = emptySet()
        set(@Suppress("UNUSED_PARAMETER") v) = Unit
    var resetHistory: Boolean
        get() = false
        set(@Suppress("UNUSED_PARAMETER") v) = Unit
}

object EngineTestHook {
    val now: (() -> Long)? get() = null
    val usage: (() -> Map<String, Long>)? get() = null
    val intervals: (() -> List<Interval>)? get() = null
    val foreground: (() -> String?)? get() = null
}
