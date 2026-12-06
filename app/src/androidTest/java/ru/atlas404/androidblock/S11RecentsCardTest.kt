package ru.atlas404.androidblock

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.atlas404.androidblock.control.BlockAccessibilityService
import ru.atlas404.androidblock.control.BlockOverlay
import ru.atlas404.androidblock.control.RecentsCleaner
import ru.atlas404.androidblock.control.RecentsTestHook
import ru.atlas404.androidblock.control.SystemPackages

/**
 * FB-17/FB-22: после блокировки программа смахивает карточку запрещённого в недавних — только с точным названием,
 * при сомнении ничего; «Понятно», нажатая сразу, уборку не обрывает. Экран недавних — как у Meizu (FakeRecentsActivity): Pixel Launcher эмулятора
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
        if (BlockOverlay.visible) runCatching { Device.click("Понятно") }
        // «Понятно» закрывает окно после уборки (≤ 3 с) — следующий сценарий не должен застать «Закрываю…»
        Device.waitUntil(6_000) { !BlockOverlay.visible }
        FakeRecentsActivity.current?.finish()
        Device.waitUntil(5_000) { FakeRecentsActivity.current == null }
        Device.ui.pressHome()
    }

    /**
     * FB-22: ребёнок открыл запрещённое и СРАЗУ нажал «Понятно», пока программа убирает карточку из недавних
     * (экран как у Meizu/HyperOS открывает тест под окном блокировки). Текст и кнопка сразу сменяются на
     * «Закрываю приложение…», окно ждёт конца уборки (не дольше 3 с) и закрывается — карточка убрана.
     * Возвращает (мс до «Закрываю…», мс до закрытия окна).
     */
    private fun blockAndPressOkAtOnce(): Pair<Long, Long> {
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive && !BlockAccessibilityService.stopInProgress }
        RecentsTestHook.resetHistory = true
        TestState.block(contacts)
        Thread.sleep(500)
        Device.launchApp(contacts)
        assertTrue("окно блокировки не появилось: ${Device.describeScreen()}", Device.waitUntil(8_000) { BlockOverlay.visible })
        // Недавние — когда программа их «открыла» (как на телефоне): раньше их закрыл бы «Домой» блокировки (CI 9114789)
        assertTrue("уборка недавних не началась", Device.waitUntil(8_000) { RecentsCleaner.inProgress })
        Device.shell(fakeCmd)
        BlockOverlay.closingShown = false
        // Касание в те доли секунды, когда программа смахивает карточку, проходит сквозь окно (жест иначе попал бы
        // в окно, CI 4dd81f9) — ребёнок нажмёт ещё раз; робот тоже, до трёх раз. Секундомер — от последнего касания
        var t0 = 0L
        var toClosing = Long.MAX_VALUE
        for (attempt in 1..3) {
            val ok = Device.ui.wait(Until.findObject(By.text("Понятно")), 5_000) ?: break
            t0 = android.os.SystemClock.uptimeMillis()
            runCatching { ok.click() }
            if (Device.waitUntil(800) { BlockOverlay.closingShown }) {
                toClosing = android.os.SystemClock.uptimeMillis() - t0
                Device.metric("FB-22: «Понятно» сработала с касания $attempt")
                break
            }
        }
        assertTrue("«Понятно» не сработала с трёх касаний: ${Device.describeScreen()}", BlockOverlay.closingShown)
        if (BlockOverlay.visible) {
            assertTrue(
                "нет надписи «Закрываю приложение…»: ${Device.describeScreen()}",
                Device.waitUntil(1_000) { Device.ui.hasObject(By.text("Закрываю приложение…")) || !BlockOverlay.visible },
            )
            if (BlockOverlay.visible) Device.screenshot("s11-closing")
            assertTrue("кнопка «Понятно» осталась после нажатия", !Device.ui.hasObject(By.text("Понятно")) || !BlockOverlay.visible)
        }
        Device.waitUntil(6_000) { !BlockOverlay.visible }
        val toClosed = android.os.SystemClock.uptimeMillis() - t0
        Device.waitUntil(10_000) { lastRecentsEvent() != null }
        return toClosing to toClosed
    }

    @Test
    fun exactCardIsSwipedAway() {
        // Подпись как у HyperOS: «название,состояние» (FB-19, журнал Xiaomi 06.12.2026)
        useFakeRecents("$label,Unpinned", "Other,Unpinned")
        val (toClosing, toClosed) = blockAndPressOkAtOnce()
        val result = lastRecentsEvent()
        val removed = synchronized(FakeRecentsActivity.removed) { FakeRecentsActivity.removed.toList() }
        Device.metric("FB-22 «Понятно»: «Закрываю…» через $toClosing мс, окно закрыто через $toClosed мс; уборка: $result; смахнуты: $removed")
        assertTrue("«Понятно» сработала не сразу: $toClosing мс", toClosing < 1_000)
        assertTrue("окно после «Понятно» висело $toClosed мс", toClosed < 4_500)
        assertTrue("карточка не убрана: $result", result?.contains("карточка убрана") == true)
        assertEquals("смахнута не та карточка", listOf("$label,Unpinned"), removed)
        assertTrue("после закрытия окна не рабочий стол: ${Device.describeScreen()}", Device.waitUntil(5_000) { Device.ui.currentPackageName != Device.context.packageName })
    }

    @Test
    fun twoCardsWithTheSameNameAreLeftAlone() {
        useFakeRecents(label, label)
        blockAndPressOkAtOnce()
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
