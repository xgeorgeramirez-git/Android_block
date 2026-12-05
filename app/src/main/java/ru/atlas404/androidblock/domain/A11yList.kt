package ru.atlas404.androidblock.domain

/**
 * R15: список включённых служб спецвозможностей — строка «пакет/класс:пакет/класс».
 * Чистые функции для самовосстановления: добавить свою службу, не трогая чужие.
 */
object A11yList {
    fun parse(raw: String?): List<String> = raw.orEmpty().split(':').map { it.trim() }.filter { it.isNotEmpty() }

    fun contains(raw: String?, own: String, shortOwn: String): Boolean =
        parse(raw).any { it.equals(own, ignoreCase = true) || it.equals(shortOwn, ignoreCase = true) }

    /** Строка со своей службой (если её нет — добавляется в конец; чужие сохраняются в прежнем порядке). */
    fun withOwn(raw: String?, own: String, shortOwn: String): String {
        val list = parse(raw)
        return if (contains(raw, own, shortOwn)) list.joinToString(":") else (list + own).joinToString(":")
    }

    /** Строка без своей службы (для перевключения). */
    fun withoutOwn(raw: String?, own: String, shortOwn: String): String =
        parse(raw).filterNot { it.equals(own, ignoreCase = true) || it.equals(shortOwn, ignoreCase = true) }.joinToString(":")
}
