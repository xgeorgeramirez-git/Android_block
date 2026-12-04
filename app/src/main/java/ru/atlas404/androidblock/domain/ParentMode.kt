package ru.atlas404.androidblock.domain

/** R14: «Ограничения сняты» — начало (настенные + монотонные часы) и длительность. */
data class ParentModeState(val startWallMs: Long = 0, val startElapsedMs: Long = 0, val durationMs: Long = 0)

object ParentMode {
    const val DEFAULT_MS = 30 * 60_000L

    fun start(now: Now, durationMs: Long = DEFAULT_MS): ParentModeState = TODO()

    /** Сколько ещё действует режим; 0 — ограничения работают. Перевод часов не продлевает режим. */
    fun remainingMs(state: ParentModeState, now: Now): Long = TODO()

    fun stop(): ParentModeState = TODO()
}
