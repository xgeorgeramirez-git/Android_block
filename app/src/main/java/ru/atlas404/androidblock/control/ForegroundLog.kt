package ru.atlas404.androidblock.control

import android.content.Context
import ru.atlas404.androidblock.domain.ForegroundTrack
import ru.atlas404.androidblock.domain.RawEvent
import java.io.File

/**
 * FB2-7: журнал «какое приложение на экране» по наблюдению службы спецвозможностей — для приложений
 * только из рабочего профиля, которых не видит статистика телефона. Файл (строки «время,тип,пакет»)
 * переживает перезапуск процесса; хранятся последние ~48 ч.
 */
object ForegroundLog {
    private const val FILE = "foreground.log"
    private const val KEEP_MS = 48 * 3_600_000L
    private const val MAX_BYTES = 256 * 1024L
    private val lock = Any()
    private val track = ForegroundTrack()
    @Volatile private var file: File? = null

    fun init(context: Context) {
        if (file == null) file = File(context.applicationContext.filesDir, FILE)
    }

    fun observe(pkg: String?, now: Long = System.currentTimeMillis()) {
        synchronized(lock) { track.observe(pkg, now)?.let { append(it) } }
    }

    fun screenOff(now: Long = System.currentTimeMillis()) {
        synchronized(lock) { append(track.screenOff(now)) }
    }

    /** События с [fromMs] по [toMs] включительно, по порядку записи. */
    fun events(fromMs: Long, toMs: Long): List<RawEvent> = synchronized(lock) {
        val f = file ?: return emptyList()
        if (!f.exists()) return emptyList()
        runCatching {
            f.readLines().mapNotNull { parse(it) }.filter { it.ts in fromMs..toMs }
        }.getOrDefault(emptyList())
    }

    private fun append(e: RawEvent) {
        val f = file ?: return
        runCatching {
            f.appendText("${e.ts},${e.type},${e.pkg ?: ""}\n")
            if (f.length() > MAX_BYTES) {
                val keepFrom = e.ts - KEEP_MS
                val kept = f.readLines().filter { (parse(it)?.ts ?: 0L) >= keepFrom }
                f.writeText(if (kept.isEmpty()) "" else kept.joinToString("\n", postfix = "\n"))
            }
        }
    }

    private fun parse(line: String): RawEvent? {
        val p = line.split(',', limit = 3)
        if (p.size < 3) return null
        val ts = p[0].toLongOrNull() ?: return null
        val type = p[1].toIntOrNull() ?: return null
        return RawEvent(ts, type, p[2].ifEmpty { null })
    }
}
