package ru.atlas404.androidblock.control

import android.content.Context
import android.content.pm.ApplicationInfo
import ru.atlas404.androidblock.Graph
import ru.atlas404.androidblock.data.M2Settings
import ru.atlas404.androidblock.domain.AppPlace
import ru.atlas404.androidblock.domain.Categorize
import ru.atlas404.androidblock.domain.GroupKind

/**
 * R12 / FR-2: приложения сами раскладываются по группам по категории Android — при первом запуске 0.2.0
 * (свободные и ещё не отмеченные) и при установке нового. Родитель видит отметку «новое».
 * Запрещённые, защищённые (R8) и приложения только рабочего профиля (R-1б) не трогаются.
 * Мессенджеры — «Свободно», пока родитель не решит иначе (R-12).
 */
object AutoGroups {
    private const val NEW_APPS = "new_apps"

    suspend fun firstRun(context: Context) {
        if (Graph.m2.get(M2Settings.AUTOGROUP_DONE) == "1") return
        Graph.groups.ensureDefaults()
        val rules = Graph.rules.all().associateBy { it.packageName }
        val apps = SystemPackages.launchableApps(context).filter { it.place != AppPlace.WORK }
        val candidates = apps.filter { rules[it.packageName]?.status.let { s -> s == null || s == ru.atlas404.androidblock.data.AppStatus.FREE } }
        assign(context, candidates.map { it.packageName to it.label })
        Graph.m2.put(M2Settings.AUTOGROUP_DONE, "1")
    }

    /** Установлено новое приложение (PACKAGE_ADDED): только если правила для него ещё нет. */
    suspend fun onInstalled(context: Context, pkg: String) {
        if (Graph.rules.all().any { it.packageName == pkg }) return
        assign(context, listOf(pkg to SystemPackages.label(context, pkg)))
    }

    private suspend fun assign(context: Context, apps: List<Pair<String, String>>) {
        val groups = Graph.groups.all()
        val protected = SystemPackages.snapshot(context).protected
        val messengersToo = Graph.m2.get(M2Settings.MESSENGERS_IN_SOCIAL) == "1"
        val fresh = LinkedHashSet<String>()
        for ((pkg, label) in apps) {
            if (pkg in protected || pkg == context.packageName) continue
            val info = runCatching { context.packageManager.getApplicationInfo(pkg, 0) }.getOrNull() ?: continue
            val category = info.category
            @Suppress("DEPRECATION")
            val isGame = (info.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            var kind = Categorize.suggest(pkg, category, isGame)
            if (kind == null && messengersToo && pkg in Categorize.MESSENGERS) kind = GroupKind.SOCIAL
            val group = groups.firstOrNull { it.def.kind == kind } ?: continue
            Graph.rules.setGroup(pkg, label, group.def.id, group.def.name, auto = true)
            fresh += pkg
        }
        if (fresh.isNotEmpty()) Graph.m2.put(NEW_APPS, (newApps() + fresh).joinToString(","))
    }

    /**
     * AB-14 / ревью M2, п. 11: приложения, поставленные, пока программа не работала (PACKAGE_ADDED пропущен), —
     * при открытии «Приложений»: только те, для которых правила ещё нет.
     */
    suspend fun assignMissing(context: Context) {
        if (Graph.m2.get(M2Settings.AUTOGROUP_DONE) != "1") return
        val known = Graph.rules.all().map { it.packageName }.toSet()
        val missing = SystemPackages.launchableApps(context).filter { it.place != AppPlace.WORK && it.packageName !in known }
        if (missing.isNotEmpty()) assign(context, missing.map { it.packageName to it.label })
    }

    suspend fun newApps(): Set<String> = Graph.m2.get(NEW_APPS).orEmpty().split(',').filter { it.isNotBlank() }.toSet()

    /** Родитель изменил статус приложения — отметка «новое» снимается. */
    suspend fun clearNew(pkg: String) {
        val now = newApps()
        if (pkg in now) Graph.m2.put(NEW_APPS, (now - pkg).joinToString(","))
    }
}
