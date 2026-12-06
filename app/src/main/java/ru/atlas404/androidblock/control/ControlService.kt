package ru.atlas404.androidblock.control

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.atlas404.androidblock.Graph
import ru.atlas404.androidblock.MainActivity
import ru.atlas404.androidblock.R
import ru.atlas404.androidblock.data.EventType
import ru.atlas404.androidblock.domain.ControlTransition
import ru.atlas404.androidblock.domain.Transition
import java.util.concurrent.TimeUnit

object Notifications {
    const val CHANNEL_STATUS = "status"
    const val CHANNEL_ALERT = "alert"
    const val ID_STATUS = 1
    const val ID_ALERT = 2
    /** M2 (FR-14): предупреждение «через 5 минут время закончится» — со звуком. */
    const val CHANNEL_WARN = "warn"
    const val ID_WARN = 3

    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            // LOW, а не MIN: значок в строке состояния — HyperOS реже «замораживает» такой процесс (FB-2)
            NotificationChannel(CHANNEL_STATUS, context.getString(R.string.channel_status), NotificationManager.IMPORTANCE_LOW),
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERT, context.getString(R.string.channel_alert), NotificationManager.IMPORTANCE_HIGH),
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_WARN, "Предупреждения о времени", NotificationManager.IMPORTANCE_HIGH),
        )
    }

    fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun status(context: Context): Notification =
        NotificationCompat.Builder(context, CHANNEL_STATUS)
            .setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle(
                if (ParentModeRepo.isActive(context)) {
                    context.getString(
                        R.string.notif_parent_mode,
                        java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(ParentModeRepo.untilWallMs(context))),
                    )
                } else {
                    context.getString(R.string.notif_status_title)
                },
            )
            .setContentIntent(openApp(context))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()

    fun showControlOff(context: Context) {
        ensureChannels(context)
        val n = NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(android.R.drawable.stat_sys_warning)
            .setContentTitle(context.getString(R.string.notif_off_title))
            .setContentIntent(openApp(context))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { context.getSystemService(NotificationManager::class.java).notify(ID_ALERT, n) }
    }

    /** FR-14: «Игры: через 5 минут время закончится. Сохрани игру» — со звуком, всплывает поверх игры. */
    fun warning(context: Context, title: String, text: String) {
        ensureChannels(context)
        val n = NotificationCompat.Builder(context, CHANNEL_WARN)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp(context))
            .setAutoCancel(true)
            .setTimeoutAfter(5 * 60_000L)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_SOUND)
            .build()
        lastWarning = title
        runCatching { context.getSystemService(NotificationManager::class.java).notify(ID_WARN, n) }
    }

    /** Для S-сценариев: заголовок последнего предупреждения. */
    @Volatile var lastWarning: String? = null

    fun clearControlOff(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(ID_ALERT)
    }
}

/** Постоянная служба (ТЗ §3): значок в шторке держит процесс живым на HyperOS/Flyme. */
class ControlService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifications.ensureChannels(this)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        // Без stopSelf при сбое: остановка службы, запущенной через startForegroundService,
        // без startForeground роняет процесс вместе со спецвозможностью (ревью M1)
        runCatching { ServiceCompat.startForeground(this, Notifications.ID_STATUS, Notifications.status(this), type) }
            .onSuccess { running = true; ru.atlas404.androidblock.Diagnostics.log(EventType.FGS, "значок в шторке запущен") }
            .onFailure { ru.atlas404.androidblock.Diagnostics.log(EventType.FGS, "значок не запустился: $it") }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        super.onDestroy()
    }

    companion object {
        /** Для строки состояния: постоянная служба сейчас работает. */
        @Volatile var running = false
            private set

        /** Запуск из фона может быть запрещён системой — тогда тихо пропускаем, сторож проверит позже. */
        fun start(context: Context) {
            runCatching { context.startForegroundService(Intent(context, ControlService::class.java)) }
                .onFailure { ru.atlas404.androidblock.Diagnostics.log(EventType.FGS, "запуск запрещён системой: ${it.javaClass.simpleName}") }
        }
    }
}

/** Сторож (FR-6): раз в 15 мин и после загрузки проверяет, включён ли контроль. Работает по возможности. */
object Watchdog {
    private const val WORK = "watchdog"
    private const val PREFS = "watchdog"
    private const val KEY = "enabled"

    fun schedule(context: Context) {
        val req = PeriodicWorkRequestBuilder<WatchdogWorker>(15, TimeUnit.MINUTES).build()
        runCatching {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }

    /** Прошлое состояние — в SharedPreferences: читается синхронно из службы. */
    fun rememberState(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, enabled).apply()
        if (enabled) Notifications.clearControlOff(context)
    }

    fun previous(context: Context): Boolean? {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return if (p.contains(KEY)) p.getBoolean(KEY, false) else null
    }

    suspend fun check(context: Context) {
        Graph.init(context)
        if (!Graph.security.isSetUp()) return
        A11yHealer.heal(context, "сторож")
        val now = A11y.isEnabled(context)
        when (ControlTransition.of(previous(context), now)) {
            Transition.TURNED_OFF -> Graph.events.add(EventType.CONTROL_OFF, "сторож")
            Transition.TURNED_ON, Transition.NONE -> Unit
        }
        rememberState(context, now)
        if (now) ControlService.start(context) else Notifications.showControlOff(context)
    }
}

class WatchdogWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Watchdog.check(applicationContext)
        return Result.success()
    }
}

private val BOOT_ACTIONS = setOf(
    Intent.ACTION_BOOT_COMPLETED,
    Intent.ACTION_MY_PACKAGE_REPLACED,
    "android.intent.action.QUICKBOOT_POWERON",
)

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ru.atlas404.androidblock.Diagnostics.log(EventType.BOOT, "сигнал: ${intent.action}")
        if (intent.action !in BOOT_ACTIONS) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                Graph.init(context)
                // (событие BOOT записано выше вместе с названием сигнала)
                Watchdog.schedule(context)
                Watchdog.check(context)
            } finally {
                pending.finish()
            }
        }
    }
}
