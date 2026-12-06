package ru.atlas404.androidblock.domain

/**
 * Решение заказчицы 06.12.2026: «если версию ставишь новую, то старый [журнал] чистится».
 * Журнал очищается, когда номер сборки (versionCode) отличается от запомненного или ещё не запомнен.
 */
object JournalReset {
    fun needsClear(storedVersionCode: String?, currentVersionCode: Long): Boolean =
        storedVersionCode?.toLongOrNull() != currentVersionCode
}
