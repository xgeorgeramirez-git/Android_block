package ru.atlas404.androidblock

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** S1: мастер — PIN ×2, код восстановления XXXX-XXXX-XXXX, «Далее» неактивна до галочки. */
@RunWith(AndroidJUnit4::class)
class S1WizardTest {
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
        val next = Device.ui.findObject(By.text("Далее"))
        assertFalse("«Далее» активна без галочки", next.isEnabled)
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
