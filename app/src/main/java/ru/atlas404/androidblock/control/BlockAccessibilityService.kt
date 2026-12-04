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
    /** Предохранитель — свой для каждого приложения: пауза одного не снимает запрет с остальных (ревью M1). */
    private val loopGuards = HashMap<String, BlockLoopGuard>()
    private fun guard(pkg: String) = loopGuards.getOrPut(pkg) { BlockLoopGuard() }

    @Volatile private var blocked: Set<String> = emptySet()
    private var snapshot = SystemPackages.Snapshot(emptySet(), emptySet(), emptySet())
    private var snapshotAt = 0L

    /** После кнопки «На рабочий стол» — короткая пауза, пока окна закрываются. */
    private var quietUntil = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        Graph.init(this)
        overlay = BlockOverlay(this) {
            quietUntil = SystemClock.elapsedRealtime() + QUIET_MS
            // ребёнок мог успеть открыть запрещённое в паузе — перепроверить после неё
            scope.launch { delay(QUIET_MS + 100); checkAllWindows() }
        }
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
                val pkg = activeAppPackage() ?: continue
                lastPollAt = System.currentTimeMillis()
                if (pkg == packageName) continue
                if (BlockDecision.decide(pkg, blocked, snapshot().protected) is Decision.Block && !overlay.isShown) {
                    ru.atlas404.androidblock.DebugLog.i("опрос нашёл запрещённое: $pkg")
                    block(pkg)
                }
            }
        }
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
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> onForeground(event.packageName?.toString())
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> checkAllWindows(fromWindowsChanged = true)
        }
    }

    private fun onForeground(pkg: String?) {
        if (pkg == null || pkg == packageName) return
        val snap = snapshot()
        // Звонок или SMS вышли вперёд — окно блокировки не должно их закрывать (AB-11)
        // Только если у звонилки/SMS действительно активное окно на экране: системные службы связи
        // шлют события и без окна — иначе окно блокировки пропадало бы само (найдено S2)
        if (overlay.isShown && pkg in snap.comms && hasActiveAppWindow(pkg)) {
            ru.atlas404.androidblock.DebugLog.i("окно блокировки убрано: вперёд вышел $pkg")
            overlay.hide()
            return
        }
        // Новый запуск блокируется всегда, даже в паузе после кнопки (ревью M1, N1)
        if (BlockDecision.decide(pkg, blocked, snap.protected) is Decision.Block) block(pkg, newLaunch = true)
    }

    /** Плавающие окна, разделённый экран, «картинка в картинке»: проверяем все окна приложений. */
    private fun checkAllWindows(fromWindowsChanged: Boolean = false) {
        // После кнопки окна закрываются — их события в паузе не считаются новым запуском
        if (fromWindowsChanged && SystemClock.elapsedRealtime() < quietUntil) return
        val list = runCatching { windows }.getOrNull() ?: return
        val snap = snapshot()
        for (w in list) {
            if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = runCatching { w.root }.getOrNull() ?: continue
            val pkg = root.packageName?.toString() ?: continue
            if (BlockDecision.decide(pkg, blocked, snap.protected) !is Decision.Block) continue
            if (w.isInPictureInPictureMode) {
                // «Домой» не закрывает PiP — закрываем само окно
                if (root.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_DISMISS.id)) {
                    scope.launch { Graph.events.add(EventType.PIP_CLOSED, SystemPackages.label(this@BlockAccessibilityService, pkg)) }
                    continue
                }
            }
            block(pkg)
            return
        }
    }

    private var stuckCheck: Job? = null

    /**
     * [newLaunch] — приложение заново вышло вперёд (TYPE_WINDOW_STATE_CHANGED). Новый запуск отменяет
     * прежнюю проверку застревания: иначе она увидит окно НОВОГО запуска и примет его за застрявшее,
     * и частые запуски снова включат паузу (найдено S2 rapidRelaunchesAreAllBlocked).
     */
    private fun block(pkg: String, newLaunch: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (guard(pkg).isPaused(now)) {
            // Пауза только окна блокировки над застрявшим окном; новый запуск на весь экран всё равно уводим на рабочий стол
            if (newLaunch) performGlobalAction(GLOBAL_ACTION_HOME)
            return
        }
        performGlobalAction(GLOBAL_ACTION_HOME)
        overlay.show(SystemPackages.label(this, pkg))
        lastBlockAt = now
        if (newLaunch) stuckCheck?.cancel()
        // Через 1,5 с окно приложения должно уйти; если осталось — это «застревание» (AB-10)
        if (stuckCheck?.isActive != true) {
            stuckCheck = scope.launch {
                delay(STUCK_CHECK_MS)
                if (!overlay.isShown || !hasAppWindow(pkg)) return@launch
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
        ru.atlas404.androidblock.Diagnostics.log(EventType.SERVICE_UNBIND, "служба контроля отключена системой")
        if (::overlay.isInitialized) overlay.hide()
        if (ControlTransition.of(Watchdog.previous(this), false) == Transition.TURNED_OFF) {
            // Основная область сейчас будет отменена; запись короткая, процесс ещё жив
            CoroutineScope(Dispatchers.IO).launch { Graph.events.add(EventType.CONTROL_OFF) }
        }
        Watchdog.rememberState(this, enabled = false)
        Notifications.showControlOff(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected = false
        if (::overlay.isInitialized) overlay.hide()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val QUIET_MS = 2_500L
        private const val POLL_MS = 1_500L
        private const val STUCK_CHECK_MS = 1_500L

        /** Для S-сценариев: служба подключена в этом процессе. */
        @Volatile var connected = false
            private set

        @Volatile var lastBlockAt = 0L
            private set

        /** Для строки состояния в «Настройках»: когда служба подключилась и когда последний раз смотрела на экран. */
        @Volatile var connectedAt = 0L
            private set
        @Volatile var lastPollAt = 0L
            private set
    }
}
