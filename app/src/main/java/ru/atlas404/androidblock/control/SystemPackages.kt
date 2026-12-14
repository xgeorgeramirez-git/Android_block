package ru.atlas404.androidblock.control

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserManager
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import ru.atlas404.androidblock.domain.AppListMerge
import ru.atlas404.androidblock.domain.AppPlace
import ru.atlas404.androidblock.domain.ProfileEntry
import ru.atlas404.androidblock.domain.ProtectedApps

/** Установленное приложение с иконкой на рабочем столе (в обычной части и/или в рабочем пространстве). */
data class LaunchableApp(val packageName: String, val label: String, val place: AppPlace = AppPlace.PERSONAL)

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
        // FB4-1: ночью закрыто всё — системный будильник защищён (только системный: иначе любое приложение с этим фильтром)
        val clocks = pm.queryIntentActivities(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS), PackageManager.MATCH_ALL)
            .filter { it.isSystem() }.map { it.pkg() }
        Snapshot(
            ProtectedApps.compute(context.packageName, dialer, sms, launchers + systemDialers + inCall, imes, clocks),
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

    /**
     * Приложения с иконкой на рабочем столе во всех профилях (FB-5: рабочее пространство с портфелем),
     * кроме самой программы, по алфавиту. Запасной путь — только обычная часть.
     */
    fun launchableApps(context: Context): List<LaunchableApp> {
        val entries = runCatching { profileEntries(context) }.getOrNull()
            ?: personalEntries(context)
        return AppListMerge.merge(entries, context.packageName).map { LaunchableApp(it.packageName, it.label, it.place) }
    }

    private fun profileEntries(context: Context): List<ProfileEntry> {
        val la = context.getSystemService(LauncherApps::class.java)
        val um = context.getSystemService(UserManager::class.java)
        val me = Process.myUserHandle()
        return um.userProfiles.flatMap { user ->
            la.getActivityList(null, user).map { ProfileEntry(it.applicationInfo.packageName, it.label.toString(), work = user != me) }
        }
    }

    private fun personalEntries(context: Context): List<ProfileEntry> {
        val pm = context.packageManager
        val main = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(main, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }.distinct()
            .map { ProfileEntry(it, label(context, it), work = false) }
    }

    /** Название: из обычной части, иначе из рабочего пространства (приложение может быть только там). */
    fun label(context: Context, packageName: String): String = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    }.getOrNull() ?: profileActivity(context, packageName)?.label?.toString() ?: packageName

    /** Иконка приложения из любого профиля (для рабочего — со значком портфеля). */
    fun icon(context: Context, packageName: String): Drawable? =
        runCatching { context.packageManager.getApplicationIcon(packageName) }.getOrNull()
            ?: profileActivity(context, packageName)?.let { runCatching { it.getBadgedIcon(0) }.getOrNull() }

    private fun profileActivity(context: Context, packageName: String): LauncherActivityInfo? = runCatching {
        val la = context.getSystemService(LauncherApps::class.java)
        context.getSystemService(UserManager::class.java).userProfiles.firstNotNullOfOrNull { user ->
            la.getActivityList(packageName, user).firstOrNull()
        }
    }.getOrNull()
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
