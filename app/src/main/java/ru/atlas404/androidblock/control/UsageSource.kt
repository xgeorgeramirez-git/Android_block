package ru.atlas404.androidblock.control

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.Process
import ru.atlas404.androidblock.domain.RawEvent
import ru.atlas404.androidblock.domain.UsageEventType

/**
 * Источник учёта (R1): события «Статистики использования» Android — приложение вышло на экран / ушло,
 * экран включён / погашен, блокировка, выключение. Свёртка в минуты — domain/UsageFold.
 */
class UsageSource(private val context: Context) {
    private val usm = context.getSystemService(UsageStatsManager::class.java)

    /** Разрешение «Статистика использования» выдано. */
    fun hasAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        val mode = if (Build.VERSION.SDK_INT >= 29) {
            ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        } else {
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        }
        // Часть прошивок хранит выдачу как «по умолчанию» + само разрешение (FB2-2)
        return mode == AppOpsManager.MODE_ALLOWED ||
            (mode == AppOpsManager.MODE_DEFAULT &&
                context.checkSelfPermission(android.Manifest.permission.PACKAGE_USAGE_STATS) == android.content.pm.PackageManager.PERMISSION_GRANTED)
    }

    /** События с [fromMs] (настенные часы) до [toMs], в порядке системы; только нужные свёртке типы. */
    fun events(fromMs: Long, toMs: Long): List<RawEvent> {
        val out = ArrayList<RawEvent>()
        val list = runCatching { usm.queryEvents(fromMs, toMs) }.getOrNull() ?: return out
        val e = UsageEvents.Event()
        while (list.hasNextEvent()) {
            if (!list.getNextEvent(e)) break
            val t = e.eventType
            if (t in KEEP) out += RawEvent(e.timeStamp, t, e.packageName)
        }
        return out
    }

    /** Экран включён и телефон разблокирован — время идёт (R1). */
    fun screenOn(): Boolean {
        val power = context.getSystemService(PowerManager::class.java)
        val keyguard = context.getSystemService(KeyguardManager::class.java)
        return power.isInteractive && !(keyguard?.isKeyguardLocked ?: false)
    }

    private companion object {
        val KEEP = setOf(
            UsageEventType.RESUMED, UsageEventType.PAUSED, UsageEventType.STOPPED,
            UsageEventType.SCREEN_ON, UsageEventType.SCREEN_OFF,
            UsageEventType.KEYGUARD_SHOWN, UsageEventType.KEYGUARD_HIDDEN,
            UsageEventType.SHUTDOWN, UsageEventType.STARTUP,
        )
    }
}
