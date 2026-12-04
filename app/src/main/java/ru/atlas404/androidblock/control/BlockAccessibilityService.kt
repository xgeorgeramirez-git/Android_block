package ru.atlas404.androidblock.control

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import ru.atlas404.androidblock.Graph
import ru.atlas404.androidblock.data.EventType
import ru.atlas404.androidblock.domain.BlockDecision
import ru.atlas404.androidblock.domain.Decision

/**
 * Ядро контроля (FR-4): видит смену окна и закрывает запрещённое приложение.
 * Решение — чистая функция [BlockDecision]; здесь только события и окно.
 */
class BlockAccessibilityService : AccessibilityService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var overlay: BlockOverlay

    @Volatile private var blocked: Set<String> = emptySet()
    private var protectedSet: Set<String> = emptySet()
    private var protectedAt = 0L

    override fun onServiceConnected() {
        super.onServiceConnected()
        Graph.init(this)
        overlay = BlockOverlay(this)
        refreshProtected(force = true)
        scope.launch {
            Graph.rules.observeBlocked().collect {
                blocked = it
                checkAllWindows()
            }
        }
        scope.launch { Graph.events.add(EventType.CONTROL_ON) }
        Watchdog.rememberState(this, enabled = true)
        ControlService.start(this)
        connected = true
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> handle(event.packageName?.toString())
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> checkAllWindows()
        }
    }

    /** Плавающие окна и разделённый экран: проверяем все окна приложений. */
    private fun checkAllWindows() {
        val list = runCatching { windows }.getOrNull() ?: return
        list.asSequence()
            .filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            .mapNotNull { w -> runCatching { w.root?.packageName?.toString() }.getOrNull() }
            .firstOrNull { BlockDecision.decide(it, blocked, protectedSet()) is Decision.Block }
            ?.let { handle(it) }
    }

    private fun handle(pkg: String?) {
        if (pkg == null || pkg == packageName) return
        when (val d = BlockDecision.decide(pkg, blocked, protectedSet())) {
            is Decision.Block -> {
                performGlobalAction(GLOBAL_ACTION_HOME)
                overlay.show(SystemPackages.label(this, d.packageName))
                lastBlockAt = SystemClock.elapsedRealtime()
            }
            Decision.Allow -> Unit
        }
    }

    private fun protectedSet(): Set<String> {
        refreshProtected(force = false)
        return protectedSet
    }

    /** Лаунчер и клавиатуру могут сменить — набор пересчитывается раз в минуту. */
    private fun refreshProtected(force: Boolean) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - protectedAt < 60_000) return
        protectedSet = runCatching { SystemPackages.protectedSet(this) }.getOrDefault(protectedSet)
        protectedAt = now
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        connected = false
        if (::overlay.isInitialized) overlay.hide()
        // Отдельная область: основная сейчас будет отменена
        CoroutineScope(Dispatchers.IO).launch { Graph.events.add(EventType.CONTROL_OFF) }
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
        /** Для S-сценариев: служба подключена в этом процессе. */
        @Volatile var connected = false
            private set

        @Volatile var lastBlockAt = 0L
            private set
    }
}
