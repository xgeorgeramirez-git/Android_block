package ru.atlas404.androidblock.control

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import kotlinx.coroutines.delay
import ru.atlas404.androidblock.Diagnostics
import ru.atlas404.androidblock.Graph
import ru.atlas404.androidblock.data.EventType
import ru.atlas404.androidblock.domain.A11yList

/**
 * R15: с правами с компьютера (WRITE_SECURE_SETTINGS) программа сама включает свою службу контроля
 * и «перевключает» её, если служба числится включённой, но не подключена (после остановки/перезагрузки).
 * В режиме «Ограничения сняты» не вмешивается: родитель вправе выключить контроль.
 */
object A11yHealer {
    fun hasRights(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

    private fun names(context: Context): Pair<String, String> {
        val c = A11y.component(context)
        return c.flattenToString() to c.flattenToShortString()
    }

    /** Включить, если выключена. true — записали. */
    fun ensureEnabled(context: Context, reason: String): Boolean {
        if (!hasRights(context)) return false
        val cr = context.contentResolver
        val raw = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val (own, short) = names(context)
        val accessibilityOn = Settings.Secure.getInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
        if (A11yList.contains(raw, own, short) && accessibilityOn) return false
        return runCatching {
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, A11yList.withOwn(raw, own, short))
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        }.onSuccess { Diagnostics.log(EventType.HEAL, "контроль включён снова: $reason") }
            .onFailure { Diagnostics.log(EventType.HEAL, "не удалось включить: $it") }
            .isSuccess
    }

    /** Включена, но не подключена — выключить и включить, чтобы система подключила её заново. */
    suspend fun rebind(context: Context, reason: String) {
        if (!hasRights(context)) return
        val cr = context.contentResolver
        val (own, short) = names(context)
        runCatching {
            val raw = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, A11yList.withoutOwn(raw, own, short))
            delay(700)
            val raw2 = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, A11yList.withOwn(raw2, own, short))
            Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
        }.onSuccess { Diagnostics.log(EventType.HEAL, "контроль перевключён: $reason") }
            .onFailure { Diagnostics.log(EventType.HEAL, "не удалось перевключить: $it") }
    }

    /**
     * Проверка: включить при необходимости, подождать подключения, при «зависании» — перевключить.
     * Вызывается при запуске процесса, сторожем, постоянной службой и после отключения службы.
     */
    suspend fun heal(context: Context, reason: String) {
        if (!hasRights(context)) return
        Graph.init(context)
        if (!Graph.security.isSetUp()) return
        if (ParentModeRepo.isActive(context)) return
        if (ensureEnabled(context, reason)) {
            delay(5_000)
        } else {
            delay(8_000)
        }
        if (ParentModeRepo.isActive(context)) return
        if (A11y.isEnabled(context) && !BlockAccessibilityService.connected) rebind(context, "$reason; служба не подключилась")
    }
}
