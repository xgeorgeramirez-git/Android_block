package ru.atlas404.androidblock.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/*
 * Веха M2 (версия 0.2.0): группы, лимиты по дням, бонусы, копилка, запретные часы, состояние дня,
 * учёт по дням и сообщения от родителя. Таблица app_rule из 0.1.x не меняется (колонка groupId была с M1).
 */

/** Группа приложений (ТЗ §2). kind — GAMES / SOCIAL / STUDY / CUSTOM (domain.GroupKind). */
@Entity(tableName = "app_group")
data class GroupEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: String,
    val sort: Int,
)

/** Лимит группы на день недели (ISO: 1 — понедельник … 7 — воскресенье), минуты ≥ 0. */
@Entity(tableName = "group_limit", primaryKeys = ["groupId", "weekday"])
data class GroupLimit(
    val groupId: Long,
    val weekday: Int,
    val minutes: Int,
)

/** Бонус на день (R9): от родителя или взятое из копилки (R16). */
@Entity(tableName = "bonus")
data class BonusEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val day: String,
    val groupId: Long,
    val minutes: Int,
    val fromPiggy: Boolean,
    val createdAt: Long,
)

/** Копилка (R16): начисления (+) и траты (−); баланс — сумма. kind — AUTO / TAKE. */
@Entity(tableName = "piggy")
data class PiggyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val ts: Long,
    val day: String,
    val minutes: Int,
    val kind: String,
    val groupId: Long?,
    val note: String,
)

object PiggyKind {
    const val AUTO = "AUTO"
    const val TAKE = "TAKE"
}

/** Запретные часы (R17): интервал дня недели в минутах суток; endMin ≤ startMin — через полночь. */
@Entity(tableName = "night_interval")
data class NightEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val weekday: Int,
    val startMin: Int,
    val endMin: Int,
)

/**
 * Состояние дня (по надёжным часам): копилка начислена, запретные часы сняты на сегодня,
 * моменты досрочного конца перерыва (через запятую), учёт работал, переводили часы.
 */
@Entity(tableName = "day_state")
data class DayState(
    @PrimaryKey val day: String,
    val accrued: Boolean,
    val nightWaived: Boolean,
    val breakEndedEarly: String,
    val accountingOk: Boolean,
    val clockChanged: Boolean,
)

/** Учёт дня по приложениям (секунды) — для копилки, «Моего времени» после перезапуска и отчёта M3. */
@Entity(tableName = "usage_day", primaryKeys = ["day", "pkg"])
data class UsageDay(
    val day: String,
    val pkg: String,
    val seconds: Long,
)

/**
 * Сообщение от родителя (FR-17). Функция убрана из программы 09.12.2026 по решению заказчицы — до версии
 * из двух приложений (ребёнок и родитель); таблица оставлена, чтобы не менять базу (схема v2) и пригодиться потом.
 * sticker — код стикера («017») или null.
 */
@Entity(tableName = "parent_message")
data class ParentMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val createdAt: Long,
    val text: String,
    val sticker: String?,
    val shownAt: Long?,
    val ackAt: Long?,
)

@Dao
interface GroupDao {
    @Query("SELECT * FROM app_group ORDER BY sort, id")
    fun observeGroups(): Flow<List<GroupEntity>>

    @Query("SELECT * FROM app_group ORDER BY sort, id")
    suspend fun groups(): List<GroupEntity>

    @Insert
    suspend fun insertGroup(g: GroupEntity): Long

    @Update
    suspend fun updateGroup(g: GroupEntity)

    @Query("DELETE FROM app_group WHERE id = :id")
    suspend fun deleteGroup(id: Long)

    @Query("SELECT * FROM group_limit")
    fun observeLimits(): Flow<List<GroupLimit>>

    @Query("SELECT * FROM group_limit")
    suspend fun limits(): List<GroupLimit>

    @Upsert
    suspend fun upsertLimits(list: List<GroupLimit>)

    @Query("DELETE FROM group_limit WHERE groupId = :groupId")
    suspend fun deleteLimits(groupId: Long)
}

@Dao
interface TimeDao {
    @Insert
    suspend fun insertBonus(b: BonusEntity)

    @Query("SELECT * FROM bonus WHERE day = :day")
    suspend fun bonuses(day: String): List<BonusEntity>

    @Query("SELECT * FROM bonus WHERE day = :day")
    fun observeBonuses(day: String): Flow<List<BonusEntity>>

    @Insert
    suspend fun insertPiggy(p: PiggyEntity)

    @Query("SELECT COALESCE(SUM(minutes), 0) FROM piggy")
    suspend fun piggyBalance(): Int

    @Query("SELECT COALESCE(SUM(minutes), 0) FROM piggy")
    fun observePiggyBalance(): Flow<Int>

    @Query("SELECT * FROM piggy ORDER BY ts DESC, id DESC LIMIT :limit")
    fun observePiggyHistory(limit: Int): Flow<List<PiggyEntity>>

    @Query("SELECT * FROM night_interval ORDER BY weekday, startMin")
    fun observeNight(): Flow<List<NightEntity>>

    @Query("SELECT * FROM night_interval ORDER BY weekday, startMin")
    suspend fun night(): List<NightEntity>

    @Insert
    suspend fun insertNight(list: List<NightEntity>)

    @Query("DELETE FROM night_interval")
    suspend fun clearNight()

    @Query("SELECT * FROM day_state WHERE day = :day")
    suspend fun dayState(day: String): DayState?

    @Query("SELECT * FROM day_state WHERE day = :day")
    fun observeDayState(day: String): Flow<DayState?>

    @Query("SELECT * FROM day_state WHERE accrued = 0 AND day < :today ORDER BY day")
    suspend fun daysToAccrue(today: String): List<DayState>

    @Upsert
    suspend fun upsertDayState(s: DayState)

    @Upsert
    suspend fun upsertUsage(list: List<UsageDay>)

    @Query("SELECT * FROM usage_day WHERE day = :day")
    suspend fun usage(day: String): List<UsageDay>

    @Query("DELETE FROM usage_day WHERE day < :before")
    suspend fun deleteUsageBefore(before: String)
}

@Dao
interface MessageDao {
    @Insert
    suspend fun insert(m: ParentMessage): Long

    @Update
    suspend fun update(m: ParentMessage)

    /** Самое новое ещё не прочитанное сообщение. */
    @Query("SELECT * FROM parent_message WHERE ackAt IS NULL ORDER BY createdAt DESC, id DESC LIMIT 1")
    suspend fun pending(): ParentMessage?

    @Query("SELECT * FROM parent_message ORDER BY createdAt DESC, id DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<ParentMessage>>
}

/**
 * Миграция 0.1.x → 0.2.0: только новые таблицы; PIN, код восстановления, запреты, журнал и настройки
 * остаются как были. SQL — как у Room (схема app/schemas/…/2.json).
 */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `app_group` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `kind` TEXT NOT NULL, `sort` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `group_limit` (`groupId` INTEGER NOT NULL, `weekday` INTEGER NOT NULL, `minutes` INTEGER NOT NULL, PRIMARY KEY(`groupId`, `weekday`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `bonus` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `day` TEXT NOT NULL, `groupId` INTEGER NOT NULL, `minutes` INTEGER NOT NULL, `fromPiggy` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `piggy` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `ts` INTEGER NOT NULL, `day` TEXT NOT NULL, `minutes` INTEGER NOT NULL, `kind` TEXT NOT NULL, `groupId` INTEGER, `note` TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `night_interval` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `weekday` INTEGER NOT NULL, `startMin` INTEGER NOT NULL, `endMin` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `day_state` (`day` TEXT NOT NULL, `accrued` INTEGER NOT NULL, `nightWaived` INTEGER NOT NULL, `breakEndedEarly` TEXT NOT NULL, `accountingOk` INTEGER NOT NULL, `clockChanged` INTEGER NOT NULL, PRIMARY KEY(`day`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `usage_day` (`day` TEXT NOT NULL, `pkg` TEXT NOT NULL, `seconds` INTEGER NOT NULL, PRIMARY KEY(`day`, `pkg`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `parent_message` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `createdAt` INTEGER NOT NULL, `text` TEXT NOT NULL, `sticker` TEXT, `shownAt` INTEGER, `ackAt` INTEGER)")
    }
}
