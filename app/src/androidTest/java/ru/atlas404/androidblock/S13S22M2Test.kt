package ru.atlas404.androidblock

import android.content.Intent
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.atlas404.androidblock.control.BlockAccessibilityService
import ru.atlas404.androidblock.control.BlockOverlay
import ru.atlas404.androidblock.control.ControlEngine
import ru.atlas404.androidblock.control.EngineTestHook
import ru.atlas404.androidblock.control.Notifications
import ru.atlas404.androidblock.control.Plaques
import ru.atlas404.androidblock.domain.GroupKind
import ru.atlas404.androidblock.domain.Interval
import ru.atlas404.androidblock.domain.NightInterval
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * S13–S22 (веха M2): сценарии эталонов GOLDEN_M2 на эмуляторе. Учёт и «сейчас» подставляются крючками
 * отладочной сборки (EngineTestHook) — кроме S21, где проверяется настоящая «Статистика использования».
 */
@RunWith(AndroidJUnit4::class)
class S13S22M2Test {
    @get:Rule val diag = DiagnosticRule()

    private val app by lazy {
        Device.resolvePackage(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CONTACTS))
            ?: Device.resolvePackage(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALENDAR))
            ?: error("нет приложения для проверки")
    }
    private val dialer by lazy { Device.resolvePackage(Intent(Intent.ACTION_DIAL)) }
    private val zone = ZoneId.systemDefault()

    /** «Среда» эталонов — 2026-12-09. */
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    private fun group(kind: GroupKind): Long = runBlocking { Graph.groups.all().first { it.def.kind == kind }.def.id }

    private fun refresh() = runBlocking {
        ControlEngine.resetForTest()
        ControlEngine.recompute()
    }

    /**
     * Подставное «сейчас» на 2026-12-09: двигатель видит смену дня с настоящей даты и по R16 честно кладёт в копилку
     * остаток прошлого дня — копилку после этого выставляем ровно [piggy], иначе сценарий зависит от того,
     * успел ли тик двигателя записать настоящий день (CI 07.12: «45» → «75»).
     */
    private fun setup(now: Long, usageMin: Map<String, Double>, kind: GroupKind = GroupKind.GAMES, piggy: Int = 0) {
        runBlocking {
            Graph.m2.setChildName("Миша")
            Graph.rules.setGroup(app, "Контакты", group(kind), kind.name)
        }
        EngineTestHook.now = { now }
        EngineTestHook.usage = { usageMin.mapValues { (it.value * 60).toLong() } }
        refresh()
        runBlocking {
            Graph.db.openHelper.writableDatabase.execSQL("DELETE FROM piggy")
            if (piggy > 0) Graph.time.accruePiggy("2026-12-08", piggy, "тест")
        }
        refresh()
    }

    @Before
    fun setUp() {
        TestState.configured()
        ru.atlas404.androidblock.control.RecentsTestHook.resetHistory = true
        Device.wakeAndUnlock()
        Device.enableA11y(true)
        assertTrue("служба не подключилась", Device.waitUntil(15_000) { BlockAccessibilityService.connected })
    }

    @After
    fun tearDown() {
        EngineTestHook.now = null
        EngineTestHook.usage = null
        EngineTestHook.intervals = null
        EngineTestHook.foreground = null
        runBlocking { Graph.time.saveNight(emptyList()) } // запретные часы одного сценария не должны попасть в другой
        refresh()
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive && !BlockAccessibilityService.stopInProgress }
        if (BlockOverlay.visible) runCatching { Device.click("Понятно") }
        Device.waitUntil(6_000) { !BlockOverlay.visible }
        Device.ui.pressHome()
    }

    /** S13: «Моё время» без PIN — «Игры»: осталось 20 мин, потратил 40 мин из 1 ч, копилка 45, талисман 093; «Настройки (родитель)» → PIN. */
    @Test
    fun s13_myTime() {
        setup(at(2026, 12, 9, 16, 40), mapOf(app to 40.0), piggy = 45)
        Device.launchOwnApp()
        assertTrue("нет «Привет, Миша!»: ${Device.describeScreen()}", Device.waitText("Привет, Миша!", 15_000))
        Device.screenshot("s13-my-time")
        val s = ControlEngine.state.value
        val games = s.groups.first { it.today.group.kind == GroupKind.GAMES }.today
        assertEquals(40 * 60L, games.usedSec)
        assertEquals(60, games.givenMin)
        assertEquals(45, s.piggy)
        assertEquals("093", s.mascot)
        assertTrue("нет «20 мин»: ${Device.describeScreen()}", Device.waitText("20\u00A0мин", 5_000))
        // FB3-2: остаток подписан «осталось», под ним — сколько потрачено
        assertTrue("нет «потратил 40 мин из 1 ч»: ${Device.describeScreen()}", Device.waitText("потратил 40\u00A0мин из 1\u00A0ч", 5_000))
        assertTrue("нет подписи «осталось»: ${Device.describeScreen()}", Device.waitText("осталось", 5_000))
        // FB2-1: «Игры» — большой карточкой и только один раз; «Соцсети» — один раз в списке
        // (по меткам карточек: «Игры» есть ещё в «Моих правилах» ниже — это не повтор карточки)
        fun by(tag: String) = androidx.test.uiautomator.By.res(tag)
        assertEquals("нет большой карточки «Игры»", 1, Device.ui.findObjects(by("hero-GAMES")).size)
        assertEquals("«Игры» повторяются в списке", 0, Device.ui.findObjects(by("card-GAMES")).size)
        assertEquals("«Соцсети» не один раз в списке", 1, Device.ui.findObjects(by("card-SOCIAL")).size)
        Device.toParentPin()
        assertTrue("«Настройки (родитель)» не ведут к PIN: ${Device.describeScreen()}", Device.waitText("Введите PIN", 5_000))
    }

    /** Запретные часы как в базе заказчицы после 0.2.2: на каждый день 21:00–08:00 и 21:00–13:00 (запись напрямую, мимо слияния). */
    private fun customerNightRows() = runBlocking {
        Graph.time.saveNight(emptyList())
        val db = Graph.db.openHelper.writableDatabase
        for (d in 1..7) {
            db.execSQL("INSERT INTO night_interval (weekday, startMin, endMin) VALUES ($d, ${21 * 60}, ${8 * 60})")
            db.execSQL("INSERT INTO night_interval (weekday, startMin, endMin) VALUES ($d, ${21 * 60}, ${13 * 60})")
        }
    }

    /**
     * S13d (FB4-3, FB4-4): днём у карточек групп «дано …» и «потратил …» — отдельными строками; плитка «Нельзя» —
     * один слитый интервал «21:00–13:00» (в базе — двойной, как у заказчицы); плитки одной высоты.
     */
    @Test
    fun s13d_myTimeDayCardsAndTiles() {
        customerNightRows()
        setup(at(2026, 12, 9, 16, 40), mapOf(app to 40.0))
        Device.launchOwnApp()
        assertTrue("нет «Привет, Миша!»: ${Device.describeScreen()}", Device.waitText("Привет, Миша!", 15_000))
        fun exact(t: String) = Device.ui.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.text(t)), 5_000) == true
        assertTrue("«потратил» не отдельной строкой: ${Device.describeScreen()}", exact("потратил 0\u00A0мин"))
        assertEquals("«дано» и «потратил» в одной строке", 0, Device.ui.findObjects(androidx.test.uiautomator.By.textContains(" · потратил")).size)
        assertTrue("в плитке не один интервал 21:00–13:00: ${Device.describeScreen()}", exact("21:00–13:00"))
        assertTrue("нет подписи «Нельзя»", exact("Нельзя"))
        assertEquals("интервал повторяется", 0, Device.ui.findObjects(androidx.test.uiautomator.By.textContains("21:00–08:00")).size)
        assertEquals(listOf(ru.atlas404.androidblock.domain.NightInterval(3, 21 * 60, 13 * 60)), ControlEngine.state.value.night.filter { it.weekday == 3 })
        val night = Device.ui.findObject(androidx.test.uiautomator.By.res("tile-night"))
        val brk = Device.ui.findObject(androidx.test.uiautomator.By.res("tile-break"))
        assertTrue("нет плитки «Нельзя»", night != null)
        if (brk != null) assertEquals("плитки разной высоты", night!!.visibleBounds.height(), brk.visibleBounds.height())
        Device.screenshot("s13d-day-cards-tiles")
    }

    /**
     * S13c (FB4-2, макет 0.2.3 «ночь — вариант Б»): в запретные часы «Моё время» — одна фиолетовая карточка: «Запретные часы»,
     * «Сейчас нельзя», «Можно снова в 13:00», «Работают только звонки и сообщения»; карточек групп и плиток нет.
     */
    @Test
    fun s13c_myTimeNight() {
        customerNightRows()
        setup(at(2026, 12, 9, 23, 10), mapOf(app to 40.0))
        assertTrue("ночь не началась", ControlEngine.state.value.nightUntil != null)
        Device.launchOwnApp()
        assertTrue("нет «Привет, Миша!»: ${Device.describeScreen()}", Device.waitText("Привет, Миша!", 15_000))
        assertTrue("нет «Запретные часы»: ${Device.describeScreen()}", Device.waitText("Запретные часы", 5_000))
        assertTrue("нет «Сейчас нельзя»", Device.waitText("Сейчас нельзя", 3_000))
        assertTrue("нет «Можно снова в 13:00»: ${Device.describeScreen()}", Device.waitText("Можно снова в\u00A013:00", 3_000))
        assertTrue("нет «Работают только звонки и сообщения»", Device.waitText("Работают только звонки и сообщения", 3_000))
        Device.screenshot("s13c-night")
        fun by(tag: String) = androidx.test.uiautomator.By.res(tag)
        assertEquals("нет ночной карточки", 1, Device.ui.findObjects(by("hero-night")).size)
        for (tag in listOf("hero-GAMES", "card-SOCIAL", "card-STUDY", "tile-night", "tile-break")) {
            assertEquals("ночью видно «$tag»", 0, Device.ui.findObjects(by(tag)).size)
        }
        assertFalse("ночью видно «осталось»: ${Device.describeScreen()}", Device.waitText("осталось", 1_000))
    }

    /** FB3-2/FB3-3: время «Игр» вышло — «осталось 0 мин», «потратил 1 ч из 1 ч», на полоске «Время вышло». */
    @Test
    fun s13b_myTimeTimeUp() {
        setup(at(2026, 12, 9, 18, 20), mapOf(app to 60.0))
        Device.launchOwnApp()
        assertTrue("нет «Привет, Миша!»: ${Device.describeScreen()}", Device.waitText("Привет, Миша!", 15_000))
        assertTrue("нет «потратил 1 ч из 1 ч»: ${Device.describeScreen()}", Device.waitText("потратил 1\u00A0ч из 1\u00A0ч", 5_000))
        assertTrue("нет «Время вышло» на полоске: ${Device.describeScreen()}", Device.waitText("Время вышло", 5_000))
        Device.screenshot("s13b-time-up")
    }

    /** S14 (G1): время вышло → окно ≤ 1 с; «Попросить ещё» → PIN → +15 → приложение снова открыто; бонус в журнале. */
    @Test
    fun s14_timeUpAndAskMore() {
        setup(at(2026, 12, 9, 18, 20), mapOf(app to 60.0))
        val start = SystemClock.elapsedRealtime()
        Device.launchApp(app)
        val shown = Device.waitUntil(5_000) { BlockOverlay.visible }
        val ms = BlockAccessibilityService.lastBlockAt - start
        Device.metric("NFR-1 M2: окно «время вышло» за $ms мс")
        assertTrue("окно не появилось: ${Device.describeScreen()}", shown)
        assertTrue("нет причины: ${Device.describeScreen()}", Device.waitText("Игры: время на сегодня закончилось", 5_000))
        Device.screenshot("s14-time-up")
        assertTrue("блокировка дольше 2 с: $ms мс", ms in 0..2_000)
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive }
        Device.click("Попросить ещё")
        assertTrue("нет листа PIN: ${Device.describeScreen()}", Device.waitText("Позови родителя", 5_000))
        Device.click("+15 мин")
        TestState.PIN.forEach { Device.click(it.toString()) }
        Device.screenshot("s14-pin-sheet")
        Device.click("Добавить 15 мин в «Игры»")
        assertTrue("бонус не записан", Device.waitUntil(8_000) { runBlocking { Graph.events.recent(30).any { it.type == "BONUS" && it.details == "бонус +15, Игры" } } })
        assertTrue("окно не закрылось после +15", Device.waitUntil(8_000) { !BlockOverlay.visible })
        val games = ControlEngine.state.value.groups.first { it.today.group.kind == GroupKind.GAMES }.today
        assertEquals(75, games.givenMin)
        assertTrue("приложение не открылось снова: ${Device.describeScreen()}", Device.waitUntil(8_000) { Device.ui.currentPackageName == app })
    }

    /** S15 (G3, R8): пятница, «Соцсети» 0 → «сегодня нельзя»; звонилка не закрывается. */
    @Test
    fun s15_closedTodayAndProtected() {
        runBlocking { Graph.groups.save(group(GroupKind.SOCIAL), "Соцсети", listOf(45, 45, 45, 45, 0, 90, 90)) }
        setup(at(2026, 12, 11, 10, 0), emptyMap(), GroupKind.SOCIAL)
        Device.launchApp(app)
        assertTrue("окно не появилось", Device.waitUntil(5_000) { BlockOverlay.visible })
        assertTrue("нет «сегодня нельзя»: ${Device.describeScreen()}", Device.waitText("Соцсети: сегодня нельзя", 5_000))
        Device.screenshot("s15-closed-today")
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive }
        Device.click("Понятно")
        Device.waitUntil(6_000) { !BlockOverlay.visible }
        val d = dialer ?: return
        Device.launchApp(d)
        Thread.sleep(2_500)
        assertFalse("звонилка закрыта: ${Device.describeScreen()}", BlockOverlay.visible)
    }

    /** S16 (G9): запретные часы 21:00–07:00 → «Сейчас нельзя», копилка недоступна; PIN → снять на сегодня. */
    @Test
    fun s16_nightAndWaive() {
        runBlocking {
            Graph.time.saveNight((1..5).map { NightInterval(it, 21 * 60, 7 * 60) })
        }
        setup(at(2026, 12, 9, 21, 30), mapOf(app to 40.0), piggy = 45)
        Device.launchApp(app)
        assertTrue("окно не появилось", Device.waitUntil(5_000) { BlockOverlay.visible })
        assertTrue("нет «Сейчас нельзя»: ${Device.describeScreen()}", Device.waitText("Сейчас нельзя", 5_000))
        assertTrue("нет «Можно снова в 07:00»", Device.waitText("Можно снова в 07:00", 3_000))
        assertTrue("нет пояснения у копилки", Device.waitText("Из копилки можно взять с 07:00", 3_000))
        Device.screenshot("s16-night")
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive }
        Device.click("Пароль родителя")
        TestState.PIN.forEach { Device.click(it.toString()) }
        Device.click("Дальше")
        assertTrue("нет «не действуют»: ${Device.describeScreen()}", Device.waitText("Сегодня запретные часы не действуют", 8_000))
        Device.click("Сегодня запретные часы не действуют")
        assertTrue("снятие не записано", Device.waitUntil(8_000) { runBlocking { Graph.time.dayState("2026-12-09").nightWaived } })
        assertTrue("окно не закрылось", Device.waitUntil(8_000) { !BlockOverlay.visible })
        assertEquals(null, ControlEngine.state.value.nightUntil)
    }

    /** Сделать [pkg] свободным приложением вне групп (FB4-1). */
    private fun makeFree(pkg: String) = runBlocking { Graph.rules.setStatus(pkg, "Контакты", ru.atlas404.androidblock.data.AppStatus.FREE) }

    /**
     * S16b (FB4-1, G9, вариант Б): ночью закрыто всё со значком — свободное приложение вне групп тоже «Сейчас нельзя»;
     * звонилка и будильник открываются (R8). Ловит: ночь закрывает только группы; защищённое закрыто ночью.
     */
    @Test
    fun s16b_nightClosesFreeAppNotDialerOrAlarm() {
        runBlocking { Graph.time.saveNight((1..5).map { NightInterval(it, 21 * 60, 7 * 60) }) }
        setup(at(2026, 12, 9, 21, 30), emptyMap())
        makeFree(app)
        refresh()
        assertEquals("приложение не свободное", null, ControlEngine.state.value.pkgToGroup[app])
        Device.launchApp(app)
        assertTrue("ночью свободное не закрыто: ${Device.describeScreen()}", Device.waitUntil(5_000) { BlockOverlay.visible })
        assertTrue("нет «Сейчас нельзя»: ${Device.describeScreen()}", Device.waitText("Сейчас нельзя", 5_000))
        assertTrue("нет «Работают только звонки и сообщения»", Device.waitText("Работают только звонки и сообщения", 3_000))
        Device.screenshot("s16b-night-free")
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive }
        Device.click("Понятно")
        Device.waitUntil(6_000) { !BlockOverlay.visible }
        val protectedApps = listOfNotNull(
            dialer,
            Device.resolvePackage(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)),
        ).distinct()
        Device.metric("S16b: защищённые для проверки ночью — $protectedApps")
        for (p in protectedApps) {
            assertTrue("$p ночью закрыт двигателем", ControlEngine.verdict(p).allowed)
            Device.launchApp(p)
            Thread.sleep(2_500)
            assertFalse("$p ночью закрыт: ${Device.describeScreen()}", BlockOverlay.visible)
            Device.ui.pressHome()
        }
    }

    /** S16c (FB4-1, G9): свободное приложение на экране в 20:55 — «Через 5 минут начнутся запретные часы», в 20:59 — плашка. */
    @Test
    fun s16c_nightWarningForFreeApp() {
        runBlocking { Graph.time.saveNight((1..5).map { NightInterval(it, 21 * 60, 7 * 60) }) }
        EngineTestHook.foreground = { app }
        Notifications.lastWarning = null
        Plaques.lastShown = null
        setup(at(2026, 12, 9, 20, 55), emptyMap())
        makeFree(app)
        refresh()
        assertTrue("нет уведомления за 5 мин до ночи: ${Notifications.lastWarning}", Device.waitUntil(8_000) { Notifications.lastWarning == "Через 5 минут начнутся запретные часы" })
        EngineTestHook.now = { at(2026, 12, 9, 20, 59) + 15_000L }
        refresh()
        assertTrue("нет плашки за 1 мин до ночи: ${Plaques.lastShown}", Device.waitUntil(8_000) { Plaques.lastShown == "last:NIGHT" })
        Device.waitText("Через минуту запретные часы", 3_000)
        Thread.sleep(300)
        Device.screenshot("s16c-night-last-minute")
    }

    /** S16e (ревью FB4, I-3, AB-59): защищённое (звонилка), положенное родителем в группу, перед ночью не получает предупреждений. */
    @Test
    fun s16e_protectedInGroupNoNightWarning() {
        val d = dialer ?: return
        runBlocking {
            Graph.time.saveNight((1..5).map { NightInterval(it, 21 * 60, 7 * 60) })
            Graph.rules.setGroup(d, "Телефон", group(GroupKind.STUDY), "Учёба")
        }
        EngineTestHook.foreground = { d }
        Notifications.lastWarning = null
        setup(at(2026, 12, 9, 20, 55), emptyMap())
        runBlocking { Graph.rules.setGroup(d, "Телефон", group(GroupKind.STUDY), "Учёба") }
        refresh()
        assertTrue("звонилка не в группе", ControlEngine.state.value.pkgToGroup[d] != null)
        assertFalse("защищённое получило «через 5 минут»: ${Notifications.lastWarning}", Device.waitUntil(6_000) { Notifications.lastWarning != null })
        runBlocking { Graph.rules.setStatus(d, "Телефон", ru.atlas404.androidblock.data.AppStatus.FREE) }
    }

    /**
     * S16d (FB4-5, макет редактора 0.2.3): в базе — 21:00–08:00 и 21:00–13:00 (как у заказчицы); редактор показывает одно
     * время 21:00–13:00; «Будни: с» → лист → 22 → «Готово» → «Сохранить» → у будней ровно один интервал 22:00–13:00,
     * выходные не тронуты. Ловит: правка добавляет второй интервал вместо замены («старое и новое»).
     */
    @Test
    fun s16d_nightEditorReplaces() {
        customerNightRows()
        setup(at(2026, 12, 9, 16, 0), emptyMap())
        Device.launchOwnApp()
        Device.toParentPin()
        Device.enterPinUntilInside(TestState.PIN)
        Device.click("Правила")
        assertTrue("нет вкладки «Правила»: ${Device.describeScreen()}", Device.waitText("Перерыв на отдых", 8_000))
        Device.click("Запретные часы")
        assertTrue("нет редактора: ${Device.describeScreen()}", Device.waitText("Будни", 8_000))
        fun res(tag: String) = Device.ui.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.res(tag)), 5_000)
            ?: error("нет «$tag»: ${Device.describeScreen()}")
        fun textOf(tag: String) = res(tag).findObject(androidx.test.uiautomator.By.textContains(":"))?.text
        assertEquals("21:00", textOf("night-wd-start"))
        assertEquals("13:00", textOf("night-wd-end"))
        Device.screenshot("s16d-night-editor")
        res("night-wd-start").click()
        assertTrue("нет листа выбора: ${Device.describeScreen()}", Device.waitText("Будни: с какого часа", 5_000))
        res("picker-hour-22").click()
        assertEquals("22:00", res("picker-value").text)
        Thread.sleep(300)
        Device.screenshot("s16d-picker")
        res("picker-done").click()
        assertTrue("время не заменилось: ${Device.describeScreen()}", Device.waitUntil(5_000) { textOf("night-wd-start") == "22:00" })
        res("night-save").click()
        val expected = (1..5).map { NightInterval(it, 22 * 60, 13 * 60) } + (6..7).map { NightInterval(it, 21 * 60, 13 * 60) }
        assertTrue(
            "в базе не по одному интервалу: ${runBlocking { Graph.time.night() }}",
            Device.waitUntil(8_000) { runBlocking { Graph.db.openHelper.readableDatabase.query("SELECT COUNT(*) FROM night_interval").use { c -> c.moveToFirst(); c.getInt(0) } } == 7 },
        )
        assertEquals(expected, runBlocking { Graph.time.night() })
        res("night-days").click()
        assertTrue("нет «Разное время по дням»: ${Device.describeScreen()}", Device.waitText("Нажмите на день", 5_000))
        Device.screenshot("s16d-days")
    }

    /** S17 (G10): 45 мин игры подряд → перерыв с таймером. */
    @Test
    fun s17_break() {
        val t0 = at(2026, 12, 9, 16, 0)
        EngineTestHook.intervals = { listOf(Interval(app, t0, t0 + 45 * 60_000L)) }
        setup(at(2026, 12, 9, 16, 50), mapOf(app to 45.0))
        assertTrue("перерыв не начался: ${ControlEngine.state.value.breakUntilMs}", ControlEngine.state.value.breakUntilMs == at(2026, 12, 9, 17, 0))
        Device.launchApp(app)
        assertTrue("окно не появилось", Device.waitUntil(5_000) { BlockOverlay.visible })
        assertTrue("нет «Перерыв на отдых»: ${Device.describeScreen()}", Device.waitText("Перерыв на отдых", 5_000))
        assertTrue("нет «Можно снова в 17:00»", Device.waitText("Можно снова в 17:00", 3_000))
        Device.screenshot("s17-break")
        Device.waitUntil(30_000) { !BlockAccessibilityService.cleanupActive }
        Device.click("Понятно")
        Device.waitUntil(6_000) { !BlockOverlay.visible }

        EngineTestHook.intervals = null
    }

    /** FB3-1 (09.12.2026): «Сообщения ребёнку» в этой программе нет — до версии из двух приложений (ТЗ FR-17). */
    @Test
    fun s17b_noMessageToChild() {
        setup(at(2026, 12, 9, 10, 0), emptyMap())
        Device.launchOwnApp()
        Device.toParentPin()
        Device.enterPinUntilInside(TestState.PIN)
        Device.click("Правила")
        assertTrue("нет вкладки «Правила»: ${Device.describeScreen()}", Device.waitText("Перерыв на отдых", 8_000))
        assertFalse("«Сообщение ребёнку» всё ещё есть: ${Device.describeScreen()}", Device.waitText("Сообщение ребёнку", 1_500))
    }

    /** S18 (G8): в копилке 45 → взять 30 в «Игры» → дано 90, в копилке 15. */
    @Test
    fun s18_piggyTake() {
        setup(at(2026, 12, 9, 15, 0), mapOf(app to 35.0), piggy = 45)
        Device.launchOwnApp()
        assertTrue(Device.waitText("Привет, Миша!", 15_000))
        Device.click("Взять из копилки")
        assertTrue("нет листа копилки: ${Device.describeScreen()}", Device.waitText("Сколько взять", 5_000))
        Device.click("30 мин")
        assertTrue("нет подтверждения", Device.waitText("Взять 30 мин в «Игры»?", 5_000))
        Device.screenshot("s18-piggy")
        Device.click("Взять")
        assertTrue("копилка не потрачена", Device.waitUntil(8_000) { ControlEngine.state.value.piggy == 15 })
        val games = ControlEngine.state.value.groups.first { it.today.group.kind == GroupKind.GAMES }.today
        assertEquals(90, games.givenMin)
    }

    /** S19 (С3): родитель меняет лимиты группы — «Одинаково на все дни» → сохранено. */
    @Test
    fun s19_parentEditsGroup() {
        setup(at(2026, 12, 9, 10, 0), emptyMap())
        Device.launchOwnApp()
        Device.toParentPin()
        Device.enterPinUntilInside(TestState.PIN)
        Device.click("Группы")
        assertTrue("нет вкладки «Группы»: ${Device.describeScreen()}", Device.waitText("Добавить сегодня", 8_000))
        Device.click("Игры")
        assertTrue("нет редактора: ${Device.describeScreen()}", Device.waitText("Одинаково на все дни", 8_000))
        Device.click("Одинаково на все дни")
        Device.screenshot("s19-group")
        Device.scrollToExact("Сохранить")
        Device.click("Сохранить")
        assertTrue("лимиты не сохранены", Device.waitUntil(8_000) { runBlocking { Graph.groups.all().first { it.def.kind == GroupKind.GAMES }.limits == List(7) { 60 } } })
    }

    /** S21: настоящая «Статистика использования» — приложение на экране 70 с → ≥ 1 мин; экран погашен → не растёт. */
    @Test
    fun s21_realUsage() {
        Device.shell("appops set ${Device.context.packageName} GET_USAGE_STATS allow")
        Device.enableA11y(false)
        runBlocking { Graph.rules.setGroup(app, "Контакты", group(GroupKind.GAMES), "Игры") }
        refresh()
        fun used() = runBlocking { ControlEngine.recompute(); ControlEngine.state.value.groups.first { it.today.group.kind == GroupKind.GAMES }.today.usedSec }
        // Предусловие: приложение действительно на экране (после «Остановить» в прошлых сценариях не сразу открывается)
        assertTrue("приложение не открылось: ${Device.describeScreen()}; ${Device.packageState(app)}", Device.launchAppAndWait(app))
        val before = used()
        Thread.sleep(70_000)
        val after = used()
        Device.metric("S21: учёт ${before} → ${after} с; доступ=${ControlEngine.state.value.accountingOn}; на экране=${Device.ui.currentPackageName}")
        if (after - before < 60) {
            // Диагностика: что система записала за последние 3 минуты (запуски, экран, блокировка экрана)
            val usm = Device.context.getSystemService(android.app.usage.UsageStatsManager::class.java)
            val now = System.currentTimeMillis()
            val ev = usm.queryEvents(now - 180_000, now + 1_000)
            val e = android.app.usage.UsageEvents.Event()
            val lines = ArrayList<String>()
            while (ev.hasNextEvent() && ev.getNextEvent(e)) {
                if (e.eventType in setOf(1, 2, 23, 15, 16, 17, 18, 26, 27)) lines += "${(e.timeStamp - now) / 1000}с:${e.eventType}:${e.packageName.substringAfterLast('.')}"
            }
            val src = ru.atlas404.androidblock.control.UsageSource(Device.context)
            Device.metric("S21 диагностика: экран=${src.screenOn()}; события=${lines.takeLast(40)}")
        }
        assertTrue("учёт не вырос на минуту: $before → $after", after - before >= 60)
        Device.shell("input keyevent KEYCODE_SLEEP")
        Thread.sleep(60_000)
        Device.wakeAndUnlock()
        Device.ui.pressHome()
        val asleep = used()
        Device.metric("S21: после погашенного экрана $after → $asleep с")
        assertTrue("время шло при погашенном экране: $after → $asleep", asleep - after < 20)
    }

    /** S22 (FR-14, решение 1): 5 мин → уведомление; < 1 мин → плашка; +15 → «Добавлено»; снова 5 мин → снова уведомление. */
    @Test
    fun s22_warnings() {
        EngineTestHook.foreground = { app }
        Notifications.lastWarning = null
        setup(at(2026, 12, 9, 18, 15), mapOf(app to 55.0))
        assertTrue("нет уведомления за 5 мин", Device.waitUntil(8_000) { Notifications.lastWarning == "Игры: через 5 минут время закончится" })
        Notifications.lastWarning = null
        EngineTestHook.usage = { mapOf(app to 59 * 60L + 15) }
        ControlEngine.poke()
        assertTrue("нет плашки за 1 мин", Device.waitUntil(8_000) { Plaques.lastShown == "last:LIMIT" })
        Device.waitText("осталась 1 минута", 3_000)
        Thread.sleep(300)
        Device.screenshot("s22-last-minute")
        runBlocking { ControlEngine.addBonus(group(GroupKind.GAMES), 15) }
        assertTrue("нет «Добавлено 15 минут»", Device.waitUntil(8_000) { Plaques.lastShown == "Добавлено 15 минут" })
        EngineTestHook.usage = { mapOf(app to 70 * 60L) }
        ControlEngine.poke()
        assertTrue("после бонуса предупреждение не пришло снова", Device.waitUntil(8_000) { Notifications.lastWarning == "Игры: через 5 минут время закончится" })
    }
}
