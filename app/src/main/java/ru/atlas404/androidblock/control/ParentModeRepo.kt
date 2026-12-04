package ru.atlas404.androidblock.control

import android.content.Context
import ru.atlas404.androidblock.data.EventType
import ru.atlas404.androidblock.data.nowPoint
import ru.atlas404.androidblock.domain.ParentMode
import ru.atlas404.androidblock.domain.ParentModeState

/**
 * R14 «Ограничения сняты». Хранится в SharedPreferences: служба проверяет режим на каждом событии
 * синхронно и быстро; переживает перезапуск и перезагрузку.
 */
object ParentModeRepo {
    private const val PREFS = "parent_mode"

    private fun read(context: Context): ParentModeState {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return ParentModeState(p.getLong("wall", 0), p.getLong("elapsed", 0), p.getLong("dur", 0))
    }

    private fun write(context: Context, s: ParentModeState) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putLong("wall", s.startWallMs).putLong("elapsed", s.startElapsedMs).putLong("dur", s.durationMs).apply()
    }

    fun remainingMs(context: Context): Long = ParentMode.remainingMs(read(context), nowPoint())

    fun isActive(context: Context) = remainingMs(context) > 0

    /** До какого момента (настенные часы) сняты ограничения. */
    fun untilWallMs(context: Context) = System.currentTimeMillis() + remainingMs(context)

    fun start(context: Context, reason: String) {
        write(context, ParentMode.start(nowPoint()))
        ru.atlas404.androidblock.Diagnostics.log(EventType.PARENT_MODE, "ограничения сняты на 30 мин: $reason")
        ControlService.start(context) // обновить текст значка в шторке
    }

    fun stop(context: Context) {
        write(context, ParentMode.stop())
        ru.atlas404.androidblock.Diagnostics.log(EventType.PARENT_MODE, "ограничения возвращены")
        ControlService.start(context)
    }
}
