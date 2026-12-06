package ru.atlas404.androidblock

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.atlas404.androidblock.control.BlockAccessibilityService
import ru.atlas404.androidblock.control.ParentModeRepo
import ru.atlas404.androidblock.ui.Vendor
import ru.atlas404.androidblock.ui.VendorOverride

/**
 * FB-12: на Meizu без центра безопасности Flyme (Lucky 08) отдельного автозапуска нет — шаг «Автозапуск»
 * говорит об этом и ведёт в «О приложении» («Расход энергии и фоновая работа»). Эмулятор играет роль такого
 * Meizu: прошивка подменена, com.meizu.safe на эмуляторе нет.
 */
@RunWith(AndroidJUnit4::class)
class S10AutostartTest {
    @get:Rule val diag = DiagnosticRule()

    @Before
    fun setUp() {
        TestState.configured()
        VendorOverride.forced = Vendor.MEIZU
        Device.shell("dumpsys deviceidle whitelist -${Device.context.packageName}")
        Device.wakeAndUnlock()
        Device.enableA11y(true)
        assertTrue("служба не подключилась", Device.waitUntil(15_000) { BlockAccessibilityService.connected })
    }

    @After
    fun tearDown() {
        VendorOverride.forced = null
        ParentModeRepo.stop(Device.context)
        Device.ui.pressHome()
    }

    @Test
    fun meizuWithoutAutostartLeadsToBackgroundSettings() {
        Device.launchOwnApp()
        Device.toParentPin()
        assertTrue("нет ввода PIN: ${Device.describeScreen()}", Device.waitText("Введите PIN"))
        Device.enterPinUntilInside(TestState.PIN)
        Device.click("Настройки")
        Device.click("Проверить разрешения")
        assertTrue("нет списка разрешений: ${Device.describeScreen()}", Device.waitText("Контроль приложений"))
        assertTrue("нет пояснения «автозапуска нет»: ${Device.describeScreen()}", Device.scrollToText("автозапуска нет"))
        // M2: в списке выше появилась «Статистика использования» — кнопка ниже упоминания в тексте
        Device.scrollToExact("Расход энергии и фоновая работа")
        Device.screenshot("s10-meizu-autostart")
        Device.click("Расход энергии и фоновая работа")
        val opened = Device.waitUntil(8_000) {
            Device.ui.currentPackageName == "com.android.settings" &&
                Device.ui.findObject(androidx.test.uiautomator.By.textContains("Родительский контроль")) != null
        }
        Device.metric("FB-12: «О приложении» открыто=$opened; ${Device.describeScreen()}")
        assertTrue("не открылось «О приложении» программы: ${Device.describeScreen()}", opened)
    }
}
