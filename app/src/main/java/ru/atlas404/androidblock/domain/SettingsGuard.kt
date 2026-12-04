package ru.atlas404.androidblock.domain

enum class GuardDecision { ALLOW, REQUIRE_PIN }

/**
 * Что на экране: пакет, заголовок окна и надписи верхней части экрана
 * (у разных прошивок название раздела бывает не первой надписью — AB-20).
 */
data class ScreenInfo(val packageName: String?, val title: String?, val topTexts: List<String> = emptyList())

/**
 * R13: «Настройки» и «Безопасность» — только по PIN, кроме разделов персонализации.
 * Всё, что не узнано, — закрыто.
 */
object SettingsGuard {
    /** Пакеты, закрытые PIN-ом (Настройки и «Безопасность» Xiaomi/Meizu). */
    val GUARDED_PACKAGES: Set<String> = setOf("com.android.settings", "com.miui.securitycenter", "com.meizu.safe")

    /** FB-6: установщики пакетов — закрыты целиком (установка из файла и удаление приложений). */
    val INSTALLER_PACKAGES: Set<String> = setOf(
        "com.android.packageinstaller", "com.google.android.packageinstaller", "com.miui.packageinstaller",
    )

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

    fun normalize(title: String?): String? {
        if (title == null) return null
        val t = title.replace('\u00A0', ' ').replace('\u2011', '-').replace('\u2010', '-')
            .trim().lowercase().replace(Regex("\\s+"), " ")
        return t.ifEmpty { null }
    }

    fun decide(
        screen: ScreenInfo,
        setupDone: Boolean,
        parentModeActive: Boolean,
        allowedTitles: Set<String> = ALLOWED_TITLES,
    ): GuardDecision {
        val pkg = screen.packageName ?: return GuardDecision.ALLOW
        if (!setupDone || parentModeActive) return GuardDecision.ALLOW
        if (pkg in INSTALLER_PACKAGES) return GuardDecision.REQUIRE_PIN
        if (pkg !in GUARDED_PACKAGES) return GuardDecision.ALLOW
        if (pkg != "com.android.settings") return GuardDecision.REQUIRE_PIN
        val candidates = (listOf(screen.title) + screen.topTexts).mapNotNull(::normalize)
        if (candidates.isEmpty()) return GuardDecision.REQUIRE_PIN
        return if (candidates.any { it in ROOT_TITLES || it in allowedTitles }) GuardDecision.ALLOW else GuardDecision.REQUIRE_PIN
    }
}
