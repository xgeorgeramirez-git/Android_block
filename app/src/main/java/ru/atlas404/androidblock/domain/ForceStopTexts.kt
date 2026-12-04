package ru.atlas404.androidblock.domain

/**
 * FB-7: подписи кнопки «Остановить» в сведениях о приложении и кнопки подтверждения —
 * у разных прошивок (AOSP, HyperOS, Flyme) и языков они разные. Сравнение — через SettingsGuard.normalize.
 */
object ForceStopTexts {
    val STOP: Set<String> = setOf(
        "остановить", "принудительно остановить", "принудительная остановка", "закрыть", "завершить",
        "force stop", "force close",
    )
    val CONFIRM: Set<String> = setOf("ок", "ok", "да", "остановить", "принудительно остановить", "закрыть", "force stop")

    /** Пакеты, где открываются «Сведения о приложении» (на HyperOS — «Безопасность»). */
    val SETTINGS_PACKAGES: Set<String> = setOf("com.android.settings", "com.miui.securitycenter", "com.meizu.safe")

    fun isStop(text: CharSequence?) = SettingsGuard.normalize(text?.toString()) in STOP
    fun isConfirm(text: CharSequence?) = SettingsGuard.normalize(text?.toString()) in CONFIRM
}
