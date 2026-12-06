package ru.atlas404.androidblock

import android.app.Application
import android.content.Context
import kotlinx.coroutines.launch
import ru.atlas404.androidblock.control.Watchdog
import ru.atlas404.androidblock.data.AppDatabase
import ru.atlas404.androidblock.data.EventLog
import ru.atlas404.androidblock.data.RuleStore
import ru.atlas404.androidblock.data.SecurityStore

/** Единая точка доступа к базе и хранилищам (программа маленькая — без DI-фреймворка). */
object Graph {
    @Volatile private var initialized = false
    lateinit var db: AppDatabase
        private set
    lateinit var events: EventLog
        private set
    lateinit var rules: RuleStore
        private set
    lateinit var security: SecurityStore
        private set
    lateinit var groups: ru.atlas404.androidblock.data.GroupStore
        private set
    lateinit var m2: ru.atlas404.androidblock.data.M2Settings
        private set
    lateinit var time: ru.atlas404.androidblock.data.TimeStore
        private set
    lateinit var messages: ru.atlas404.androidblock.data.MessageStore
        private set

    @Synchronized
    fun init(context: Context) {
        if (initialized) return
        db = AppDatabase.create(context.applicationContext)
        events = EventLog(db.events())
        rules = RuleStore(db.rules(), events)
        security = SecurityStore(db.settings(), events)
        groups = ru.atlas404.androidblock.data.GroupStore(db, events)
        m2 = ru.atlas404.androidblock.data.M2Settings(db.settings())
        time = ru.atlas404.androidblock.data.TimeStore(db, events)
        messages = ru.atlas404.androidblock.data.MessageStore(db.messages(), events)
        initialized = true
    }
}

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        DebugLog.init(this)
        Graph.init(this)
        // Новая версия — старый журнал очищается (06.12.2026); затем запись о запуске
        kotlinx.coroutines.runBlocking { runCatching { JournalFile.resetOnNewVersion(this@App) } }
        Diagnostics.onProcessStart(this)
        Watchdog.schedule(this)
        // R15: процесс запустился (загрузка, открытие, сторож) — проверить, что контроль включён и подключён
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            ru.atlas404.androidblock.control.A11yHealer.heal(this@App, "запуск программы")
        }
        // M2: двигатель времени (учёт, полночь, копилка) и разовое распределение приложений по группам (R12)
        ru.atlas404.androidblock.control.ControlEngine.start(this)
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default).launch {
            runCatching { ru.atlas404.androidblock.control.AutoGroups.firstRun(this@App) }
        }
    }
}
