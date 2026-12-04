package ru.atlas404.androidblock.domain

/** R14: «Ограничения сняты» — начало (настенные + монотонные часы) и длительность. */
data class ParentModeState(val startWallMs: Long = 0, val startElapsedMs: Long = 0, val durationMs: Long = 0)

object ParentMode {
    const val DEFAULT_MS = 30 * 60_000L

    fun start(now: Now, durationMs: Long = DEFAULT_MS): ParentModeState = ParentModeState(now.wallMs, now.elapsedMs, durationMs)

    /** Сколько ещё действует режим; 0 — ограничения работают. Перевод часов не продлевает режим. */
    fun remainingMs(state: ParentModeState, now: Now): Long {
        if (state.durationMs <= 0) return 0
        val passed = if (now.elapsedMs >= state.startElapsedMs) {
            now.elapsedMs - state.startElapsedMs
        } else {
            // перезагрузка: только настенные часы; перевод назад не даёт больше исходной длительности
            (now.wallMs - state.startWallMs).coerceAtLeast(0)
        }
        return (state.durationMs - passed).coerceIn(0, state.durationMs)
    }

    fun stop(): ParentModeState = ParentModeState()
}
