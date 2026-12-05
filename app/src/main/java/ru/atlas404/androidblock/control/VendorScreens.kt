package ru.atlas404.androidblock.control

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import ru.atlas404.androidblock.Diagnostics
import ru.atlas404.androidblock.data.EventType

/**
 * FB-12/FB-13: экраны автозапуска и фона у прошивок. Для Meizu (Flyme) пути разные по версиям —
 * пробуем известные по очереди, а найденные на телефоне экраны пишем в журнал, чтобы поставить точный путь.
 */
object VendorScreens {
    private val MEIZU_PACKAGES = listOf("com.meizu.safe", "com.meizu.battery", "com.meizu.powersave", "com.android.settings")
    private val KEYWORDS = Regex("(?i)(auto|start|boot|bg|background|launch|power|battery|smart|permission|appsec|manage|whitelist|keepalive|sleep)")

    /** Кандидаты экрана автозапуска Meizu — по порядку. */
    fun meizuAutostartIntents(context: Context): List<Intent> {
        val pkg = context.packageName
        return listOf(
            Intent("com.meizu.safe.security.SHOW_APPSEC").addCategory(Intent.CATEGORY_DEFAULT).putExtra("packageName", pkg),
            Intent().setComponent(ComponentName("com.meizu.safe", "com.meizu.safe.permission.SmartBGActivity")),
            Intent().setComponent(ComponentName("com.meizu.safe", "com.meizu.safe.permission.PermissionMainActivity")),
            Intent().setComponent(ComponentName("com.meizu.safe", "com.meizu.safe.powerui.PowerAppPermissionActivity")),
            Intent().setComponent(ComponentName("com.meizu.safe", "com.meizu.safe.SecurityMainActivity")),
        )
    }

    /** Открывает первый существующий экран; пишет в журнал, какой открылся. true — что-то открылось. */
    fun openFirst(context: Context, intents: List<Intent>, label: String): Boolean {
        val pm = context.packageManager
        for (i in intents) {
            val resolved = runCatching { pm.resolveActivity(i, 0) }.getOrNull() ?: continue
            val ok = runCatching { context.startActivity(ru.atlas404.androidblock.ui.outsideTask(Intent(i))) }.isSuccess
            if (ok) {
                Diagnostics.log(EventType.VENDOR, "$label: открыт ${resolved.activityInfo.packageName}/${resolved.activityInfo.name}")
                return true
            }
        }
        Diagnostics.log(EventType.VENDOR, "$label: ни один известный экран не найден")
        return false
    }

    /** Экраны прошивки, похожие на автозапуск/фон, — в журнал (один раз за запуск программы). */
    @Volatile private var dumped = false

    fun dumpCandidates(context: Context) {
        if (dumped) return
        dumped = true
        val pm = context.packageManager
        for (p in MEIZU_PACKAGES) {
            val acts = runCatching {
                pm.getPackageInfo(p, PackageManager.GET_ACTIVITIES).activities.orEmpty()
                    .filter { it.exported && KEYWORDS.containsMatchIn(it.name) }
                    .map { it.name.removePrefix(p) }
            }.getOrNull() ?: continue
            if (acts.isNotEmpty()) Diagnostics.log(EventType.VENDOR, "$p: ${acts.take(40).joinToString(", ")}")
        }
    }
}
