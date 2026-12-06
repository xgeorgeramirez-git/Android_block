package ru.atlas404.androidblock.control

import ru.atlas404.androidblock.domain.Interval

/**
 * Крючки S-сценариев — только в отладочной сборке (B-14); в выпускной — пустышки (src/release).
 * Эмулятор (Pixel Launcher) не показывает карточки недавних службам спецвозможностей,
 * поэтому тест открывает свой экран «недавних», устроенный как у Meizu.
 */
object RecentsTestHook {
    @Volatile var openRecents: (() -> Boolean)? = null
    @Volatile var extraPackages: Set<String> = emptySet()
    /** Забыть, какие приложения недавно убирали (каждый сценарий начинает с чистого листа). */
    @Volatile var resetHistory = false
}

/** M2: подставные «сейчас», учёт по пакетам и интервалы игры — для S13–S22 без настоящих минут. */
object EngineTestHook {
    @Volatile var now: (() -> Long)? = null
    @Volatile var usage: (() -> Map<String, Long>)? = null
    @Volatile var intervals: (() -> List<Interval>)? = null
    /** Приложение «на экране» для предупреждений (без настоящей статистики). */
    @Volatile var foreground: (() -> String?)? = null
}
