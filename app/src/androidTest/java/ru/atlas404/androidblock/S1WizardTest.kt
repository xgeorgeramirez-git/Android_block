package ru.atlas404.androidblock

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** S1: мастер — PIN ×2, код восстановления XXXX-XXXX-XXXX, «Далее» неактивна до галочки. */
@RunWith(AndroidJUnit4::class)
class S1WizardTest {
    @get:Rule val diag = DiagnosticRule()

    @Before fun setUp() = TestState.clean()

    @Test
    fun wizardPinAndRecovery() {
        Device.launchOwnApp()
        assertTrue("нет приветствия: ${Device.describeScreen()}", Device.waitText("Добро пожаловать"))
        Device.click("Начать")
        Device.typeInto(0, "1234")
        Device.click("Далее")
        assertTrue("нет повтора PIN: ${Device.describeScreen()}", Device.waitText("Повторите PIN"))
        Device.typeInto(0, "1234")
        Device.click("Далее")
        assertTrue("нет кода: ${Device.describeScreen()}", Device.waitText("Код восстановления"))
        val code = Device.ui.findObject(By.text(Regex("^[A-Z2-9]{4}-[A-Z2-9]{4}-[A-Z2-9]{4}$").toPattern()))
        Device.screenshot("s01-recovery")
        assertTrue("код не в формате XXXX-XXXX-XXXX: ${Device.describeScreen()}", code != null)
        // без галочки «Далее» не ведёт дальше
        Device.click("Далее")
        Thread.sleep(800)
        assertTrue("без галочки ушли с экрана кода", Device.waitText("Я записала код", 2_000))
        Device.click("Я записала код")
        Device.click("Далее")
        assertTrue("после галочки нет шага разрешений", Device.waitText("Разрешения", 10_000))
    }

    @Test
    fun mismatchReturnsToPin() {
        Device.launchOwnApp()
        Device.click("Начать")
        Device.typeInto(0, "1234")
        Device.click("Далее")
        Device.typeInto(0, "9999")
        Device.click("Далее")
        assertTrue("нет сообщения: ${Device.describeScreen()}", Device.waitText("PIN не совпадает"))
    }
}
