package ru.atlas404.androidblock.control

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.atlas404.androidblock.Graph
import ru.atlas404.androidblock.data.EventType
import ru.atlas404.androidblock.domain.BlockDecision
import ru.atlas404.androidblock.domain.BlockLoopGuard
import ru.atlas404.androidblock.domain.ControlTransition
import ru.atlas404.androidblock.domain.Decision
import ru.atlas404.androidblock.domain.Transition

/**
 * Ядро контроля (FR-4): видит смену окна и закрывает запрещённое приложение.
 * Решение — чистая функция [BlockDecision]; здесь только события и окно.
 */
class BlockAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var overlay: BlockOverlay
    private lateinit var recents: RecentsCleaner
    /** Предохранитель — свой для каждого приложения: пауза одного не снимает запрет с остальных (ревью M1). */
    private val loopGuards = HashMap<String, BlockLoopGuard>()
    private fun guard(pkg: String) = loopGuards.getOrPut(pkg) { BlockLoopGuard() }

    @Volatile private var blocked: Set<String> = emptySet()
    private var snapshot = SystemPackages.Snapshot(emptySet(), emptySet(), emptySet())
    private var snapshotAt = 0L

    @Volatile private var setupDone = false

    /** После кнопки «Понятно» — короткая пауза, пока окна закрываются. */
    private var quietUntil = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        Graph.init(this)
        ForegroundLog.init(this)
        current = this
        overlay = BlockOverlay(
            this,
            onButton = {
                quietUntil = SystemClock.elapsedRealtime() + QUIET_MS
                // ребёнок мог успеть открыть запрещённое в паузе — перепроверить после неё
                scope.launch { delay(QUIET_MS + 100); checkAllWindows() }
            },
            onEnterPin = {
                quietUntil = SystemClock.elapsedRealtime() + QUIET_MS
                startActivity(
                    Intent(this, ru.atlas404.androidblock.MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra(ru.atlas404.androidblock.MainActivity.EXTRA_PARENT_UNLOCK, true),
                )
            },
            // FB-22: «Понятно» — окно уже показывает «Закрываю приложение…»; ждём конца уборки недавних
            // (не дольше CLOSING_MAX_MS), затем окно закрывается
            onClosing = { done -> finishAfterCleanup(done) },
            beforePin = { interruptCleanup() },
            limit = limitHandler,
        )
        plaques = Plaques(this)
        recents = RecentsCleaner(this, overlay)
        setupDone = runCatching { kotlinx.coroutines.runBlocking { Graph.security.isSetUp() } }.getOrDefault(false)
        scope.launch { Graph.security.observeSetUp().collect { setupDone = it } }
        refreshSnapshot(force = true)
        scope.launch {
            Graph.rules.observeBlocked().collect {
                blocked = it
                checkAllWindows()
            }
        }
        if (ControlTransition.of(Watchdog.previous(this), true) == Transition.TURNED_ON) {
            scope.launch { Graph.events.add(EventType.CONTROL_ON) }
        }
        Watchdog.rememberState(this, enabled = true)
        ControlService.start(this)
        connected = true
        connectedAt = System.currentTimeMillis()
        ru.atlas404.androidblock.Diagnostics.log(EventType.SERVICE_CONNECTED, "служба контроля подключена")
        startPolling()
        // M2: двигатель времени (лимиты, запретные часы, перерыв, предупреждения, сообщение)
        ControlEngine.start(this)
        ControlEngine.refreshSystem()
        scope.launch { ControlEngine.events.collect { onEngine(it) } }
    }

    private lateinit var plaques: Plaques

    /** События двигателя: закрыть приложение на экране, плашки FR-14, сообщение FR-17. */
    private fun onEngine(e: EngineEvent) {
        if (ParentModeRepo.isActive(this)) return
        when (e) {
            is EngineEvent.BlockNow -> {
                if (overlay.isShown || SystemClock.elapsedRealtime() < quietUntil) return
                if (activeAppPackage() != e.pkg) return
                val n = need(e.pkg)
                if (n !is Need.None) {
                    plaques.hidePlaque()
                    block(e.pkg, info = (n as? Need.Limit)?.info)
                }
            }
            is EngineEvent.LastMinute -> {
                if (overlay.isShown) return
                val gid = activeAppPackage()?.let { ControlEngine.state.value.pkgToGroup[it] }
                plaques.lastMinute(e.warning.kind, e.groupName, e.warning.secondsLeft, e.piggyHelps, gid)
            }
            // В самой программе «Добавлено» показывает её экран — плашка не нужна (ревью M2, п. 17)
            is EngineEvent.Added -> if (activeAppPackage() != packageName) plaques.added(e.text)
            is EngineEvent.Message -> {
                if (plaques.messageShown) return
                // Не поверх окна блокировки и уборки недавних: карточка перехватила бы жест (AB-31, ревью M2, п. 10)
                if (overlay.isShown || cleanupActive) return
                val active = activeAppPackage()
                // Родитель пишет сообщение в программе — показываем, когда он из неё уйдёт
                if (active == packageName) return
                if (active != null && active in snapshot().comms && hasActiveAppWindow(active)) return
                scope.launch { Graph.messages.markShown(e.message) }
                plaques.showMessage(e.message) { m -> scope.launch { Graph.messages.ack(m) } }
            }
        }
    }

    private sealed interface Need {
        data object None : Need
        data object Forbidden : Need
        data class Limit(val info: BlockInfo) : Need
    }

    /** Запрещено (R7, как в M1) или ограничение по времени (R2/R3/R17/R18) — вердикт двигателя (R-5). */
    private fun need(pkg: String): Need {
        if (BlockDecision.decide(pkg, blocked, snapshot().protected) is Decision.Block) return Need.Forbidden
        val v = ControlEngine.verdict(pkg)
        if (v.allowed) return Need.None
        if (v.main == ru.atlas404.androidblock.domain.Reason.FORBIDDEN) return Need.Forbidden
        return ControlEngine.blockInfo(pkg, v)?.let { Need.Limit(it) } ?: Need.None
    }

    /** Действия окна по времени (FR-15): PIN родителя, бонус, копилка, снять запрет, закончить перерыв. */
    private val limitHandler = object : LimitHandler {
        override suspend fun checkPin(pin: String) = Graph.security.checkPin(pin)
        override suspend fun addTime(info: BlockInfo, minutes: Int): Boolean =
            info.groupId?.let { ControlEngine.addBonus(it, minutes) } ?: false
        override suspend fun takePiggy(info: BlockInfo, minutes: Int): String? =
            info.groupId?.let { ControlEngine.takePiggy(it, minutes) } ?: "Нет такой группы"
        override suspend fun waiveNight() = ControlEngine.waiveNight()
        override suspend fun parentModeOn() = ParentModeRepo.start(this@BlockAccessibilityService, "окно блокировки: PIN родителя")
        override suspend fun endBreak() = ControlEngine.endBreak()
        override fun reopen(info: BlockInfo) {
            // Время добавлено / ограничение снято — приложение открывается снова, как с рабочего стола
            quietUntil = SystemClock.elapsedRealtime() + QUIET_MS
            runCatching {
                packageManager.getLaunchIntentForPackage(info.pkg)?.let {
                    startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }
        }
        override fun breakOver() = ControlEngine.poke()
    }

    /**
     * FB-2 (HyperOS): события смены окна могут приходить с задержкой — запрещённым приложением
     * успевали пользоваться. Пока экран включён, раз в 1,5 с сами смотрим, какое окно активно.
     */
    private fun startPolling() {
        scope.launch {
            val power = getSystemService(android.os.PowerManager::class.java)
            while (true) {
                delay(POLL_MS)
                if (!power.isInteractive || SystemClock.elapsedRealtime() < quietUntil) continue
                val pkg = activeAppPackage()
                heartbeat(pkg)
                pkg ?: continue
                // FB-21 (журнал Xiaomi 0.1.12): жест в недавних, которые открыл сам ребёнок, открыл чужое приложение
                // (Sota Connect) — недавние, которыми пользуется ребёнок, программа не трогает
                lastPollAt = System.currentTimeMillis()
                if (pkg == packageName) continue
                if (ParentModeRepo.isActive(this@BlockAccessibilityService)) {
                    if (overlay.isShown) overlay.hide()
                    continue
                }
                if (!overlay.isShown && checkGuard(pkg, null, settle = false)) continue
                if (!overlay.isShown) {
                    val n = need(pkg)
                    if (n !is Need.None) {
                        ru.atlas404.androidblock.DebugLog.i("опрос нашёл закрытое: $pkg $n")
                        block(pkg, info = (n as? Need.Limit)?.info)
                    }
                }
            }
        }
    }

    private var lastHeartbeatAt = 0L

    /** FB-13 (Meizu): раз в 2 минуты — «служба жива» и что на экране, чтобы по журналу видеть обрыв. */
    private fun heartbeat(activePkg: String?) {
        val now = SystemClock.elapsedRealtime()
        if (now - lastHeartbeatAt < 120_000) return
        lastHeartbeatAt = now
        val windowsCount = runCatching { windows.size }.getOrDefault(-1)
        ru.atlas404.androidblock.Diagnostics.log(
            EventType.HEARTBEAT,
            "служба жива; на экране: ${activePkg ?: "не видно"}; окон: $windowsCount; запрещённых: ${blocked.size}",
        )
    }

    private fun activeAppPackage(): String? {
        val list = runCatching { windows }.getOrNull() ?: return null
        val w = list.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && (it.isActive || it.isFocused) } ?: return null
        return runCatching { w.root?.packageName?.toString() }.getOrNull()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (ru.atlas404.androidblock.Diagnostics.recording() && event.packageName?.toString() != packageName) {
            val type = if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) "смена окна" else "окна"
            ru.atlas404.androidblock.Diagnostics.dump(
                "$type: ${event.packageName} / ${event.className}",
                runCatching { rootInActiveWindow }.getOrNull(),
            )
        }
        // FB2-7: какое приложение на экране — для учёта рабочих приложений, которых не видит статистика
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || event.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            ForegroundLog.observe(activeAppPackage())
        }
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                event.packageName?.toString()?.let { p -> event.className?.toString()?.let { lastClass[p] = it } }
                onForeground(event.packageName?.toString(), event.text?.firstOrNull()?.toString())
            }
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> checkAllWindows(fromWindowsChanged = true)
        }
    }

    private fun onForeground(pkg: String?, eventTitle: String? = null) {
        if (pkg == null || pkg == packageName) return
        // R14: ограничения сняты — ничего не закрываем
        if (ParentModeRepo.isActive(this)) {
            if (overlay.isShown) overlay.hide()
            return
        }
        if (checkGuard(pkg, eventTitle)) return
        val snap = snapshot()
        // Звонок или SMS вышли вперёд — окно блокировки не должно их закрывать (AB-11)
        // Только если у звонилки/SMS действительно активное окно на экране: системные службы связи
        // шлют события и без окна — иначе окно блокировки пропадало бы само (найдено S2)
        if (overlay.isShown && pkg in snap.comms && hasActiveAppWindow(pkg)) {
            ru.atlas404.androidblock.DebugLog.i("окно уступает связи: $pkg")
            ru.atlas404.androidblock.DebugLog.i("окно блокировки убрано: вперёд вышел $pkg")
            overlay.hide()
            if (::plaques.isInitialized) { plaques.hidePlaque(); plaques.hideMessage() }
            return
        }
        // Плашка за 1 минуту и сообщение тоже уступают звонку/SMS (R-16, AB-11, ревью M2, п. 1);
        // непрочитанное сообщение покажется снова позже
        if (pkg in snap.comms && hasActiveAppWindow(pkg) && ::plaques.isInitialized) {
            plaques.hidePlaque()
            plaques.hideMessage()
        }
        // Новый запуск блокируется всегда, даже в паузе после кнопки (ревью M1, N1)
        val decision = BlockDecision.decide(pkg, blocked, snap.protected)
        if (pkg in blocked) {
            ru.atlas404.androidblock.DebugLog.i(
                "событие $pkg: $decision, защищён=${pkg in snap.protected}, связь=${pkg in snap.comms}, окно=${overlay.isShown}, остановка=$stopTarget",
            )
        }
        val n = if (decision is Decision.Block) Need.Forbidden else need(pkg)
        if (n !is Need.None) block(pkg, newLaunch = true, info = (n as? Need.Limit)?.info)
    }

    /** Плавающие окна, разделённый экран, «картинка в картинке»: проверяем все окна приложений. */
    /**
     * R13: Настройки / «Безопасность» / установщик — по PIN, кроме разрешённых разделов.
     * true — экран закрыт окном «Нужен PIN родителя».
     */
    private var guardJob: Job? = null

    /** Последний класс окна по пакету (из TYPE_WINDOW_STATE_CHANGED) — для экрана разблокировки HyperOS. */
    private val lastClass = HashMap<String, String>()

    private fun screenFor(pkg: String, eventTitle: String?): ru.atlas404.androidblock.domain.ScreenInfo {
        val (winTitle, texts) = windowTextsFor(pkg)
        return ru.atlas404.androidblock.domain.ScreenInfo(pkg, winTitle ?: eventTitle, texts + listOfNotNull(eventTitle), lastClass[pkg])
    }

    /**
     * Событие смены окна приходит, когда на экране ещё заставка запуска («Application icon»), — раздела нет.
     * Решаем через [GUARD_SETTLE_MS], когда раздел открылся (AB-21). Опрос раз в 1,5 с решает сразу.
     */
    private fun checkGuard(pkg: String, eventTitle: String?, settle: Boolean = true): Boolean {
        val sg = ru.atlas404.androidblock.domain.SettingsGuard
        if (pkg !in sg.GUARDED_PACKAGES && pkg !in sg.INSTALLER_PACKAGES) return false
        if (stopping()) return false
        if (!setupDone) return false
        if (!settle) return evaluateGuard(pkg, eventTitle)
        guardJob?.cancel()
        guardJob = scope.launch {
            delay(GUARD_SETTLE_MS)
            // HyperOS открывает Настройки с анимацией дольше — пока на экране только заставка, ждём ещё (AB-21)
            var tries = 0
            while (tries < 3 && ru.atlas404.androidblock.domain.SettingsGuard.isSplashOnly(screenFor(pkg, null))) {
                delay(GUARD_SETTLE_MS)
                tries++
            }
            if (!ParentModeRepo.isActive(this@BlockAccessibilityService)) evaluateGuard(pkg, eventTitle)
        }
        return true
    }

    private fun evaluateGuard(pkg: String, eventTitle: String?): Boolean {
        if (stopping()) return false
        // Окна этого приложения уже нет (ушли на рабочий стол, Настройки закрыты) — закрывать нечего
        // (если список окон не прочитан — решаем как раньше, по надписям)
        val wins = runCatching { windows }.getOrNull()
        if (!wins.isNullOrEmpty() && !hasAppWindow(pkg)) return false
        // Заголовок — только из окна ЭТОГО пакета: в момент события активным может быть ещё рабочий стол
        // (S8 поймал «Home» вместо «Звук» — AB-20)
        val screen = screenFor(pkg, eventTitle)
        val title = screen.title
        val texts = screen.topTexts
        val d = ru.atlas404.androidblock.domain.SettingsGuard.decide(
            screen,
            setupDone = setupDone,
            parentModeActive = false,
        )
        if (d == ru.atlas404.androidblock.domain.GuardDecision.ALLOW) {
            // FB-18: для проверки на телефоне — окно «Защиты приложений» пропущено (не чаще раза в минуту)
            val now = SystemClock.elapsedRealtime()
            if (ru.atlas404.androidblock.domain.SettingsGuard.isAppLockOverlay(screen) && now - appLockLoggedAt > 60_000) {
                appLockLoggedAt = now
                scope.launch { Graph.events.add(EventType.SETTINGS_GUARD, "$pkg: окно «Защиты приложений» пропущено (${screen.className})") }
            }
            return false
        }
        ru.atlas404.androidblock.DebugLog.i("Настройки по PIN: $pkg «$title» $texts")
        if (!overlay.isShown) {
            scope.launch { Graph.events.add(EventType.SETTINGS_GUARD, "$pkg «${title ?: "?"}» ${screen.className ?: ""} ${texts.take(6)}") }
        }
        overlay.showGuard()
        if (pkg == SETTINGS_PKG) {
            resetSettings()
        } else {
            performGlobalAction(GLOBAL_ACTION_HOME)
            afterGuard(pkg)
        }
        return true
    }

    private var settingsResetAt = 0L
    private var appLockLoggedAt = 0L

    /**
     * FB-16: закрытый раздел не должен оставлять Настройки «свёрнутыми» на нём — иначе любое следующее
     * открытие Настроек возвращает в этот раздел и снова закрывается, разрешённые разделы недоступны.
     * Задача Настроек открывается заново с главного экрана (CLEAR_TASK), затем — рабочий стол.
     * Предохранитель: если сразу после сброса закрытым оказался и главный экран (прошивка назвала его
     * иначе), второй раз не сбрасываем — иначе цикл.
     */
    private fun resetSettings() {
        val now = SystemClock.elapsedRealtime()
        if (now - settingsResetAt < SETTINGS_RESET_LOOP_MS) {
            performGlobalAction(GLOBAL_ACTION_HOME)
            ru.atlas404.androidblock.Diagnostics.log(EventType.SETTINGS_GUARD, "главный экран Настроек тоже закрыт — сброс пропущен")
            return
        }
        settingsResetAt = now
        val ok = runCatching {
            startActivity(
                Intent(android.provider.Settings.ACTION_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
        }.isSuccess
        if (!ok) performGlobalAction(GLOBAL_ACTION_HOME)
        cleanupActive = true
        settingsResetJob = scope.launch {
            try {
                delay(SETTINGS_RESET_MS)
                performGlobalAction(GLOBAL_ACTION_HOME)
                ru.atlas404.androidblock.Diagnostics.log(
                    EventType.SETTINGS_GUARD,
                    if (ok) "Настройки возвращены на главный экран" else "Настройки не удалось вернуть на главный экран",
                )
                settingsResetDone = SystemClock.elapsedRealtime()
                scheduleCleanup(SETTINGS_PKG, fallback = false)
            } finally {
                if (cleanupJob?.isActive != true) cleanupActive = false
            }
        }
    }

    private var settingsResetJob: Job? = null

    /** FB-17: закрытые Настройки / «Безопасность» не висят в недавних. Только недавние, без «Остановить». */
    private fun afterGuard(pkg: String) = scheduleCleanup(pkg, fallback = false)

    /**
     * FB-17: после блокировки — убрать карточку запрещённого из недавних (на Meizu и в AOSP это
     * заодно завершает приложение). Не вышло или сомнение — запасной путь: «Остановить» в «О приложении».
     */
    private fun afterBlock(pkg: String) {
        if (stopping()) return
        scheduleCleanup(pkg, fallback = true)
    }

    private var cleanupJob: Job? = null
    private val pendingCleanups = LinkedHashMap<String, Boolean>()
    @Volatile private var cleaningPkg: String? = null

    /** Очередь уборки: по одному приложению за раз, второе заблокированное не теряется (ревью 0.1.10, M1). */
    private fun scheduleCleanup(pkg: String, fallback: Boolean) {
        // Повторное событие того же запуска, когда это приложение уже убирается, — второй раз в очередь не ставим
        // (CI 0.1.13: второй заход писал «пропущено — уже убирали» и держал окно «Закрываю…»)
        if (pkg == cleaningPkg) return
        pendingCleanups[pkg] = (pendingCleanups[pkg] ?: false) || fallback
        cleanupActive = true
        if (cleanupJob?.isActive == true) return
        cleanupJob = scope.launch {
            try {
                delay(CLEANUP_DELAY_MS)
                while (pendingCleanups.isNotEmpty()) {
                    val p = pendingCleanups.keys.first()
                    val withFallback = pendingCleanups.remove(p) == true
                    if (ParentModeRepo.isActive(this@BlockAccessibilityService)) {
                        pendingCleanups.clear()
                        break
                    }
                    cleaningPkg = p
                    val outcome = recents.clean(p, recentsLabels(p), recentsPackages())
                    cleaningPkg = null
                    val needFallback = outcome == RecentsCleaner.Outcome.NO_CARD || outcome == RecentsCleaner.Outcome.DOUBT ||
                        outcome == RecentsCleaner.Outcome.NOT_REMOVED
                    if (withFallback && needFallback) {
                        killInBackground(p)
                        forceStopViaSettings(p)
                        // «Остановить» водит по экранам — следующая уборка только после него
                        while (stopTarget != null) delay(250)
                    }
                }
            } finally {
                cleaningPkg = null
                cleanupActive = false
            }
        }
    }

    private var closingJob: Job? = null

    /**
     * FB-22: ребёнок нажал «Понятно». Окно показывает «Закрываю приложение…», пока программа убирает
     * карточку из недавних (в 0.1.12 мгновенная кнопка обрывала уборку — карточка оставалась).
     * Уборка кончилась — окно закрывается сразу; не кончилась за [CLOSING_MAX_MS] — бросается.
     */
    private fun finishAfterCleanup(done: () -> Unit) {
        if (closingJob?.isActive == true) return
        val t0 = SystemClock.elapsedRealtime()
        val busy = { cleanupActive || stopTarget != null }
        if (!busy()) {
            done()
            return
        }
        closingJob = scope.launch {
            while (busy() && SystemClock.elapsedRealtime() - t0 < CLOSING_MAX_MS) delay(100)
            val waited = SystemClock.elapsedRealtime() - t0
            if (busy()) {
                interruptCleanup("время ожидания вышло")
            } else {
                ru.atlas404.androidblock.Diagnostics.log(EventType.RECENTS, "«Понятно»: окно закрыто через $waited мс, уборка закончена")
            }
            done()
        }
    }

    /**
     * Бросить всё, что программа делала поверх экрана: уборку недавних, сброс Настроек, «Остановить».
     * Недавние, которые потом откроет сам ребёнок, программа не трогает (FB-21).
     */
    private fun interruptCleanup(why: String = "нажата «Ввести PIN»") {
        val left = listOfNotNull(cleaningPkg) + pendingCleanups.keys
        pendingCleanups.clear()
        if (cleanupJob?.isActive == true || settingsResetJob?.isActive == true) {
            ru.atlas404.androidblock.Diagnostics.log(EventType.RECENTS, "уборка прервана ($why): $left")
        }
        cleanupJob?.cancel()
        settingsResetJob?.cancel()
        cleaningPkg = null
        cleanupActive = false
        stopTarget?.let { p ->
            stopTarget = null
            stopInProgress = false
            ru.atlas404.androidblock.Diagnostics.log(EventType.FORCE_STOP, "$p: прервано ($why)")
        }
    }

    /** Названия приложения для поиска карточки; общие с другим приложением — не годятся (сомнение). */
    private suspend fun recentsLabels(pkg: String): Set<String> = kotlinx.coroutines.withContext(Dispatchers.Default) {
        val ctx = this@BlockAccessibilityService
        val pm = ctx.packageManager
        val activityLabel = runCatching {
            pm.getLaunchIntentForPackage(pkg)?.let { pm.resolveActivity(it, 0)?.loadLabel(pm)?.toString() }
        }.getOrNull()
        val own = setOfNotNull(SystemPackages.label(ctx, pkg), activityLabel)
        val apps = runCatching { SystemPackages.launchableApps(ctx) }.getOrDefault(emptyList()).map { it.packageName to it.label }
        ru.atlas404.androidblock.domain.RecentsCard.labelsFor(pkg, own, apps)
    }

    /** Недавние показывает рабочий стол (Launcher3, Meizu, HyperOS) или системный интерфейс. */
    private fun recentsPackages(): Set<String> = snapshot().launchers + "com.android.systemui" + RecentsTestHook.extraPackages

    /**
     * Заголовок окна приложения [pkg] и надписи верхней четверти этого окна (AB-20).
     * Сначала активное окно этого пакета (у Настроек HyperOS под разделом может лежать окно главного экрана),
     * затем любое его окно, затем rootInActiveWindow, если он этого пакета.
     */
    private fun windowTextsFor(pkg: String): Pair<String?, List<String>> {
        val list = runCatching { windows }.getOrNull().orEmpty()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .sortedByDescending { it.isActive || it.isFocused }
        for (w in list) {
            val root = runCatching { w.root }.getOrNull() ?: continue
            if (root.packageName?.toString() != pkg) continue
            return w.title?.toString()?.takeIf { it.isNotBlank() } to topTexts(root)
        }
        val active = runCatching { rootInActiveWindow }.getOrNull()
        if (active?.packageName?.toString() == pkg) return null to topTexts(active)
        return null to emptyList()
    }

    /** До 15 надписей в верхней четверти экрана (заголовок раздела Настроек где-то среди них). */
    private fun topTexts(root: AccessibilityNodeInfo): List<String> {
        val limit = resources.displayMetrics.heightPixels / 4
        val out = ArrayList<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        var seen = 0
        while (queue.isNotEmpty() && seen < 300 && out.size < 15) {
            val n = queue.removeFirst()
            seen++
            val r = android.graphics.Rect().also(n::getBoundsInScreen)
            val t = n.text?.toString()
            if (!t.isNullOrBlank() && !n.isEditable && r.top < limit && r.height() > 0) out += t
            for (i in 0 until n.childCount) runCatching { n.getChild(i) }.getOrNull()?.let(queue::add)
        }
        return out
    }

    private fun checkAllWindows(fromWindowsChanged: Boolean = false) {
        // После кнопки окна закрываются — их события в паузе не считаются новым запуском
        if (fromWindowsChanged && SystemClock.elapsedRealtime() < quietUntil) return
        if (ParentModeRepo.isActive(this)) return
        val list = runCatching { windows }.getOrNull() ?: return
        val snap = snapshot()
        for (w in list) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { w.root }.getOrNull() ?: continue
            val pkg = root.packageName?.toString() ?: continue
            val n = need(pkg)
            if (n is Need.None) continue
            if (w.isInPictureInPictureMode) {
                // «Домой» не закрывает PiP — закрываем само окно
                if (root.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS.id)) {
                    scope.launch { Graph.events.add(EventType.PIP_CLOSED, SystemPackages.label(this@BlockAccessibilityService, pkg)) }
                    continue
                }
            }
            block(pkg, info = (n as? Need.Limit)?.info)
            return
        }
    }

    private var stuckCheck: Job? = null

    /**
     * [newLaunch] — приложение заново вышло вперёд (TYPE_WINDOW_STATE_CHANGED). Новый запуск отменяет
     * прежнюю проверку застревания: иначе она увидит окно НОВОГО запуска и примет его за застрявшее,
     * и частые запуски снова включат паузу (найдено S2 rapidRelaunchesAreAllBlocked).
     */
    private fun block(pkg: String, newLaunch: Boolean = false, info: BlockInfo? = null) {
        val now = SystemClock.elapsedRealtime()
        ru.atlas404.androidblock.DebugLog.i("block $pkg newLaunch=$newLaunch пауза=${guard(pkg).isPaused(now)}")
        if (guard(pkg).isPaused(now)) {
            // Пауза только окна блокировки над застрявшим окном; новый запуск на весь экран всё равно уводим на рабочий стол
            if (newLaunch) performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }
        // FB-22 (CI 06.12): повторное событие того же запуска пришло, когда программа уже убирает карточку
        // в недавних под своим окном, — «Домой» закрыл бы недавние посреди уборки. Уборка сама кончает «Домой»
        if (overlay.isShown && RecentsCleaner.inProgress) {
            ru.atlas404.androidblock.DebugLog.i("block $pkg: идёт уборка недавних — «Домой» не нажимаю")
            return
        }
        performGlobalAction(GLOBAL_ACTION_HOME)
        if (info != null) overlay.showLimit(info) else overlay.show(SystemPackages.label(this, pkg))
        lastBlockAt = now
        ru.atlas404.androidblock.Diagnostics.log(EventType.BLOCK, "$pkg${if (newLaunch) "" else " (проверка экрана)"}${info?.let { " — ${it.kind}: ${it.title}" } ?: ""}")
        afterBlock(pkg)
        if (newLaunch) stuckCheck?.cancel()
        // Через 1,5 с окно приложения должно уйти; если осталось — это «застревание» (AB-10)
        if (stuckCheck?.isActive != true) {
            stuckCheck = scope.launch {
                delay(STUCK_CHECK_MS)
                if (!overlay.isShown || !hasAppWindow(pkg)) return@launch
                // FB-19: идёт уборка недавних — недавние уже закрыли приложение; «Назад»/«Домой» отсюда закрыли бы
                // их посреди уборки (карточка не смахнута, пошёл бы запасной путь). Уборка сама кончает «Домой»
                if (RecentsCleaner.inProgress) return@launch
                // Окно ещё в списке — медленная анимация или плавающее окно. «Назад» (закрывает плавающее
                // окно, если оно в фокусе — окно блокировки фокус не берёт), затем второй «Домой» и вторая проверка.
                performGlobalAction(GLOBAL_ACTION_BACK)
                delay(300)
                performGlobalAction(GLOBAL_ACTION_HOME)
                delay(STUCK_CHECK_MS)
                if (!overlay.isShown || !hasAppWindow(pkg)) return@launch
                ru.atlas404.androidblock.DebugLog.i("застревание: $pkg, окна=${windowsSummary()}")
                if (guard(pkg).recordStuck(SystemClock.elapsedRealtime())) {
                    overlay.hide()
                    Graph.events.add(EventType.BLOCK_LOOP, SystemPackages.label(this@BlockAccessibilityService, pkg))
                }
            }
        }
    }

    private fun windowsSummary(): String = runCatching {
        windows.joinToString { w -> "${w.type}:${runCatching { w.root?.packageName }.getOrNull()}:pip=${w.isInPictureInPictureMode}" }
    }.getOrDefault("?")

    /**
     * FB-7: запрещённое не должно работать в фоне. Через ~0,8 с после «Домой» просим систему завершить
     * его фоновые процессы. На Android 14+ система может просьбу проигнорировать — результат в журнал.
     */
    private fun killInBackground(pkg: String) {
        scope.launch {
            delay(800)
            val am = getSystemService(android.app.ActivityManager::class.java)
            runCatching { am.killBackgroundProcesses(pkg) }
        }
    }

    // ---------- FB-7: «Остановить» в сведениях о приложении ----------

    @Volatile private var stopTarget: String? = null
    private var stopStage = 0
    private var stopClickedBounds: android.graphics.Rect? = null
    private val lastStopAt = HashMap<String, Long>()

    /** Пока идёт автоматическая остановка — экран сведений о приложении не закрываем окном «Нужен PIN». */
    private fun stopping() = stopTarget != null

    private fun forceStopViaSettings(pkg: String) {
        if (!FORCE_STOP_ENABLED) return
        val now = SystemClock.elapsedRealtime()
        if (stopTarget != null) return
        if (lastStopAt[pkg]?.let { now - it < STOP_REPEAT_MS } == true) return
        lastStopAt[pkg] = now
        stopTarget = pkg
        stopInProgress = true
        stopStage = 1
        stopClickedBounds = null
        scope.launch {
            delay(600) // «Домой» и окно блокировки уже на экране
            val ok = runCatching {
                startActivity(
                    Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$pkg"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_HISTORY or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS),
                )
            }.isSuccess
            if (!ok) return@launch finishStop(pkg, "сведения о приложении не открылись")
            val deadline = SystemClock.elapsedRealtime() + STOP_TIMEOUT_MS
            while (stopTarget == pkg && SystemClock.elapsedRealtime() < deadline) {
                delay(250)
                stepStop(pkg)
            }
            if (stopTarget == pkg) {
                finishStop(pkg, if (stopStage >= 3) "остановлено" else "не нашёл кнопку (этап $stopStage) — ${settingsWindowsSummary()}")
            }
        }
    }

    private fun settingsRoots(): List<AccessibilityNodeInfo> =
        runCatching { windows }.getOrNull().orEmpty().mapNotNull { w -> runCatching { w.root }.getOrNull() }
            .filter { it.packageName?.toString() in ru.atlas404.androidblock.domain.ForceStopTexts.SETTINGS_PACKAGES }

    private fun stepStop(pkg: String) {
        if (stopStage >= 3) return
        val roots = settingsRoots()
        if (roots.isEmpty()) return
        val texts = ru.atlas404.androidblock.domain.ForceStopTexts
        if (stopStage == 1) {
            val btn = roots.firstNotNullOfOrNull { findNode(it) { n -> texts.isStop(n.text) || texts.isStop(n.contentDescription) } } ?: return
            val target = clickableOf(btn)
            if (target == null || !target.isEnabled) return finishStop(pkg, "уже остановлено")
            // Защита: в нажимаемом блоке не должно быть других надписей, кроме «Остановить» (значок+подпись — можно;
            // панель с «Удалить»/«Отключить» — нельзя)
            val foreign = subtreeTexts(target).filterNot { texts.isStop(it) }
            if (foreign.isNotEmpty()) {
                return finishStop(pkg, "рядом с «Остановить» другие кнопки $foreign — не нажимаю")
            }
            stopClickedBounds = android.graphics.Rect().also(target::getBoundsInScreen)
            target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            stopStage = 2
        } else {
            // Подтверждение: сначала стандартная кнопка диалога, затем по тексту (но не ту же кнопку, что нажали)
            val btn = roots.firstNotNullOfOrNull { r -> r.findAccessibilityNodeInfosByViewId("android:id/button1")?.firstOrNull() }
                ?: roots.firstNotNullOfOrNull { r ->
                    findNode(r) { n ->
                        texts.isConfirm(n.text) && android.graphics.Rect().also(n::getBoundsInScreen) != stopClickedBounds
                    }
                } ?: return
            clickableOf(btn)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            scope.launch {
                delay(300)
                finishStop(pkg, "остановлено")
            }
            stopStage = 3
        }
    }

    private fun finishStop(pkg: String, result: String) {
        if (stopTarget != pkg) return
        stopTarget = null
        stopInProgress = false
        performGlobalAction(GLOBAL_ACTION_HOME)
        ru.atlas404.androidblock.Diagnostics.log(EventType.FORCE_STOP, "$pkg: $result")
    }

    private fun findNode(root: AccessibilityNodeInfo, pred: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        var seen = 0
        while (queue.isNotEmpty() && seen < 400) {
            val n = queue.removeFirst()
            seen++
            if (pred(n)) return n
            for (i in 0 until n.childCount) runCatching { n.getChild(i) }.getOrNull()?.let(queue::add)
        }
        return null
    }

    private fun subtreeTexts(root: AccessibilityNodeInfo): List<String> {
        val out = ArrayList<String>()
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        var seen = 0
        while (queue.isNotEmpty() && seen < 50) {
            val n = queue.removeFirst()
            seen++
            n.text?.toString()?.takeIf { it.isNotBlank() }?.let(out::add)
            for (i in 0 until n.childCount) runCatching { n.getChild(i) }.getOrNull()?.let(queue::add)
        }
        return out
    }

    private fun clickableOf(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var n: AccessibilityNodeInfo? = node
        repeat(4) {
            if (n?.isClickable == true) return n
            n = n?.parent
        }
        return n
    }

    private fun settingsWindowsSummary(): String =
        settingsRoots().joinToString { r -> "${r.packageName}: " + (findNode(r) { it.isClickable && !it.text.isNullOrBlank() }?.text ?: "—") }

    /** -1 — система не сообщает (на новых Android чужие процессы не видны). */
    private fun runningPids(am: android.app.ActivityManager, pkg: String): Int =
        runCatching { am.runningAppProcesses?.count { p -> p.pkgList?.contains(pkg) == true } ?: -1 }.getOrDefault(-1)

    private fun hasActiveAppWindow(pkg: String): Boolean {
        val list = runCatching { windows }.getOrNull() ?: return false
        return list.any { w ->
            w.type == AccessibilityWindowInfo.TYPE_APPLICATION && (w.isActive || w.isFocused) &&
                runCatching { w.root?.packageName?.toString() }.getOrNull() == pkg
        }
    }

    private fun hasAppWindow(pkg: String): Boolean {
        val list = runCatching { windows }.getOrNull() ?: return false
        return list.any { w ->
            w.type == AccessibilityWindowInfo.TYPE_APPLICATION && runCatching { w.root?.packageName?.toString() }.getOrNull() == pkg
        }
    }

    private fun snapshot(): SystemPackages.Snapshot {
        refreshSnapshot(force = false)
        return snapshot
    }

    /** Лаунчер и клавиатуру могут сменить — набор пересчитывается раз в минуту. */
    private fun refreshSnapshot(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - snapshotAt < 60_000) return
        snapshot = SystemPackages.snapshot(this)
        snapshotAt = now
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        connected = false
        if (current === this) current = null
        ru.atlas404.androidblock.Diagnostics.log(EventType.SERVICE_UNBIND, "служба контроля отключена системой")
        if (::overlay.isInitialized) overlay.hide()
        if (::plaques.isInitialized) { plaques.hidePlaque(); plaques.hideMessage() }
        if (ControlTransition.of(Watchdog.previous(this), false) == Transition.TURNED_OFF) {
            // B-6: запись «контроль выключен» — сразу и с ожиданием (не дольше 1,5 с): процесс может умереть
            // сразу после отключения, и запись во «временной» корутине терялась
            kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                kotlinx.coroutines.withTimeoutOrNull(1_500) { runCatching { Graph.events.add(EventType.CONTROL_OFF) } }
            }
        }
        Watchdog.rememberState(this, enabled = false)
        Notifications.showControlOff(this)
        // R15: служба отключена (выключили в настройках или система) — включить обратно, если есть права
        val app = applicationContext
        CoroutineScope(Dispatchers.Default).launch {
            delay(3_000)
            A11yHealer.heal(app, "служба была отключена")
        }
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected = false
        if (current === this) current = null
        cleanupActive = false
        if (::overlay.isInitialized) overlay.destroy()
        if (::plaques.isInitialized) plaques.destroy()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile private var current: BlockAccessibilityService? = null

        /** Приложение с активным окном на экране (FB2-7) — двигатель сверяет журнал наблюдений на каждом тике. */
        fun foregroundNow(): String? = current?.activeAppPackage()

        private const val QUIET_MS = 2_500L
        private const val POLL_MS = 1_500L
        private const val GUARD_SETTLE_MS = 700L
        private const val STOP_TIMEOUT_MS = 10_000L
        private const val FORCE_STOP_ENABLED = true
        private const val STOP_REPEAT_MS = 30_000L
        private const val STUCK_CHECK_MS = 1_500L
        private const val CLEANUP_DELAY_MS = 500L
        /** FB-22: после «Понятно» окно ждёт конца уборки недавних не дольше 3 с. */
        private const val CLOSING_MAX_MS = 3_000L
        private const val SETTINGS_RESET_MS = 800L
        private const val SETTINGS_RESET_LOOP_MS = 2_000L
        private const val SETTINGS_PKG = "com.android.settings"

        /** Уборка недавних запланирована или идёт (FB-17); «Понятно» в это время ждёт её конца (FB-22). Для S-сценариев тоже. */
        @Volatile var cleanupActive = false
            private set

        /** Для S-сценариев: когда Настройки последний раз возвращены на главный экран (FB-16). */
        @Volatile var settingsResetDone = 0L
            private set

        /** Для S-сценариев: служба подключена в этом процессе. */
        @Volatile var connected = false
            private set

        @Volatile var lastBlockAt = 0L
            private set

        /** Для S-сценариев: идёт автоматическое «Остановить». */
        @Volatile var stopInProgress = false
            private set

        /** Для строки состояния в «Настройках»: когда служба подключилась и когда последний раз смотрела на экран. */
        @Volatile var connectedAt = 0L
            private set
        @Volatile var lastPollAt = 0L
            private set
    }
}
