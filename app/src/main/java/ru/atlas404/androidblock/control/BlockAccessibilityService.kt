package ru.atlas404.androidblock.control

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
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
    private val loopGuard = BlockLoopGuard()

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
            scope.launch { kotlinx.coroutines.delay(QUIET_MS + 100); checkAllWindows() }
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
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> onForeground(event.packageName?.toString())
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> checkAllWindows()
        }
    }

    private fun onForeground(pkg: String?) {
        if (pkg == null || pkg == packageName) return
        val snap = snapshot()
        // Звонок или другое защищённое приложение вышло вперёд — окно блокировки не должно его закрывать
        if (overlay.isShown && pkg in snap.protected && pkg !in snap.launchers && pkg !in snap.imes && pkg != SYSTEM_UI) {
            overlay.hide()
            return
        }
        if (BlockDecision.decide(pkg, blocked, snap.protected) is Decision.Block) block(pkg)
    }

    /** Плавающие окна, разделённый экран, «картинка в картинке»: проверяем все окна приложений. */
    private fun checkAllWindows() {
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

    private fun block(pkg: String) {
        val now = SystemClock.elapsedRealtime()
        if (now < quietUntil) return
        if (!loopGuard.allow(now)) {
            if (overlay.isShown) {
                overlay.hide()
                scope.launch { Graph.events.add(EventType.BLOCK_LOOP, SystemPackages.label(this@BlockAccessibilityService, pkg)) }
            }
            return
        }
        performGlobalAction(GLOBAL_ACTION_HOME)
        overlay.show(SystemPackages.label(this, pkg))
        lastBlockAt = now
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
        private const val SYSTEM_UI = "com.android.systemui"
        private const val QUIET_MS = 2_500L

        /** Для S-сценариев: служба подключена в этом процессе. */
        @Volatile var connected = false
            private set

        @Volatile var lastBlockAt = 0L
            private set
    }
}
