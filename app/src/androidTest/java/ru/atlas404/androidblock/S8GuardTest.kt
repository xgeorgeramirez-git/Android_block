package ru.atlas404.androidblock

import android.content.Intent
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.atlas404.androidblock.control.BlockAccessibilityService
import ru.atlas404.androidblock.control.BlockOverlay
import ru.atlas404.androidblock.control.ParentModeRepo

/** R13/R14: Настройки по PIN, разделы персонализации открыты, «Ограничения сняты» открывает всё. */
@RunWith(AndroidJUnit4::class)
class S8GuardTest {
    @get:Rule val diag = DiagnosticRule()

    @Before
    fun setUp() {
        TestState.configured()
        ParentModeRepo.stop(Device.context)
        Device.wakeAndUnlock()
        Device.enableA11y(true)
        assertTrue("служба не подключилась", Device.waitUntil(15_000) { BlockAccessibilityService.connected })
        Thread.sleep(1_000) // служба узнала, что мастер пройден
    }

    @After
    fun tearDown() {
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive }
        ParentModeRepo.stop(Device.context)
        if (BlockOverlay.visible) runCatching { Device.click("Понятно") }
        // «Понятно» закрывает окно после уборки (≤ 3 с) — следующий сценарий не должен застать «Закрываю…»
        Device.waitUntil(6_000) { !BlockOverlay.visible }
        Device.ui.pressHome()
    }

    private fun open(action: String) {
        Device.context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
    }

    @Test
    fun dateTimeNeedsPin() {
        open(Settings.ACTION_DATE_SETTINGS)
        val shown = Device.waitUntil(6_000) { BlockOverlay.visible }
        Device.metric("S8 дата/время: окно=${BlockOverlay.visible}")
        assertTrue("дата и время открылись без PIN: ${Device.describeScreen()}", shown)
        assertTrue("нет текста «Нужен PIN родителя»", Device.waitText("Нужен PIN родителя", 3_000))
    }

    @Test
    fun soundIsOpen() {
        open(Settings.ACTION_SOUND_SETTINGS)
        Thread.sleep(4_000)
        Device.metric("S8 звук: окно=${BlockOverlay.visible}; ${Device.describeScreen()}")
        assertFalse("звук закрыт, а должен быть открыт: ${Device.describeScreen()}", BlockOverlay.visible)
    }

    /**
     * FB-16: закрытый раздел не оставляет Настройки «свёрнутыми» на нём. Повторное открытие Настроек
     * как со значка (без сброса задачи) — главный экран, разрешённый раздел открывается.
     */
    @Test
    fun closedSectionDoesNotStickSettings() {
        val t0 = android.os.SystemClock.elapsedRealtime()
        open(Settings.ACTION_DATE_SETTINGS)
        assertTrue("дата и время открылись без PIN: ${Device.describeScreen()}", Device.waitUntil(6_000) { BlockOverlay.visible })
        assertTrue("Настройки не возвращены на главный экран", Device.waitUntil(8_000) { BlockAccessibilityService.settingsResetDone > t0 })
        // затем программа убирает карточку Настроек из недавних (FB-17) — дождаться конца
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive }
        val events = kotlinx.coroutines.runBlocking {
            Graph.events.recent(30).filter { it.type == "SETTINGS_GUARD" || it.type == "RECENTS" }.map { "${it.type} ${it.details}" }
        }
        Device.metric("FB-16: $events")
        assertTrue("окно пропало до нажатия", BlockOverlay.visible)
        Device.click("Понятно")
        assertTrue("окно не убралось", Device.waitUntil(5_000) { !BlockOverlay.visible })
        Thread.sleep(1_500)
        // Как со значка: MAIN/LAUNCHER выводит прежнюю задачу Настроек, если она есть
        Device.launchApp("com.android.settings")
        Thread.sleep(4_000)
        Device.metric("FB-16 повторное открытие: окно=${BlockOverlay.visible}; ${Device.describeScreen()}")
        assertFalse("Настройки снова открылись на закрытом разделе: ${Device.describeScreen()}", BlockOverlay.visible)
        assertTrue("Настройки не на экране: ${Device.describeScreen()}", Device.ui.currentPackageName == "com.android.settings")
        Device.click("Notifications")
        Thread.sleep(4_000)
        Device.screenshot("s08-settings-main-after-guard")
        assertFalse("разрешённый раздел закрыт после закрытого: ${Device.describeScreen()}", BlockOverlay.visible)
        assertTrue("раздел «Уведомления» не открылся: ${Device.describeScreen()}", Device.waitText("Notification", 3_000))
    }

    @Test
    fun parentModeOpensEverything() {
        ParentModeRepo.start(Device.context, "тест")
        open(Settings.ACTION_DATE_SETTINGS)
        Thread.sleep(4_000)
        assertFalse("в режиме «Ограничения сняты» дата закрыта: ${Device.describeScreen()}", BlockOverlay.visible)
    }
}
