package ru.atlas404.androidblock.control

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import ru.atlas404.androidblock.domain.ProtectedApps

/** Установленное приложение с иконкой на рабочем столе. */
data class LaunchableApp(val packageName: String, val label: String)

/** Сведения о пакетах телефона (нужен QUERY_ALL_PACKAGES — Android 11+). */
object SystemPackages {

    /** Защищённый набор + отдельно рабочие столы и клавиатуры (окно блокировки ведёт себя с ними по-разному). */
    data class Snapshot(
        val protected: Set<String>,
        val launchers: Set<String>,
        val imes: Set<String>,
        /** Звонки и SMS: когда они выходят вперёд, окно блокировки убирается само (AB-11). */
        val comms: Set<String> = emptySet(),
    )

    /**
     * R8: защищённый набор этого телефона. Рабочие столы и звонилки — только системные и выбранные
     * по умолчанию: иначе ребёнок поставит приложение с фильтром HOME, и его будет «нельзя запретить».
     */
    fun snapshot(context: Context): Snapshot = runCatching {
        val pm = context.packageManager
        fun ResolveInfo.pkg() = activityInfo.packageName
        fun ResolveInfo.isSystem() = (activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val defaultHome = pm.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)?.pkg()
        val launchers = pm.queryIntentActivities(homeIntent, PackageManager.MATCH_ALL).filter { it.isSystem() }.map { it.pkg() } +
            listOfNotNull(defaultHome).filter { it != "android" }
        val dialer = runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
        val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        val systemDialers = pm.queryIntentActivities(Intent(Intent.ACTION_DIAL), PackageManager.MATCH_ALL).filter { it.isSystem() }.map { it.pkg() }
        val imes = runCatching {
            context.getSystemService(InputMethodManager::class.java)?.inputMethodList?.map { it.packageName }
        }.getOrNull().orEmpty()
        // Экран звонка на HyperOS/Flyme — отдельный пакет (com.android.incallui), не звонилка
        val inCall = pm.queryIntentServices(Intent("android.telecom.InCallService"), PackageManager.MATCH_ALL)
            .filter { (it.serviceInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 }
            .map { it.serviceInfo.packageName }
        val comms = (listOfNotNull(dialer, sms) + systemDialers + inCall + COMMS_ALWAYS).toSet()
        Snapshot(
            ProtectedApps.compute(context.packageName, dialer, sms, launchers + systemDialers + inCall, imes),
            launchers.toSet(),
            imes.toSet(),
            comms,
        )
    }.getOrElse { fallback(context) }

    /** Если система не ответила — хотя бы базовый набор + текущий рабочий стол. */
    private fun fallback(context: Context): Snapshot {
        val home = runCatching {
            context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
        }.getOrNull()
        val launchers = setOfNotNull(home)
        return Snapshot(ProtectedApps.ALWAYS + context.packageName + launchers, launchers, emptySet(), COMMS_ALWAYS)
    }

    private val COMMS_ALWAYS = setOf("com.android.phone", "com.android.server.telecom", "com.android.incallui", "com.android.emergency")

    fun protectedSet(context: Context): Set<String> = snapshot(context).protected

    /** Приложения с иконкой на рабочем столе, кроме самой программы, по алфавиту. */
    fun launchableApps(context: Context): List<LaunchableApp> {
        val pm = context.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }
            .distinct()
            .filter { it != context.packageName }
            .map { LaunchableApp(it, label(context, it)) }
            .sortedBy { it.label.lowercase() }
    }

    fun label(context: Context, packageName: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrDefault(packageName)
}

/** Включена ли наша спецвозможность. */
object A11y {
    fun component(context: Context) = ComponentName(context, BlockAccessibilityService::class.java)

    fun isEnabled(context: Context): Boolean {
        val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?: return false
        val own = component(context)
        return raw.split(':').any { ComponentName.unflattenFromString(it) == own }
    }
}
