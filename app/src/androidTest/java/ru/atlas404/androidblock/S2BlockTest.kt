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
import ru.atlas404.androidblock.control.RecentsCleaner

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
        Device.wakeAndUnlock()
        Device.enableA11y(true)
        assertTrue("служба не подключилась", Device.waitUntil(15_000) { BlockAccessibilityService.connected })
    }

    @After
    fun tearDown() {
        Device.waitUntil(15_000) { !RecentsCleaner.inProgress && !BlockAccessibilityService.stopInProgress }
        if (BlockOverlay.visible) runCatching { Device.click("На рабочий стол") }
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
        Device.screenshot("s02-blocked")
        assertTrue("окно блокировки не появилось: ${Device.describeScreen()}", shown)
        assertTrue("блокировка дольше 2 с: $ms мс", ms in 0..2_000)
        Thread.sleep(500)
        assertNotEquals("запрещённое приложение на экране", contacts, Device.ui.currentPackageName)
        // FB-17: программа сама убирает карточку запрещённого из недавних (окно блокировки всё это время на экране)
        var result: String? = null
        Device.waitUntil(15_000) {
            result = kotlinx.coroutines.runBlocking {
                Graph.events.recent(30).firstOrNull { it.type == "RECENTS" && it.details.startsWith(contacts) }?.details
            }
            result != null && !RecentsCleaner.inProgress
        }
        val recents = Device.shell("dumpsys activity recents").lines().count { "Recent #" in it && contacts in it }
        Device.metric("FB-17: $result; карточек в недавних: $recents; окно=${BlockOverlay.visible}; состояние: ${Device.packageState(contacts)}")
        assertTrue("нет записи об уборке недавних: ${Device.describeScreen()}", result != null)
        assertTrue("карточка не убрана: $result", result!!.contains("карточка убрана"))
        assertEquals("карточка запрещённого осталась в недавних", 0, recents)
        assertTrue("окно блокировки пропало во время уборки", BlockOverlay.visible)
        assertNotEquals("после уборки на экране не рабочий стол", contacts, Device.ui.currentPackageName)
        Device.click("На рабочий стол")
        assertTrue("окно не убралось", Device.waitUntil(3_000) { !BlockOverlay.visible })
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
        Device.waitUntil(15_000) { !BlockAccessibilityService.stopInProgress && !RecentsCleaner.inProgress }
        Thread.sleep(6_000)
        TestState.block(contacts)
        Thread.sleep(500)
        // После «Домой» Android до 5 с откладывает запуск приложений из фона (app switch delay),
        // поэтому ждём до 12 с; пауза 1,5 с между запусками — быстрее ребёнок не успеет (урок AB-15)
        repeat(6) { i ->
            Device.launchApp(contacts)
            assertTrue(
                "запуск ${i + 1}: окно не появилось; ${Device.packageState(contacts)}; ${Device.describeScreen()}",
                Device.waitUntil(12_000) { BlockOverlay.visible },
            )
            // Пока идёт уборка недавних (FB-17), окно на время жеста пропускает касания — ждём её конца
            Device.waitUntil(10_000) { !RecentsCleaner.inProgress && !BlockAccessibilityService.stopInProgress }
            Device.click("На рабочий стол")
            assertTrue("запуск ${i + 1}: окно не убралось", Device.waitUntil(3_000) { !BlockOverlay.visible })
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
