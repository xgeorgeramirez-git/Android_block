package ru.atlas404.androidblock

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ru.atlas404.androidblock.data.AppDatabase
import ru.atlas404.androidblock.data.EventLog
import ru.atlas404.androidblock.data.GroupStore
import ru.atlas404.androidblock.data.MIGRATION_1_2
import ru.atlas404.androidblock.data.RuleStore
import ru.atlas404.androidblock.domain.GroupKind

/**
 * S20 (T3): обновление 0.1.13 → 0.2.0 не теряет данные. Ловит: миграция пересоздала таблицы
 * (пропал PIN или запрет), схема v2 не совпала с объявленной Room, стартовые группы не созданы.
 */
@RunWith(AndroidJUnit4::class)
class S20MigrationTest {
    @get:Rule val diag = DiagnosticRule()

    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), AppDatabase::class.java)

    private val name = "s20-migration.db"

    @Test
    fun v1DataSurvivesAndGroupsAppear() = runBlocking {
        helper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO app_rule (packageName, label, status, groupId) VALUES ('com.example.game', 'Игра', 'BLOCKED', NULL)")
            execSQL("INSERT INTO settings (`key`, value) VALUES ('pin_hash', 'hash-0.1.13')")
            execSQL("INSERT INTO settings (`key`, value) VALUES ('setup_done', '1')")
            execSQL("INSERT INTO event_log (ts, type, details) VALUES (1, 'BOOT', 'старая запись')")
            close()
        }
        // Схема v2 из app/schemas — проверка, что SQL миграции совпадает с объявленными сущностями
        helper.runMigrationsAndValidate(name, 2, true, MIGRATION_1_2).close()

        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.databaseBuilder(ctx, AppDatabase::class.java, name).addMigrations(MIGRATION_1_2).build()
        try {
            val log = EventLog(db.events())
            assertEquals(setOf("com.example.game"), RuleStore(db.rules(), log).observeBlocked().first())
            assertEquals("hash-0.1.13", db.settings().get("pin_hash"))
            assertEquals("1", db.settings().get("setup_done"))
            assertTrue(db.events().recent(10).any { it.details == "старая запись" })

            val groups = GroupStore(db, log)
            assertTrue("группы созданы при первом запуске 0.2.0", groups.ensureDefaults())
            val all = groups.all()
            assertEquals(listOf("Игры", "Соцсети", "Учёба"), all.map { it.def.name })
            assertEquals(listOf(GroupKind.GAMES, GroupKind.SOCIAL, GroupKind.STUDY), all.map { it.def.kind })
            assertEquals(listOf(60, 60, 60, 60, 60, 120, 120), all[0].limits)
            assertEquals(listOf(45, 45, 45, 45, 45, 90, 90), all[1].limits)
            assertEquals(List(7) { 120 }, all[2].limits)
            // Второй запуск ничего не добавляет
            assertTrue(!groups.ensureDefaults())
            assertEquals(3, groups.all().size)
        } finally {
            db.close()
            ctx.deleteDatabase(name)
        }
    }
}
