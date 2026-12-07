package ru.atlas404.androidblock

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.atlas404.androidblock.control.BlockAccessibilityService
import ru.atlas404.androidblock.control.BlockOverlay

/** S2: запрещённое приложение закрывается окном блокировки (FR-4, NFR-1). S3: лаунчер не блокируется (R8). */
@RunWith(AndroidJUnit4::class)
class S2BlockTest {
    @get:Rule val diag = DiagnosticRule()

    private val contacts by lazy {
        Device.resolvePackage(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CONTACTS))
            ?: Device.resolvePackage(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR))
            ?: error("нет приложения для проверки")
    }
    private val launcher by lazy { Device.resolvePackage(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME))!! }

    @Before
    fun setUp() {
        TestState.clean()
        // Каждый сценарий — с чистого листа: иначе уборка «пропущена» после соседнего сценария (20 с)
        ru.atlas404.androidblock.control.RecentsTestHook.resetHistory = true
        Device.wakeAndUnlock()
        Device.enableA11y(true)
        assertTrue("служба не подключилась", Device.waitUntil(15_000) { BlockAccessibilityService.connected })
    }

    @After
    fun tearDown() {
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive && !BlockAccessibilityService.stopInProgress }
        if (BlockOverlay.visible) runCatching { Device.click("Понятно") }
        // «Понятно» закрывает окно после уборки (≤ 3 с) — следующий сценарий не должен застать «Закрываю…»
        Device.waitUntil(6_000) { !BlockOverlay.visible }
        Device.ui.pressHome()
    }

    @Test
    fun blockedAppIsClosed() {
        TestState.block(contacts)
        Thread.sleep(500) // кэш запрещённых обновляется из базы
        val start = SystemClock.elapsedRealtime()
        Device.launchApp(contacts)
        val shown = Device.waitUntil(5_000) { BlockOverlay.visible }
        val ms = BlockAccessibilityService.lastBlockAt - start
        Log.i("S2", "NFR-1: блокировка за $ms мс")
        Device.metric("NFR-1: блокировка за $ms мс; приложение=$contacts")
        // Снимок — когда окно уже нарисовано (флаг ставится раньше первого кадра)
        Device.waitText("запрещено родителем", 3_000)
        Thread.sleep(300)
        Device.screenshot("s02-blocked")
        assertTrue("окно блокировки не появилось: ${Device.describeScreen()}", shown)
        assertTrue("блокировка дольше 2 с: $ms мс", ms in 0..2_000)
        Thread.sleep(500)
        assertNotEquals("запрещённое приложение на экране", contacts, Device.ui.currentPackageName)
        // FB-17: после блокировки программа убирает карточку из недавних; Pixel Launcher эмулятора карточки
        // не показывает (смахивание проверяет S11 на экране «недавних» как у Meizu) — здесь проверяем, что
        // уборка прошла и при неудаче включился запасной путь «Остановить»
        var result: String? = null
        var fallback: String? = null
        Device.waitUntil(30_000) {
            kotlinx.coroutines.runBlocking {
                val ev = Graph.events.recent(40)
                result = ev.firstOrNull {
                    it.type == "RECENTS" && it.details.startsWith(contacts) && !it.details.contains("пропущено") && !it.details.contains("снимок")
                }?.details
                fallback = ev.firstOrNull { it.type == "FORCE_STOP" && it.details.startsWith(contacts) }?.details
            }
            result != null && !BlockAccessibilityService.cleanupActive && !BlockAccessibilityService.stopInProgress
        }
        val recents = Device.shell("dumpsys activity recents").lines().count { "Recent #" in it && contacts in it }
        Device.metric("FB-17: $result; запасной путь: $fallback; карточек в недавних: $recents; окно=${BlockOverlay.visible}; состояние: ${Device.packageState(contacts)}")
        assertTrue("нет записи об уборке недавних: ${Device.describeScreen()}", result != null)
        if (result?.contains("карточка убрана") == true) {
            assertEquals("карточка запрещённого осталась в недавних", 0, recents)
        } else {
            assertTrue("карточка не убрана, а запасной путь «Остановить» не запускался: $result", fallback != null)
            // B-15: проверяем результат «Остановить», а не только запуск: приложение остановлено или уже было
            // остановлено; иначе — честная причина в журнале (прервано / чужие кнопки), но не «тишина»
            val f = fallback!!
            assertTrue("«Остановить» без итога: $f", f.contains("остановлено") || f.contains("прервано") || f.contains("не нажимаю"))
            if (f.endsWith(": остановлено") || f.endsWith(": уже остановлено")) {
                assertTrue("после «Остановить» приложение живо: ${Device.packageState(contacts)}", "stopped=true" in Device.shell("dumpsys package $contacts"))
            }
        }
        assertTrue("окно блокировки пропало во время уборки", BlockOverlay.visible)
        assertNotEquals("после уборки на экране запрещённое", contacts, Device.ui.currentPackageName)
        Device.click("Понятно")
        assertTrue("окно не убралось", Device.waitUntil(5_000) { !BlockOverlay.visible })
        // Уборка не должна ломать приложение: после снятия запрета оно запускается как обычно
        // (после принудительной остановки система до ~20 с не даёт его запустить — повторяем запуск до 40 с).
        kotlinx.coroutines.runBlocking { Graph.rules.setStatus(contacts, contacts, ru.atlas404.androidblock.data.AppStatus.FREE) }
        Thread.sleep(1_000)
        var opened = false
        val until = android.os.SystemClock.uptimeMillis() + 40_000
        while (!opened && android.os.SystemClock.uptimeMillis() < until) {
            Device.launchApp(contacts)
            opened = Device.waitUntil(8_000) { Device.ui.currentPackageName == contacts }
        }
        Device.metric("FB-17 после уборки и снятия запрета: открылось=$opened")
        assertTrue("после уборки разрешённое приложение не запускается: ${Device.describeScreen()}", opened)
        assertFalse("разрешённое приложение закрыто окном", BlockOverlay.visible)
    }

    /** Ревью M1, N1: частые повторные запуски не включают паузу — каждый заблокирован. */
    @Test
    fun rapidRelaunchesAreAllBlocked() {
        // предыдущий сценарий мог запустить уборку недавних или «Остановить» — дождаться их конца и задержки после «Домой»
        Device.waitUntil(30_000) { !BlockAccessibilityService.stopInProgress && !BlockAccessibilityService.cleanupActive }
        Thread.sleep(6_000)
        TestState.block(contacts)
        Thread.sleep(500)
        // После «Домой» Android до 5 с откладывает запуск приложений из фона (app switch delay),
        // поэтому ждём до 12 с; пауза 1,5 с между запусками — быстрее ребёнок не успеет (урок AB-15)
        repeat(6) { i ->
            // После «Остановить» (запасной путь FB-17) система до ~20 с не запускает приложение — первый запуск ждём дольше
            var shown = false
            val until = android.os.SystemClock.uptimeMillis() + if (i == 0) 35_000 else 12_000
            while (!shown && android.os.SystemClock.uptimeMillis() < until) {
                Device.launchApp(contacts)
                shown = Device.waitUntil(12_000) { BlockOverlay.visible }
            }
            assertTrue("запуск ${i + 1}: окно не появилось; ${Device.packageState(contacts)}; ${Device.describeScreen()}", shown)
            // Пока идёт уборка недавних (FB-17), «Понятно» ждёт её конца — ждём её сами
            Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive && !BlockAccessibilityService.stopInProgress }
            Device.click("Понятно")
            assertTrue("запуск ${i + 1}: окно не убралось", Device.waitUntil(5_000) { !BlockOverlay.visible })
            Thread.sleep(1_500)
        }
        Thread.sleep(500)
        assertNotEquals("после серии запусков приложение открыто", contacts, Device.ui.currentPackageName)
    }

    /** T4a: в защищённом наборе есть рабочий стол, клавиатура и звонилка (видимость пакетов Android 11+). */
    @Test
    fun protectedSetHasEssentials() {
        val snap = ru.atlas404.androidblock.control.SystemPackages.snapshot(Device.context)
        val dialer = Device.resolvePackage(Intent(Intent.ACTION_DIAL))
        val ime = android.provider.Settings.Secure.getString(Device.context.contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')
        assertTrue("нет рабочего стола $launcher в $snap", launcher in snap.protected)
        assertTrue("нет клавиатуры $ime", ime == null || ime in snap.protected)
        assertTrue("нет звонилки $dialer", dialer == null || dialer in snap.protected)
        val apps = ru.atlas404.androidblock.control.SystemPackages.launchableApps(Device.context)
        Device.metric("Приложений в списке: ${apps.size}, защищённых: ${snap.protected.size}")
        assertTrue("список приложений почти пуст (видимость пакетов?): ${apps.size}", apps.size >= 5)
    }

    @Test
    fun launcherIsNeverBlocked() {
        TestState.block(launcher)
        Thread.sleep(500)
        Device.ui.pressHome()
        Thread.sleep(1_500)
        Device.screenshot("s03-launcher")
        assertFalse("лаунчер заблокирован: ${Device.describeScreen()}", BlockOverlay.visible)
    }
}
