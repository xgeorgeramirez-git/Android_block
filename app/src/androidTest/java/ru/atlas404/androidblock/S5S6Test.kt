package ru.atlas404.androidblock

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.atlas404.androidblock.control.BlockAccessibilityService
import ru.atlas404.androidblock.data.EventType
import ru.atlas404.androidblock.data.SecurityStore

/** S5: выключенный контроль виден маме и попадает в журнал. S6: блокировка попыток PIN хранится в базе. */
@RunWith(AndroidJUnit4::class)
class S5S6Test {
    @get:Rule val diag = DiagnosticRule()

    @Before fun setUp() = TestState.configured()

    @Test
    fun controlOffShowsBannerAndLogs() {
        Device.enableA11y(true)
        Device.waitUntil(15_000) { BlockAccessibilityService.connected }
        Device.enableA11y(false)
        assertTrue("служба не отключилась", Device.waitUntil(10_000) { !BlockAccessibilityService.connected })
        Device.launchOwnApp()
        assertTrue("нет ввода PIN: ${Device.describeScreen()}", Device.waitText("Введите PIN"))
        Device.typeInto(0, TestState.PIN)
        Device.click("Войти")
        assertTrue("нет плашки: ${Device.describeScreen()}", Device.waitText("Контроль не работает"))
        Device.screenshot("s05-control-off")
        val logged = Device.waitUntil(5_000) {
            runBlocking { Graph.events.recent(20).any { it.type == EventType.CONTROL_OFF } }
        }
        assertTrue("нет события «контроль выключен» в журнале", logged)
    }

    /** Замер NFR: сколько длится одна проверка PIN на эмуляторе (в logcat ABMETRIC). */
    @Test
    fun pinCheckTiming() = kotlinx.coroutines.runBlocking {
        repeat(3) {
            val t0 = android.os.SystemClock.elapsedRealtime()
            Graph.security.checkPin(TestState.PIN)
            Device.metric("checkPin: ${android.os.SystemClock.elapsedRealtime() - t0} мс")
        }
    }

    @Test
    fun pinLockoutSurvivesRestart() {
        Device.launchOwnApp()
        assertTrue("нет ввода PIN: ${Device.describeScreen()}", Device.waitText("Введите PIN"))
        repeat(5) { i ->
            // поле снова доступно — прошлая проверка (хеширование) закончилась
            assertTrue("попытка ${i + 1}: поле недоступно: ${Device.describeScreen()}", Device.waitUntil(10_000) {
                Device.ui.findObject(androidx.test.uiautomator.By.clazz("android.widget.EditText"))?.isEnabled == true
            })
            Device.typeInto(0, "0000")
            Device.click("Войти")
            // ждём ответ именно на ЭТУ попытку: «Осталось попыток: 4, 3, 2, 1», после пятой — блокировка
            val expected = if (i < 4) "Осталось попыток: ${4 - i}" else "Слишком много попыток"
            assertTrue("попытка ${i + 1}: нет «$expected»: ${Device.describeScreen()}", Device.waitText(expected, 60_000))
        }
        assertTrue("нет блокировки: ${Device.describeScreen()}", Device.waitText("Слишком много попыток"))
        Device.screenshot("s06-lockout")
        // «перезапуск»: новое хранилище читает состояние из базы
        val fresh = SecurityStore(Graph.db.settings(), Graph.events)
        val remaining = runBlocking { fresh.remainingLockMs() }
        assertTrue("блокировка не сохранилась: $remaining", remaining in 1..60_000)
    }
}
