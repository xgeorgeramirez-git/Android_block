package ru.atlas404.androidblock.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** R13. Ловит: открытые часы/приложения, закрытые обои/звук, обход через неузнанный экран, блок до мастера. */
class SettingsGuardTest {
    private fun d(pkg: String?, title: String?, setup: Boolean = true, parent: Boolean = false) =
        SettingsGuard.decide(ScreenInfo(pkg, title), setup, parent)

    @Test fun dateTimeNeedsPin() = assertEquals(GuardDecision.REQUIRE_PIN, d("com.android.settings", "Дата и время"))
    @Test fun appsNeedPin() = assertEquals(GuardDecision.REQUIRE_PIN, d("com.android.settings", "Приложения"))
    @Test fun securityAppNeedsPin() = assertEquals(GuardDecision.REQUIRE_PIN, d("com.miui.securitycenter", "Безопасность"))
    @Test fun unknownScreenNeedsPin() = assertEquals(GuardDecision.REQUIRE_PIN, d("com.android.settings", "Что-то новое"))
    @Test fun noTitleNeedsPin() = assertEquals(GuardDecision.REQUIRE_PIN, d("com.android.settings", null))

    @Test fun rootIsOpen() = assertEquals(GuardDecision.ALLOW, d("com.android.settings", "Настройки"))
    @Test fun wallpaperOpen() = assertEquals(GuardDecision.ALLOW, d("com.android.settings", "Обои"))
    @Test fun soundOpen() = assertEquals(GuardDecision.ALLOW, d("com.android.settings", "Звук и вибрация"))
    @Test fun displayOpen() = assertEquals(GuardDecision.ALLOW, d("com.android.settings", "Экран"))
    @Test fun wifiOpen() = assertEquals(GuardDecision.ALLOW, d("com.android.settings", "Wi‑Fi"))
    @Test fun caseAndSpacesIgnored() = assertEquals(GuardDecision.ALLOW, d("com.android.settings", "  ЗВУК  И   вибрация "))

    @Test fun otherAppsUntouched() = assertEquals(GuardDecision.ALLOW, d("com.android.thememanager", "Темы"))
    @Test fun nullPackageAllowed() = assertEquals(GuardDecision.ALLOW, d(null, "Дата и время"))

    @Test fun beforeSetupEverythingOpen() = assertEquals(GuardDecision.ALLOW, d("com.android.settings", "Дата и время", setup = false))
    @Test fun parentModeEverythingOpen() = assertEquals(GuardDecision.ALLOW, d("com.miui.securitycenter", "Безопасность", parent = true))

    // FB-6: установка из файла и удаление — через установщик, закрыт целиком
    @Test fun installerNeedsPin() = assertEquals(GuardDecision.REQUIRE_PIN, d("com.miui.packageinstaller", "Установить"))
    @Test fun googleInstallerNeedsPin() = assertEquals(GuardDecision.REQUIRE_PIN, d("com.google.android.packageinstaller", null))
    @Test fun installerOpenInParentMode() = assertEquals(GuardDecision.ALLOW, d("com.android.packageinstaller", "Установить", parent = true))

    // AB-20: название раздела — не первая надпись (сверху «Application icon» и т.п.)
    @Test fun allowedTitleAmongTopTexts() = assertEquals(
        GuardDecision.ALLOW,
        SettingsGuard.decide(ScreenInfo("com.android.settings", "Application icon", listOf("Search", "Sound & vibration")), true, false),
    )
    @Test fun noAllowedTextAnywhereNeedsPin() = assertEquals(
        GuardDecision.REQUIRE_PIN,
        SettingsGuard.decide(ScreenInfo("com.android.settings", null, listOf("Application icon", "Date & time")), true, false),
    )

    // FB-11 (HyperOS): экран разблокировки «Защиты приложений» не закрываем, а сами настройки защиты — закрываем
    @Test fun hyperOsAppLockPromptIsOpen() = assertEquals(
        GuardDecision.ALLOW,
        SettingsGuard.decide(ScreenInfo("com.miui.securitycenter", "Защита приложений", className = "com.miui.applicationlock.ConfirmAccessControl"), true, false),
    )
    @Test fun appLockSettingsPageNeedsPin() = assertEquals(
        GuardDecision.REQUIRE_PIN,
        SettingsGuard.decide(ScreenInfo("com.miui.securitycenter", "Защита приложений", className = "com.miui.securityscan.MainActivity"), true, false),
    )
    @Test fun hyperOsSectionNames() = listOf("Экран и яркость", "Обои и персонализация", "Темы", "Рабочий стол", "Уведомления и строка состояния")
        .forEach { assertEquals(it, GuardDecision.ALLOW, d("com.android.settings", it)) }
    @Test fun hyperOsBlockedSections() = listOf("Расширенные настройки", "Дата и время", "Спец. возможности", "Приложения", "Блокировка экрана", "Батарея")
        .forEach { assertEquals(it, GuardDecision.REQUIRE_PIN, d("com.android.settings", it)) }
    @Test fun splashOnlyDetected() {
        assertEquals(true, SettingsGuard.isSplashOnly(ScreenInfo("com.android.settings", "Значок приложения", emptyList())))
        assertEquals(true, SettingsGuard.isSplashOnly(ScreenInfo("com.android.settings", null, emptyList())))
        assertEquals(false, SettingsGuard.isSplashOnly(ScreenInfo("com.android.settings", "Значок приложения", listOf("Настройки"))))
    }

    @Test fun normalizeHandlesNbspAndHyphens() {
        // в Настройках встречаются неразрывный пробел и неразрывный дефис (Wi‑Fi)
        assertEquals("wi-fi", SettingsGuard.normalize("Wi‑Fi"))
        assertEquals("звук и вибрация", SettingsGuard.normalize("Звук и вибрация"))
    }

    // FB-18 (Xiaomi, журнал 06.12.2026): «Защита приложений» HyperOS 3 при открытии Telegram показывает
    // окно «Безопасности» без надписей (класс FrameLayout, не экран) — оно не раздел, закрывать нельзя
    private fun lock(cls: String?, title: String? = null, texts: List<String> = emptyList()) =
        SettingsGuard.decide(ScreenInfo("com.miui.securitycenter", title, texts, cls), true, false)

    @Test fun appLockOverlayWithoutTextIsOpen() = assertEquals(GuardDecision.ALLOW, lock("android.widget.FrameLayout"))

    @Test fun appLockOverlayViewClassIsOpen() = assertEquals(GuardDecision.ALLOW, lock("android.view.View"))

    @Test fun securityScreenWithTextsStillNeedsPin() =
        assertEquals(GuardDecision.REQUIRE_PIN, lock("android.widget.FrameLayout", texts = listOf("Безопасность", "Очистка")))

    @Test fun securityActivityWithoutTextsStillNeedsPin() =
        assertEquals(GuardDecision.REQUIRE_PIN, lock("com.miui.securityscan.MainActivity"))

    @Test fun unknownClassWithoutTextsStillNeedsPin() = assertEquals(GuardDecision.REQUIRE_PIN, lock(null))

    @Test fun settingsEmptyOverlayStillNeedsPin() = assertEquals(
        GuardDecision.REQUIRE_PIN,
        SettingsGuard.decide(ScreenInfo("com.android.settings", null, emptyList(), "android.widget.FrameLayout"), true, false),
    )
}
