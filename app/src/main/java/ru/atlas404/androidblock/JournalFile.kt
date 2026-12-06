package ru.atlas404.androidblock

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.FileProvider
import ru.atlas404.androidblock.data.EventType
import ru.atlas404.androidblock.domain.JournalReset
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Журнал файлом (решение заказчицы 06.12.2026): весь журнал — в .txt, отправка через «Поделиться»
 * (Telegram, почта, «Файлы»). Интернет программе не нужен: файл передаёт другое приложение.
 * После установки новой версии старый журнал очищается сам.
 */
object JournalFile {
    private const val KEY_VERSION = "journal_version_code"

    fun versionCode(context: Context): Long {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        return if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
    }

    /** При первом запуске новой версии — очистить журнал и записать, какая версия стоит. */
    suspend fun resetOnNewVersion(context: Context) {
        val settings = Graph.db.settings()
        val stored = settings.get(KEY_VERSION)
        val current = versionCode(context)
        if (!JournalReset.needsClear(stored, current)) return
        Graph.events.clearAll()
        settings.put(ru.atlas404.androidblock.data.Setting(KEY_VERSION, current.toString()))
        Graph.events.add(EventType.PROCESS_START, "журнал очищен: установлена версия ${BuildConfigInfo.versionName(context)}")
    }

    /** Весь журнал в файл (старые сверху). */
    suspend fun write(context: Context): File {
        val entries = Graph.events.recent(100_000).reversed()
        val fmt = SimpleDateFormat("dd.MM HH:mm:ss", Locale.ROOT)
        val version = BuildConfigInfo.versionName(context)
        val dir = File(context.cacheDir, "journal").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val stamp = SimpleDateFormat("dd.MM-HH-mm", Locale.ROOT).format(Date())
        val file = File(dir, "Журнал-$version-$stamp.txt")
        file.bufferedWriter().use { w ->
            w.write("Родительский контроль $version; ${Build.MANUFACTURER} ${Build.MODEL}; Android ${Build.VERSION.RELEASE}\n")
            w.write("Записей: ${entries.size}\n\n")
            for (e in entries) {
                w.write("${fmt.format(Date(e.ts))} ${e.type} ${e.details}\n")
            }
        }
        return file
    }

    fun shareIntent(context: Context, file: File): Intent {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.journal", file)
        return Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, "Журнал «Родительского контроля»")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .also { it.clipData = android.content.ClipData.newRawUri(file.name, uri) }
    }
}
