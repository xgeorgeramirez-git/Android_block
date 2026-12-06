package ru.atlas404.androidblock.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/** Статус приложения (ТЗ §2). GROUP появится в M2. */
object AppStatus {
    const val FREE = "FREE"
    const val BLOCKED = "BLOCKED"
}

@Entity(tableName = "app_rule")
data class AppRule(
    @PrimaryKey val packageName: String,
    val label: String,
    val status: String = AppStatus.FREE,
    val groupId: Long? = null,
)

@Entity(tableName = "settings")
data class Setting(
    @PrimaryKey val key: String,
    val value: String,
)

@Entity(tableName = "event_log")
data class EventEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val type: String,
    val details: String = "",
)

/** Типы событий журнала (FR-7, отображение — M3). */
object EventType {
    const val CONTROL_ON = "CONTROL_ON"
    const val CONTROL_OFF = "CONTROL_OFF"
    const val PIN_FAIL = "PIN_FAIL"
    const val PIN_CHANGED = "PIN_CHANGED"
    const val RECOVERY_USED = "RECOVERY_USED"
    const val BOOT = "BOOT"
    const val RULE_CHANGED = "RULE_CHANGED"
    const val RECOVERY_FAIL = "RECOVERY_FAIL"
    const val PIP_CLOSED = "PIP_CLOSED"
    const val BLOCK_LOOP = "BLOCK_LOOP"
    // Диагностика фидбек-раунда 1 (HyperOS): запуск процесса, служба, экран недавних
    const val PROCESS_START = "PROCESS_START"
    const val SERVICE_CONNECTED = "SERVICE_CONNECTED"
    const val SERVICE_UNBIND = "SERVICE_UNBIND"
    const val FGS = "FGS"
    const val SCREEN_DUMP = "SCREEN_DUMP"
    const val PARENT_MODE = "PARENT_MODE"
    const val SETTINGS_GUARD = "SETTINGS_GUARD"
    const val KILL = "KILL"
    const val ADMIN = "ADMIN"
    const val FORCE_STOP = "FORCE_STOP"
    const val BLOCK = "BLOCK"
    const val HEARTBEAT = "HEARTBEAT"
    const val VENDOR = "VENDOR"
    const val HEAL = "HEAL"
    /** FB-17: уборка карточки из недавних (результат). */
    const val RECENTS = "RECENTS"
    /** Сколько длилась проверка PIN / кода восстановления (мс). */
    const val PIN_TIME = "PIN_TIME"
}

@Dao
interface RuleDao {
    @Query("SELECT packageName FROM app_rule WHERE status = 'BLOCKED'")
    fun observeBlocked(): Flow<List<String>>

    @Query("SELECT * FROM app_rule")
    fun observeAll(): Flow<List<AppRule>>

    @Upsert
    suspend fun upsert(rule: AppRule)
}

@Dao
interface SettingDao {
    @Query("SELECT value FROM settings WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Query("SELECT value FROM settings WHERE `key` = :key")
    fun observe(key: String): Flow<String?>

    @Upsert
    suspend fun put(setting: Setting)

    @Query("DELETE FROM settings WHERE `key` = :key")
    suspend fun remove(key: String)
}

@Dao
interface EventDao {
    @Insert
    suspend fun insert(entry: EventEntry)

    @Query("SELECT * FROM event_log ORDER BY ts DESC, id DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<EventEntry>

    @Query("DELETE FROM event_log WHERE ts < :beforeMs")
    suspend fun deleteOlderThan(beforeMs: Long)

    @Query("DELETE FROM event_log")
    suspend fun clearAll()
}

@Database(entities = [AppRule::class, Setting::class, EventEntry::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun rules(): RuleDao
    abstract fun settings(): SettingDao
    abstract fun events(): EventDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "android_block.db").build()
    }
}
