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
        ParentModeRepo.stop(Device.context)
        if (BlockOverlay.visible) runCatching { Device.click("На рабочий стол") }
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

    @Test
    fun parentModeOpensEverything() {
        ParentModeRepo.start(Device.context, "тест")
        open(Settings.ACTION_DATE_SETTINGS)
        Thread.sleep(4_000)
        assertFalse("в режиме «Ограничения сняты» дата закрыта: ${Device.describeScreen()}", BlockOverlay.visible)
    }
}
