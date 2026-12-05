package ru.atlas404.androidblock.domain

enum class AutostartMode {
    /** Xiaomi: экран автозапуска в «Безопасности». */
    XIAOMI_SCREEN,

    /** Meizu с центром безопасности Flyme (com.meizu.safe): пробуем его экраны. */
    FLYME_SCREENS,

    /**
     * Meizu без центра безопасности (Lucky 08, Android 14): отдельного автозапуска нет. Шаг ведёт в
     * «Расход энергии и фоновая работа» и выполнен, когда фон без ограничений (FB-12).
     */
    NONE_BACKGROUND_ONLY,

    /** Остальные телефоны: шага нет. */
    NO_STEP,
}

/** FB-12: шаг мастера «Автозапуск» под прошивку. */
object AutostartStep {
    fun mode(xiaomi: Boolean, meizu: Boolean, meizuSecurityCenter: Boolean): AutostartMode = when {
        xiaomi -> AutostartMode.XIAOMI_SCREEN
        meizu && meizuSecurityCenter -> AutostartMode.FLYME_SCREENS
        meizu -> AutostartMode.NONE_BACKGROUND_ONLY
        else -> AutostartMode.NO_STEP
    }

    /** Выполнен ли шаг: где автозапуск есть, программа его не видит — отметка «Я сделала»; где нет — фон без ограничений. */
    fun done(mode: AutostartMode, batteryUnrestricted: Boolean, acked: Boolean): Boolean = when (mode) {
        AutostartMode.NONE_BACKGROUND_ONLY -> batteryUnrestricted
        AutostartMode.NO_STEP -> true
        else -> acked
    }
}
