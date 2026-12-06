package ru.atlas404.androidblock.domain

enum class GuardDecision { ALLOW, REQUIRE_PIN }

/**
 * Что на экране: пакет, заголовок окна и надписи верхней части экрана
 * (у разных прошивок название раздела бывает не первой надписью — AB-20).
 */
data class ScreenInfo(
    val packageName: String?,
    val title: String?,
    val topTexts: List<String> = emptyList(),
    /** Класс окна из события (например com.miui.applicationlock.ConfirmAccessControl). */
    val className: String? = null,
)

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
        // HyperOS 3 (журнал заказчика 04.12.2026)
        "экран и яркость", "обои и персонализация", "темы", "рабочий стол",
    )

    /**
     * Экран разблокировки «Защиты приложений» HyperOS (отпечаток/пароль) — его показывает «Безопасность»
     * перед открытием защищённого приложения. Закрывать его нельзя: иначе в Настройки не попасть совсем (FB-11).
     */
    val ALLOWED_CLASS_PARTS: Set<String> = setOf("confirmaccesscontrol", "applicationlock")

    /**
     * FB-18 (HyperOS 3, журнал 06.12.2026): «Защита приложений» при открытии защищённого приложения (Telegram)
     * показывает поверх него окно «Безопасности», а не экран: класс — обычный элемент (FrameLayout/View),
     * надписей наверху нет. Закрывать его — значит закрывать само разрешённое приложение.
     * Экран «Безопасности» — это экран (класс Activity) или окно с надписями: он по-прежнему по PIN.
     */
    val APP_LOCK_PACKAGES: Set<String> = setOf("com.miui.securitycenter", "com.meizu.safe")

    fun isAppLockOverlay(screen: ScreenInfo): Boolean {
        if (screen.packageName !in APP_LOCK_PACKAGES) return false
        val cls = screen.className ?: return false
        val plainView = cls.startsWith("android.widget.") || cls.startsWith("android.view.")
        val noText = (listOf(screen.title) + screen.topTexts).mapNotNull(::normalize).isEmpty()
        return plainView && noText
    }

    /** Надпись заставки запуска Android 12+ — значит, содержимого ещё нет (AB-21). */
    val SPLASH_TEXTS: Set<String> = setOf("значок приложения", "application icon")

    /** На экране только заставка или пусто — решать рано. */
    fun isSplashOnly(screen: ScreenInfo): Boolean =
        (listOf(screen.title) + screen.topTexts).mapNotNull(::normalize).all { it in SPLASH_TEXTS }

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
        val cls = screen.className?.lowercase()
        if (cls != null && ALLOWED_CLASS_PARTS.any { it in cls }) return GuardDecision.ALLOW
        if (isAppLockOverlay(screen)) return GuardDecision.ALLOW
        if (pkg != "com.android.settings") return GuardDecision.REQUIRE_PIN
        val candidates = (listOf(screen.title) + screen.topTexts).mapNotNull(::normalize)
        if (candidates.isEmpty()) return GuardDecision.REQUIRE_PIN
        return if (candidates.any { it in ROOT_TITLES || it in allowedTitles }) GuardDecision.ALLOW else GuardDecision.REQUIRE_PIN
    }
}
