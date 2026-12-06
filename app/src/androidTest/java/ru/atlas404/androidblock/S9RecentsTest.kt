package ru.atlas404.androidblock

import android.app.ActivityManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.atlas404.androidblock.control.BlockAccessibilityService
import ru.atlas404.androidblock.control.ParentModeRepo

/**
 * FB-14/FB-15 (Meizu): смахивание карточки программы в недавних = принудительная остановка, служба контроля
 * снимается. Программа не должна оставлять свою задачу в недавних, когда с неё ушли; системные экраны,
 * открытые из программы, — в отдельной задаче.
 */
@RunWith(AndroidJUnit4::class)
class S9RecentsTest {
    @get:Rule val diag = DiagnosticRule()

    private val pkg get() = Device.context.packageName

    /** Задачи программы (её uid). */
    private fun ownTasks() = Device.context.getSystemService(ActivityManager::class.java).appTasks

    private fun recentsLines() = Device.shell("dumpsys activity recents").lines().filter { "Recent #" in it && ":$pkg" in it }

    @Before
    fun setUp() {
        TestState.configured()
        ParentModeRepo.stop(Device.context)
        Device.wakeAndUnlock()
        // Уборка недавних от прошлого сценария кончается «Домой» — дождаться, чтобы не закрыла программу посреди сценария
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive && !BlockAccessibilityService.stopInProgress }
    }

    @After
    fun tearDown() {
        ParentModeRepo.stop(Device.context)
        Device.enableA11y(true)
        Device.ui.pressHome()
    }

    @Test
    fun leavingRemovesOwnTask() {
        Device.enableA11y(true)
        Device.launchOwnApp()
        Device.toParentPin()
        assertTrue("нет ввода PIN: ${Device.describeScreen()}", Device.waitText("Введите PIN"))
        Device.enterPinUntilInside(TestState.PIN)
        assertTrue("у открытой программы нет задачи", ownTasks().isNotEmpty())
        Device.ui.pressHome()
        val gone = Device.waitUntil(5_000) { ownTasks().isEmpty() }
        Device.metric("FB-14 после «Домой»: задач=${ownTasks().size}; недавние=${recentsLines()}")
        assertTrue("задача программы осталась после ухода на рабочий стол", gone)
        assertEquals("программа в списке недавних", emptyList<String>(), recentsLines())
        // Недавние открыты — карточки программы нет, и служба контроля жива
        Device.ui.pressRecentApps()
        Thread.sleep(2_000)
        Device.screenshot("s09-recents-without-app")
        assertTrue("служба контроля отключилась", BlockAccessibilityService.connected)
        Device.ui.pressHome()
    }

    @Test
    fun systemScreenFromAppIsSeparateTask() {
        Device.enableA11y(false) // карточка «Контроль приложений» с кнопкой «Открыть настройки»
        Device.launchOwnApp()
        Device.toParentPin()
        assertTrue("нет ввода PIN: ${Device.describeScreen()}", Device.waitText("Введите PIN"))
        Device.enterPinUntilInside(TestState.PIN)
        // Предусловие: программа на экране (после выключения спецвозможности система иногда уводит на рабочий стол)
        if (!Device.waitText("Исправить", 3_000)) {
            Device.metric("S9: программа ушла с экрана до «Исправить»: ${Device.describeScreen()} — открываю снова")
            Device.launchOwnApp()
            Device.toParentPin()
            if (Device.waitText("Введите PIN", 5_000)) Device.enterPinUntilInside(TestState.PIN)
        }
        Device.click("Исправить")
        assertTrue("нет списка разрешений: ${Device.describeScreen()}", Device.waitText("Контроль приложений"))
        Device.click("Открыть настройки")
        assertTrue(
            "настройки не открылись: ${Device.describeScreen()}",
            Device.waitUntil(8_000) { Device.ui.currentPackageName == "com.android.settings" },
        )
        Thread.sleep(1_000)
        val tops = ownTasks().map { it.taskInfo.topActivity?.packageName }
        Device.metric("FB-14 настройки из программы: верх задач программы=$tops; недавние=${recentsLines()}")
        assertTrue("настройки открылись внутри задачи программы: $tops", tops.all { it == pkg })
        // «Назад» возвращает в программу без PIN (мама настраивает разрешения)
        Device.ui.pressBack()
        assertTrue("«Назад» не вернул в программу: ${Device.describeScreen()}", Device.waitText("Контроль приложений", 8_000))
        Device.ui.pressHome()
        assertTrue("задача программы осталась после ухода", Device.waitUntil(5_000) { ownTasks().isEmpty() })
    }
}
