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
        Device.toParentPin()
        assertTrue("нет ввода PIN: ${Device.describeScreen()}", Device.waitText("Введите PIN"))
        Device.enterPinUntilInside(TestState.PIN)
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
        Device.toParentPin()
        assertTrue("нет ввода PIN: ${Device.describeScreen()}", Device.waitText("Введите PIN"))
        repeat(5) { i ->
            assertTrue("попытка ${i + 1}: поле недоступно: ${Device.describeScreen()}", Device.waitUntil(30_000) {
                Device.ui.findObject(androidx.test.uiautomator.By.clazz("android.widget.EditText"))?.isEnabled == true
            })
            Device.typeInto(0, "0000")
            // Кнопка становится активной кадром позже ввода — нажатие в тот же миг теряется (урок AB-18):
            // повторяем нажатие, пока попытка не засчитана (лишнее нажатие безвредно: поле очищено, кнопка неактивна)
            var counted = false
            repeat(4) {
                if (counted) return@repeat
                Device.click("Войти")
                counted = Device.waitUntil(8_000) { runBlocking { Graph.security.lockout().failures } >= i + 1 }
            }
            counted = counted && runBlocking { Graph.security.lockout().failures } == i + 1
            assertTrue("попытка ${i + 1} не засчитана: ${runBlocking { Graph.security.lockout() }}; ${Device.describeScreen()}", counted)
        }
        // «перезапуск»: новое хранилище читает состояние из базы, программа открыта заново
        val fresh = SecurityStore(Graph.db.settings(), Graph.events)
        val remaining = runBlocking { fresh.remainingLockMs() }
        assertTrue("блокировка не сохранилась: $remaining", remaining in 1..60_000)
        // Сначала уйти со старого экрана ввода PIN: иначе toParentPin застаёт его ещё видимым (гонка с
        // пересозданием окна при CLEAR_TASK, CI 3d284fd) и возвращается, а новое окно открывается на «Моё время»
        Device.ui.pressHome()
        Device.waitUntil(5_000) { Device.ui.currentPackageName != Device.context.packageName }
        Device.launchOwnApp()
        Device.waitText("Привет", 10_000)
        Device.toParentPin()
        assertTrue("после повторного открытия нет блокировки: ${Device.describeScreen()}", Device.waitText("Слишком много попыток", 15_000))
        Device.screenshot("s06-lockout")
    }
}
