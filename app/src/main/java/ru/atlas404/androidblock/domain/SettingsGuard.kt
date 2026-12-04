package ru.atlas404.androidblock.domain

enum class GuardDecision { ALLOW, REQUIRE_PIN }

/** Что на экране: пакет и заголовок окна (или верхние надписи, если заголовка нет). */
data class ScreenInfo(val packageName: String?, val title: String?)

/**
 * R13: «Настройки» и «Безопасность» — только по PIN, кроме разделов персонализации.
 * Всё, что не узнано, — закрыто.
 */
object SettingsGuard {
    /** Пакеты, закрытые PIN-ом (Настройки и «Безопасность» Xiaomi/Meizu). */
    val GUARDED_PACKAGES: Set<String> = setOf("com.android.settings", "com.miui.securitycenter", "com.meizu.safe")

    /** Главный экран Настроек — открыт, иначе до разрешённых разделов не дойти. */
    val ROOT_TITLES: Set<String> = setOf("настройки", "settings")

    /** Разрешённые разделы (персонализация, Wi-Fi, Bluetooth). Сравнение без регистра и лишних пробелов. */
    val ALLOWED_TITLES: Set<String> = setOf(
        "обои", "обои и темы", "обои и стиль", "wallpaper", "wallpaper & style", "wallpapers",
        "звук и вибрация", "звук", "звуки и вибрация", "мелодия звонка", "рингтон", "sound", "sound & vibration",
        "экран", "дисплей", "яркость", "display", "display & brightness",
        "уведомления", "уведомления и строка состояния", "строка состояния", "notifications",
        "wi-fi", "wlan", "bluetooth",
    )

    fun normalize(title: String?): String? = TODO()

    fun decide(
        screen: ScreenInfo,
        setupDone: Boolean,
        parentModeActive: Boolean,
        allowedTitles: Set<String> = ALLOWED_TITLES,
    ): GuardDecision = TODO()
}
