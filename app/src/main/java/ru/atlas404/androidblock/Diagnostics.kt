package ru.atlas404.androidblock

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.atlas404.androidblock.data.EventType

/**
 * Фидбек-раунд 1: на HyperOS кнопка ✕ в недавних и перезагрузка останавливают контроль.
 * Журнал записывает, что происходит на самом деле, — чтобы чинить по данным, а не по догадкам.
 */
object Diagnostics {
    private val io = CoroutineScope(Dispatchers.IO)

    fun log(type: String, details: String = "") {
        io.launch { runCatching { Graph.events.add(type, details) } }
    }

    /** Почему программа была остановлена в прошлый раз (Android 11+ хранит причину). */
    fun onProcessStart(context: Context) {
        val uptimeSec = SystemClock.elapsedRealtime() / 1000
        val last = if (Build.VERSION.SDK_INT >= 30) {
            runCatching {
                val am = context.getSystemService(ActivityManager::class.java)
                am.getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull()?.let { e ->
                    "прошлое завершение: ${reason(e.reason)} (${e.reason}), ${e.description ?: ""}, " +
                        java.text.SimpleDateFormat("dd.MM HH:mm:ss", java.util.Locale.ROOT).format(java.util.Date(e.timestamp))
                }
            }.getOrNull() ?: "прошлое завершение: нет данных"
        } else {
            "Android < 11"
        }
        log(EventType.PROCESS_START, "телефон работает ${uptimeSec} с; $last")
    }

    private fun reason(r: Int): String = when (r) {
        ApplicationExitInfo.REASON_USER_REQUESTED -> "остановлено пользователем/системой (force stop)"
        ApplicationExitInfo.REASON_SIGNALED -> "убито сигналом"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "нехватка памяти"
        ApplicationExitInfo.REASON_OTHER -> "другое"
        ApplicationExitInfo.REASON_USER_STOPPED -> "пользователь выключен"
        ApplicationExitInfo.REASON_EXIT_SELF -> "сама завершилась"
        ApplicationExitInfo.REASON_CRASH -> "сбой"
        ApplicationExitInfo.REASON_ANR -> "зависание"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "изменение разрешений"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "умерла зависимость"
        else -> "код"
    }

    // ---------- Снимок экрана недавних (только при включённой записи) ----------

    @Volatile var recordUntil = 0L
    private var lastDumpAt = 0L
    private var lastDumpHash = 0

    fun recording() = SystemClock.elapsedRealtime() < recordUntil

    fun startRecording(minutes: Int = 15) {
        recordUntil = SystemClock.elapsedRealtime() + minutes * 60_000L
        log(EventType.SCREEN_DUMP, "запись экрана недавних включена на $minutes мин")
    }

    /** Кнопки и подписи активного окна (без текстов полей ввода) — до 60 строк, не чаще раза в 2 с. */
    fun dump(eventInfo: String, root: AccessibilityNodeInfo?) {
        if (!recording() || root == null) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastDumpAt < 2_000) return
        val lines = ArrayList<String>()
        fun walk(n: AccessibilityNodeInfo?, depth: Int) {
            if (n == null || lines.size >= 60 || depth > 25) return
            val id = n.viewIdResourceName?.substringAfter(":id/")
            val text = if (n.isEditable) null else n.text?.toString()?.take(30)
            val desc = n.contentDescription?.toString()?.take(30)
            if (id != null || text != null || desc != null || n.isClickable || n.isLongClickable) {
                val r = android.graphics.Rect().also(n::getBoundsInScreen)
                lines += "${"  ".repeat(depth.coerceAtMost(6))}${n.className?.toString()?.substringAfterLast('.')}" +
                    (id?.let { " #$it" } ?: "") + (text?.let { " «$it»" } ?: "") + (desc?.let { " [$it]" } ?: "") +
                    (if (n.isClickable) " click" else "") + (if (n.isLongClickable) " long" else "") + " ${r.toShortString()}"
            }
            for (i in 0 until n.childCount) walk(runCatching { n.getChild(i) }.getOrNull(), depth + 1)
        }
        walk(root, 0)
        val body = lines.joinToString("\n")
        val hash = (eventInfo + body).hashCode()
        if (hash == lastDumpHash) return
        lastDumpHash = hash
        lastDumpAt = now
        log(EventType.SCREEN_DUMP, "$eventInfo\n$body")
    }
}
