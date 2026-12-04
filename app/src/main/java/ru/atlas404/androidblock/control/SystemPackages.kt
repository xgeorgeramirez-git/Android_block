package ru.atlas404.androidblock.control

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import ru.atlas404.androidblock.domain.ProtectedApps

/** Установленное приложение с иконкой на рабочем столе. */
data class LaunchableApp(val packageName: String, val label: String)

/** Сведения о пакетах телефона (нужен QUERY_ALL_PACKAGES — Android 11+). */
object SystemPackages {

    /** R8: полный защищённый набор этого телефона. */
    fun protectedSet(context: Context): Set<String> {
        val pm = context.packageManager
        val dialer = runCatching { context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage }.getOrNull()
        val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val launchers = pm.queryIntentActivities(home, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }
        val imes = runCatching {
            context.getSystemService(InputMethodManager::class.java)?.inputMethodList?.map { it.packageName }
        }.getOrNull().orEmpty()
        val dialers = pm.queryIntentActivities(Intent(Intent.ACTION_DIAL), PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }
        return ProtectedApps.compute(context.packageName, dialer, sms, launchers + dialers, imes)
    }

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
