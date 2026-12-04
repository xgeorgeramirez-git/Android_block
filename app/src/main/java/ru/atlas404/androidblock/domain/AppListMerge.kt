package ru.atlas404.androidblock.domain

/** Где установлено приложение: обычная часть телефона, рабочее пространство (портфель) или обе. */
enum class AppPlace { PERSONAL, WORK, BOTH }

/** Иконка на рабочем столе в одном из профилей. */
data class ProfileEntry(val packageName: String, val label: String, val work: Boolean)

data class MergedApp(val packageName: String, val label: String, val place: AppPlace)

/**
 * FB-5: список приложений из всех профилей. Запрет — по имени пакета, поэтому одинаковый пакет
 * в обычной части и в рабочем пространстве — одна строка «Обычное и рабочее» (один переключатель).
 */
object AppListMerge {
    fun merge(entries: List<ProfileEntry>, ownPackage: String): List<MergedApp> =
        entries.filter { it.packageName != ownPackage }
            .groupBy { it.packageName }
            .map { (pkg, list) ->
                val personal = list.any { !it.work }
                val work = list.any { it.work }
                val label = (list.firstOrNull { !it.work } ?: list.first()).label
                MergedApp(pkg, label, if (personal && work) AppPlace.BOTH else if (work) AppPlace.WORK else AppPlace.PERSONAL)
            }
            .sortedWith(compareBy({ it.label.lowercase() }, { it.packageName }))
}
