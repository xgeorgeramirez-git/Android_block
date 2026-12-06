package ru.atlas404.androidblock

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.atlas404.androidblock.control.BlockAccessibilityService
import ru.atlas404.androidblock.control.BlockOverlay
import ru.atlas404.androidblock.control.RecentsTestHook
import ru.atlas404.androidblock.control.SystemPackages

/**
 * FB-17: после блокировки программа смахивает карточку запрещённого в недавних — только с точным названием,
 * при сомнении ничего. Экран недавних — как у Meizu (FakeRecentsActivity): Pixel Launcher эмулятора
 * карточки службам спецвозможностей не отдаёт (снимок CI 05.12: 7 узлов, карточек нет).
 */
@RunWith(AndroidJUnit4::class)
class S11RecentsCardTest {
    @get:Rule val diag = DiagnosticRule()

    private val contacts by lazy {
        Device.resolvePackage(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CONTACTS))
            ?: error("нет приложения «Контакты»")
    }
    private val label by lazy { SystemPackages.label(Device.context, contacts) }

    private var fakeCmd = ""

    private fun useFakeRecents(vararg cards: String) {
        val ctx = Device.context
        RecentsTestHook.extraPackages = setOf(ctx.packageName)
        RecentsTestHook.resetHistory = true
        // Экран недавних открывает сам тест сразу после блокировки (команда оболочки — без задержки Android
        // после «Домой», AB-15; запуск из программы и из её потоков задерживался или блокировался — CI 06.12).
        // Программа на «открыть недавние» ничего не делает и ищет карточку, как в настоящих недавних.
        fakeCmd = "am start -W -n ${ctx.packageName}/.FakeRecentsActivity -f 0x10008000 --esa ${FakeRecentsActivity.EXTRA_LABELS} " +
            cards.joinToString(",") { it.replace(',', ';') }
        RecentsTestHook.openRecents = { true }
    }

    private fun lastRecentsEvent(): String? = kotlinx.coroutines.runBlocking {
        Graph.events.recent(30).firstOrNull { it.type == "RECENTS" && it.details.startsWith(contacts) }?.details
    }

    @Before
    fun setUp() {
        TestState.clean()
        synchronized(FakeRecentsActivity.removed) { FakeRecentsActivity.removed.clear() }
        Device.wakeAndUnlock()
        Device.enableA11y(true)
        assertTrue("служба не подключилась", Device.waitUntil(15_000) { BlockAccessibilityService.connected })
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive && !BlockAccessibilityService.stopInProgress }
    }

    @After
    fun tearDown() {
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive && !BlockAccessibilityService.stopInProgress }
        RecentsTestHook.openRecents = null
        RecentsTestHook.extraPackages = emptySet()
        if (BlockOverlay.visible) runCatching { Device.click("На рабочий стол") }
        FakeRecentsActivity.current?.finish()
        Device.waitUntil(5_000) { FakeRecentsActivity.current == null }
        Device.ui.pressHome()
    }

    /**
     * Ребёнок открыл запрещённое и СРАЗУ нажал «На рабочий стол» (заказчица 06.12.2026: «нажал — и закрылось»):
     * окно закрывается мгновенно, уборка бросается. Потом ребёнок сам открывает недавние (тест открывает
     * экран как у Meizu/HyperOS) — программа смахивает карточку, которую не успела убрать.
     */
    private fun blockPressHomeThenOpenRecents(): Long {
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive && !BlockAccessibilityService.stopInProgress }
        RecentsTestHook.resetHistory = true
        TestState.block(contacts)
        Thread.sleep(500)
        Device.launchApp(contacts)
        assertTrue("окно блокировки не появилось: ${Device.describeScreen()}", Device.waitUntil(8_000) { BlockOverlay.visible })
        val t0 = android.os.SystemClock.uptimeMillis()
        Device.click("На рабочий стол")
        Device.waitUntil(3_000) { !BlockOverlay.visible }
        val reaction = android.os.SystemClock.uptimeMillis() - t0
        Thread.sleep(1_000)
        Device.shell(fakeCmd)
        Device.waitUntil(10_000) { lastRecentsEvent()?.contains("недавние открыл ребёнок") == true }
        return reaction
    }

    @Test
    fun exactCardIsSwipedAway() {
        // Подпись как у HyperOS: «название,состояние» (FB-19, журнал Xiaomi 06.12.2026)
        useFakeRecents("$label,Unpinned", "Other,Unpinned")
        val reaction = blockPressHomeThenOpenRecents()
        val result = lastRecentsEvent()
        val removed = synchronized(FakeRecentsActivity.removed) { FakeRecentsActivity.removed.toList() }
        Device.metric("FB-19 кнопка: ${reaction} мс; недавние открыл ребёнок: $result; смахнуты: $removed")
        assertTrue("«На рабочий стол» сработала не сразу: $reaction мс", reaction < 1_500)
        assertTrue("карточка не убрана: $result", result?.contains("карточка убрана") == true)
        assertEquals("смахнута не та карточка", listOf("$label,Unpinned"), removed)
    }

    @Test
    fun twoCardsWithTheSameNameAreLeftAlone() {
        useFakeRecents(label, label)
        blockPressHomeThenOpenRecents()
        val result = lastRecentsEvent()
        val removed = synchronized(FakeRecentsActivity.removed) { FakeRecentsActivity.removed.toList() }
        Device.metric("FB-17 две карточки с одним названием: $result; смахнуты: $removed")
        assertTrue("нет записи о сомнении: $result", result?.contains("не смахиваю") == true)
        assertEquals("при сомнении смахнута карточка", emptyList<String>(), removed)
    }

    /** Данные о настоящем лаунчере эмулятора: что видит UiAutomator в недавних (для подгонки, без проверки). */
    @Test
    fun realLauncherRecentsProbe() {
        Device.launchApp(contacts)
        Thread.sleep(2_000)
        Device.ui.pressHome()
        Thread.sleep(1_000)
        Device.ui.pressRecentApps()
        Thread.sleep(3_000)
        val descs = Device.ui.findObjects(By.descContains("")).mapNotNull { o ->
            runCatching { "${o.className?.substringAfterLast('.')} d:${o.contentDescription} ${o.visibleBounds.width()}x${o.visibleBounds.height()}" }.getOrNull()
        }.take(30)
        val texts = Device.ui.findObjects(By.textContains("")).mapNotNull { o -> runCatching { o.text }.getOrNull() }.take(30)
        Device.metric("Недавние Pixel Launcher (UiAutomator): описания=$descs; надписи=$texts")
        Device.ui.pressHome()
    }
}
