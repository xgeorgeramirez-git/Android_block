package ru.atlas404.androidblock

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.Log

/** Отладочный журнал для S-сценариев (тег ABMETRIC). В релизной сборке молчит: имена пакетов и замеры не уходят в logcat. */
object DebugLog {
    @Volatile private var enabled = false

    fun init(context: Context) {
        enabled = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    fun i(message: String) {
        if (enabled) Log.i("ABMETRIC", message)
    }
}
