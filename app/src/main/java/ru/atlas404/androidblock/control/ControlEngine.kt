package ru.atlas404.androidblock.control

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import ru.atlas404.androidblock.Graph
import ru.atlas404.androidblock.data.AppStatus
import ru.atlas404.androidblock.data.EventType
import ru.atlas404.androidblock.data.M2Settings
import ru.atlas404.androidblock.data.TimeStore
import ru.atlas404.androidblock.data.nowPoint
import ru.atlas404.androidblock.domain.BreakConfig
import ru.atlas404.androidblock.domain.BreakPlan
import ru.atlas404.androidblock.domain.Budget
import ru.atlas404.androidblock.domain.ClockAnchor
import ru.atlas404.androidblock.domain.DayCalendar
import ru.atlas404.androidblock.domain.FoldState
import ru.atlas404.androidblock.domain.GroupDef
import ru.atlas404.androidblock.domain.GroupToday
import ru.atlas404.androidblock.domain.Interval
import ru.atlas404.androidblock.domain.Ledger
import ru.atlas404.androidblock.domain.Mascot
import ru.atlas404.androidblock.domain.NightHours
import ru.atlas404.androidblock.domain.NightInterval
import ru.atlas404.androidblock.domain.Piggy
import ru.atlas404.androidblock.domain.PiggyDay
import ru.atlas404.androidblock.domain.Reason
import ru.atlas404.androidblock.domain.TimeLedger
import ru.atlas404.androidblock.domain.TimeText
import ru.atlas404.androidblock.domain.TrustedClock
import ru.atlas404.androidblock.domain.UsageFold
import ru.atlas404.androidblock.domain.WorkUsage
import ru.atlas404.androidblock.domain.Verdict
import ru.atlas404.androidblock.domain.VerdictInput
import ru.atlas404.androidblock.domain.Verdicts
import ru.atlas404.androidblock.domain.WarnKind
import ru.atlas404.androidblock.domain.Warning
import ru.atlas404.androidblock.domain.Warnings
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** Группа сегодня + её лимиты по дням недели (для «Моих правил» и родителя). */
data class GroupNow(val today: GroupToday, val weekLimits: List<Int>, val apps: List<String>)

/** Состояние дня для экранов и окон (FR-13). */
data class TodayState(
    val ready: Boolean = false,
    val accountingOn: Boolean = true,
    val day: String = "",
    val date: LocalDate = LocalDate.now(),
    val weekday: Int = 1,
    val groups: List<GroupNow> = emptyList(),
    val pkgToGroup: Map<String, Long> = emptyMap(),
    val piggy: Int = 0,
    val piggyPerTen: Int = 5,
    val night: List<NightInterval> = emptyList(),
    val nightUntil: LocalDateTime? = null,
    val nightWaived: Boolean = false,
    /** FB4-4: один (слитый) интервал сегодня для плитки «Нельзя» — идущий или ближайший. */
    val nightTile: NightInterval? = null,
    val breakCfg: BreakConfig = BreakConfig(),
    val breakMessage: String = M2Settings.DEFAULT_BREAK_MSG,
    val breakUntilMs: Long? = null,
    val secondsToBreak: Long? = null,
    val childName: String = "",
    val mascot: String = "093",
    val foreground: String? = null,
    val parentBonusToday: Map<Long, Int> = emptyMap(),
) {
    fun group(id: Long?): GroupNow? = groups.firstOrNull { it.today.group.id == id }
}

/** Событие для окон поверх: плашка за 1 минуту, «Добавлено N минут», закрыть приложение на экране. */
sealed interface EngineEvent {
    data class LastMinute(val warning: Warning, val groupName: String?, val piggyHelps: Boolean) : EngineEvent
    data class Added(val text: String) : EngineEvent
    data class BlockNow(val pkg: String) : EngineEvent
}

/**
 * Двигатель M2 (план M2, R-1…R-15): учёт времени по «Статистике использования», надёжные часы, полночь,
 * копилка, запретные часы, перерыв, предупреждения. Один на процесс; пересчёт раз в 5 с при включённом
 * экране и точно к ближайшему событию; без точных будильников (R-15).
 */
object ControlEngine {
    // Сбой одной корутины не роняет процесс (ревью M2, п. 16)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
        ru.atlas404.androidblock.DebugLog.i("двигатель: сбой $e")
    })
    private val lock = Mutex()
    private var started = false
    private var loop: Job? = null
    private lateinit var app: Context
    private lateinit var usage: UsageSource

    private val _state = MutableStateFlow(TodayState())
    val state: StateFlow<TodayState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<EngineEvent>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val events: SharedFlow<EngineEvent> = _events.asSharedFlow()

    private val wake = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)

    // ---- учёт дня (в памяти; восстанавливается из usage_day после перезапуска)
    private var anchor: ClockAnchor? = null
    private var anchorSavedAt = 0L
    private var currentDay: String? = null
    @Volatile private var fold: FoldState? = null
    private var lastScreenOnWall: Long? = null
    /** Последняя «живая» точка до перезапуска процесса (для STARTUP без SHUTDOWN — ревью M2, п. 6). */
    private var lastAliveWall = Long.MIN_VALUE
    private var foldBuiltAt = 0L
    private var ledger = Ledger()
    private var ledgerFromSaved = false
    private var usageSavedAt = 0L
    private val fired = HashSet<String>()
    private val overlayIntervals = ArrayList<LongRange>()
    private var overlayStart: Long? = null
    private var accountingWarned = false
    @Volatile private var blocked: Set<String> = emptySet()
    @Volatile private var rules: Map<String, ru.atlas404.androidblock.data.AppRule> = emptyMap()
    @Volatile private var protectedPkgs: Set<String> = emptySet()
    @Volatile private var ignorePkgs: Set<String> = emptySet()

    // Тест-крючки S-сценариев — EngineTestHook (src/debug; в src/release всегда null), B-14
    private val nowOverride get() = EngineTestHook.now
    private val usageOverride get() = EngineTestHook.usage
    private val intervalsOverride get() = EngineTestHook.intervals

    fun start(context: Context) {
        synchronized(this) {
            if (started) return
            started = true
            app = context.applicationContext
            usage = UsageSource(app)
        }
        ForegroundLog.init(app)
        refreshSystem()
        scope.launch { Graph.rules.observeAll().collect { m -> rules = m; blocked = m.values.filter { it.status == AppStatus.BLOCKED }.map { it.packageName }.toSet(); poke() } }
        scope.launch { Graph.groups.observe().collect { poke() } }
        registerReceivers()
        loop = scope.launch {
            // Сбой здесь не должен остановить двигатель до перезапуска процесса (ревью M2, круг 2)
            runCatching { Graph.groups.ensureDefaults() }
            while (true) {
                val next = runCatching { lock.withLock { tick() } }.onFailure {
                    ru.atlas404.androidblock.DebugLog.i("двигатель: сбой пересчёта $it")
                }.getOrDefault(5_000L)
                withTimeoutOrNull(next) { wake.receive() }
            }
        }
    }

    /** Пересчитать сейчас (изменились правила, добавлено время, событие экрана). */
    fun poke() {
        wake.trySend(Unit)
    }

    /** Пересчитать и дождаться результата (после бонуса — до того, как приложение откроется снова). */
    suspend fun recompute() {
        if (!started) return
        // Не на главном потоке: queryEvents и запросы к базе (ревью M2, п. 14)
        kotlinx.coroutines.withContext(Dispatchers.Default) { runCatching { lock.withLock { tick() } } }
    }

    fun refreshSystem() {
        if (!::app.isInitialized) return
        val snap = SystemPackages.snapshot(app)
        protectedPkgs = snap.protected
        ignorePkgs = snap.launchers + app.packageName + "com.android.systemui"
        // FB2-7: приложения только из рабочего профиля — их время берётся из наблюдения окна (ForegroundLog)
        val apps = runCatching { SystemPackages.launchableApps(app) }.getOrDefault(emptyList())
        launchablePkgs = apps.map { it.packageName }.toSet()
        workOnlyPkgs = apps.filter { it.place == ru.atlas404.androidblock.domain.AppPlace.WORK }.map { it.packageName }.toSet()
        bothPkgs = apps.filter { it.place == ru.atlas404.androidblock.domain.AppPlace.BOTH }.map { it.packageName }.toSet()
    }

    @Volatile private var workOnlyPkgs: Set<String> = emptySet()
    @Volatile private var launchablePkgs: Set<String> = emptySet()
    @Volatile private var bothPkgs: Set<String> = emptySet()

    private fun registerReceivers() {
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                when (i.action) {
                    Intent.ACTION_SCREEN_OFF -> ForegroundLog.screenOff()
                    Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_DATE_CHANGED -> fold = null
                    Intent.ACTION_PACKAGE_ADDED -> {
                        val pkg = i.data?.schemeSpecificPart
                        if (pkg != null && !i.getBooleanExtra(Intent.EXTRA_REPLACING, false)) {
                            scope.launch { AutoGroups.onInstalled(app, pkg) }
                        }
                        refreshSystem()
                    }
                }
                poke()
            }
        }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_DATE_CHANGED)
        }
        runCatching { androidx.core.content.ContextCompat.registerReceiver(app, r, f, androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED) }
        val pf = IntentFilter(Intent.ACTION_PACKAGE_ADDED).apply { addDataScheme("package") }
        runCatching { androidx.core.content.ContextCompat.registerReceiver(app, r, pf, androidx.core.content.ContextCompat.RECEIVER_EXPORTED) }
    }

    /** Окно блокировки на экране: его время не идёт в учёт (R-1а). */
    fun overlayShown(on: Boolean) {
        val now = wallNow()
        synchronized(overlayIntervals) {
            if (on && overlayStart == null) overlayStart = now
            if (!on) overlayStart?.let { overlayIntervals += it..now; overlayStart = null }
        }
    }

    /** Сколько ждать, пока события «Статистики использования» отстоятся (могут записываться не по порядку). */
    private const val SETTLE_MS = 15_000L

    private fun wallNow(): Long = nowOverride?.invoke() ?: System.currentTimeMillis()

    /** Текущее время в той же шкале, что breakUntilMs/nightUntil (для таймеров окна). */
    fun nowWallMs(): Long = wallNow()

    /** Один пересчёт; возвращает, через сколько мс следующий. */
    private suspend fun tick(): Long {
        val zone = ZoneId.systemDefault()
        val wall = wallNow()
        val elapsed = SystemClock.elapsedRealtime()
        val m2 = Graph.m2
        val ts = Graph.time

        // R6: надёжные часы
        if (anchor == null) {
            anchor = decodeAnchor(m2.get(M2Settings.CLOCK_ANCHOR))
            lastAliveWall = anchor?.wallMs ?: Long.MIN_VALUE
            // Процесс запущен при погашенном экране: открытое приложение считаем до последней известной точки
            if (lastScreenOnWall == null) lastScreenOnWall = anchor?.wallMs
        }
        val boot = runCatching { android.provider.Settings.Global.getInt(app.contentResolver, android.provider.Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1)
        val step = if (nowOverride != null) {
            ru.atlas404.androidblock.domain.ClockStep(wall, ClockAnchor(wall, elapsed, wall, boot), false)
        } else {
            TrustedClock.advance(anchor, ru.atlas404.androidblock.domain.Now(wall, elapsed), boot)
        }
        anchor = step.anchor
        if (step.changed || elapsed - anchorSavedAt > 30_000) {
            anchorSavedAt = elapsed
            m2.put(M2Settings.CLOCK_ANCHOR, encodeAnchor(step.anchor))
        }
        val trusted = step.trustedMs
        val day = DayCalendar.dayKey(trusted, zone)
        if (step.changed) {
            fold = null
            Graph.events.add(EventType.CLOCK, "изменено время на телефоне: часы ${Instant.ofEpochMilli(wall).atZone(zone).toLocalDateTime()}, надёжное ${Instant.ofEpochMilli(trusted).atZone(zone).toLocalDateTime()}")
            ts.saveDayState(ts.dayState(day).copy(clockChanged = true))
        }

        // R5: новый день
        if (day != currentDay) {
            onNewDay(day)
        }

        // R1: учёт
        val access = usage.hasAccess() || usageOverride != null
        val screenOn = usage.screenOn()
        val drift = wall - trusted
        val dayStart = DayCalendar.dayStartMs(trusted, zone)
        val fromWall = DayCalendar.floorWallMs(dayStart, drift)
        var intervals: List<Interval> = emptyList()
        // Что сейчас на экране — по свёртке с живым хвостом (в fold — только события старше SETTLE_MS, ревью AB-55)
        var liveFg: String? = null
        if (access && usageOverride == null) {
            var f = fold
            // Пересобирать только при настоящем сдвиге начала дня (перевод часов, новый день), а не из-за миллисекунд
            // расхождения настенных и монотонных часов — иначе полная перестройка шла каждые 5 с (CI 07.12, NFR-3)
            if (f == null || kotlin.math.abs(f.fromMs - fromWall) >= TrustedClock.JUMP_MS || elapsed - foldBuiltAt > 10 * 60_000L) {
                f = UsageFold.start(fromWall)
                foldBuiltAt = elapsed
            }
            // События — с суток раньше начала дня: игра, открытая до полуночи, видна в новом дне (G4, ревью M2, п. 2)
            // Система пишет события не строго по времени: «приложение открыто» может появиться в базе позже более
            // свежего события другого источника — курсор уже ушёл вперёд, и запуск терялся до пересборки (CI 07.12, S21,
            // AB-55). Поэтому в свёртку насовсем идут только «отстоявшиеся» события (старше SETTLE_MS), а хвост
            // последних секунд каждый тик перечитывается заново поверх неё.
            val from = if (f.cursorTs == Long.MIN_VALUE) fromWall - 24 * 3_600_000L else f.cursorTs
            val settledTo = wall - SETTLE_MS
            if (settledTo > from) f = UsageFold.feed(f, usage.events(from, settledTo), ignorePkgs, lastAliveWall)
            fold = f
            val tailFrom = if (f.cursorTs == Long.MIN_VALUE) from else f.cursorTs
            val live = UsageFold.feed(f, usage.events(tailFrom, wall + 1_000), ignorePkgs, lastAliveWall)
            liveFg = live.currentPkg
            if (screenOn) lastScreenOnWall = wall
            val exclude = synchronized(overlayIntervals) { overlayIntervals.toList() + listOfNotNull(overlayStart?.let { it..wall }) }
            val statsIntervals = UsageFold.intervals(live, wall, screenOn, exclude, offSinceMs = lastScreenOnWall)
            // FB2-7: рабочие приложения — по наблюдению окна службой спецвозможностей (статистика их не видит)
            val work = workOnlyPkgs
            val both = bothPkgs
            val merged = if (work.isEmpty() && both.isEmpty()) statsIntervals else {
                if (screenOn) ForegroundLog.observe(BlockAccessibilityService.foregroundNow(), wall)
                val seen = UsageFold.feed(UsageFold.start(f.fromMs), ForegroundLog.events(f.fromMs - 24 * 3_600_000L, wall + 1_000), ignorePkgs, lastAliveWall)
                if (seen.currentPkg != null && seen.currentPkg in work) liveFg = seen.currentPkg
                WorkUsage.merge(statsIntervals, UsageFold.intervals(seen, wall, screenOn, exclude, offSinceMs = lastScreenOnWall), work, both)
            }
            intervals = intervalsOverride?.invoke() ?: merged
            val fresh = UsageFold.secondsByPackage(intervals)
            ledger = if (!ledgerFromSaved) {
                ledgerFromSaved = true
                val saved = ts.usage(day)
                Ledger(lastFoldSec = fresh, usedSec = (saved.keys + fresh.keys).associateWith { maxOf(saved[it] ?: 0L, fresh[it] ?: 0L) })
            } else {
                TimeLedger.apply(ledger, fresh)
            }
        } else if (usageOverride != null) {
            ledger = Ledger(usedSec = usageOverride!!.invoke())
            intervals = intervalsOverride?.invoke() ?: emptyList()
        }
        if (!access && !accountingWarned) {
            accountingWarned = true
            Graph.events.add(EventType.USAGE, "учёт времени выключен: нет разрешения «Статистика использования»")
            ts.saveDayState(ts.dayState(day).copy(accountingOk = false))
        }
        if (access) accountingWarned = false
        if (elapsed - usageSavedAt > 30_000 && ledger.usedSec.isNotEmpty()) {
            usageSavedAt = elapsed
            ts.saveUsage(day, ledger.usedSec)
        }

        // Группы (R1–R3, R9)
        val weekday = DayCalendar.weekday(trusted, zone)
        val groupsAll = Graph.groups.all()
        val pkgToGroup = rules.values.filter { it.status == AppStatus.GROUP && it.groupId != null }.associate { it.packageName to it.groupId!! }
        val usedByGroup = Budget.usedByGroup(ledger.usedSec, pkgToGroup)
        val bonuses = ts.bonuses(day)
        val groups = groupsAll.map { g ->
            val id = g.def.id
            val today = GroupToday(
                group = g.def,
                limitMin = g.limitOn(weekday),
                parentBonusMin = bonuses.filter { it.groupId == id && !it.fromPiggy }.sumOf { it.minutes },
                piggyMin = bonuses.filter { it.groupId == id && it.fromPiggy }.sumOf { it.minutes },
                usedSec = usedByGroup[id] ?: 0L,
            )
            GroupNow(today, g.limits, pkgToGroup.filterValues { it == id }.keys.mapNotNull { rules[it]?.label }.sorted())
        }

        // R17: запретные часы (по надёжным часам)
        val nowLocal = Instant.ofEpochMilli(trusted).atZone(zone).toLocalDateTime()
        val st = ts.dayState(day)
        val night = ts.night()
        val waived = if (st.nightWaived) setOf(nowLocal.toLocalDate()) else emptySet()
        val nightUntil = NightHours.activeUntil(night, nowLocal, waived)
        val nightNext = if (nightUntil == null) NightHours.nextStart(night, nowLocal, waived) else null

        // R18: перерыв (интервалы приложений ограничиваемых групп)
        val cfg = m2.breakConfig()
        val restrictedPkgs = pkgToGroup.filter { (_, gid) -> groupsAll.firstOrNull { it.def.id == gid }?.def?.restricted == true }.keys
        val playIntervals = intervals.filter { it.pkg in restrictedPkgs }
        val endedEarly = st.breakEndedEarly.split(',').mapNotNull { it.toLongOrNull() }
        val br = BreakPlan.compute(playIntervals, fold?.fromMs ?: fromWall, wall, cfg, endedEarly)
        val breakUntil = br.activeUntilMs?.takeIf { it > wall }

        val fg = EngineTestHook.foreground?.invoke() ?: if (screenOn) liveFg else null
        val fgGroup = fg?.let { pkgToGroup[it] }?.let { gid -> groups.firstOrNull { it.today.group.id == gid }?.today }
        val secToBreak = if (cfg.enabled && breakUntil == null) BreakPlan.secondsToBreak(br, cfg) else null

        val piggy = ts.piggyBalance()
        val state = TodayState(
            ready = true,
            accountingOn = access,
            day = day,
            date = nowLocal.toLocalDate(),
            weekday = weekday,
            groups = groups,
            pkgToGroup = pkgToGroup,
            piggy = piggy,
            piggyPerTen = m2.piggyPerTen(),
            night = night,
            nightUntil = nightUntil,
            nightWaived = st.nightWaived,
            nightTile = NightHours.tileInterval(night, weekday, nowLocal.hour * 60 + nowLocal.minute),
            breakCfg = cfg,
            breakMessage = m2.breakMessage(),
            breakUntilMs = breakUntil,
            secondsToBreak = secToBreak,
            childName = m2.childName(),
            mascot = Mascot.of(groups.map { it.today }, nightUntil != null),
            foreground = fg,
            parentBonusToday = groups.associate { it.today.group.id to it.today.parentBonusMin },
        )
        _state.value = state

        // FR-14: предупреждения — когда на экране приложение группы (R-4) или свободное, которое ночью закроется (FB4-1)
        val toNight = nightNext?.let { java.time.Duration.between(nowLocal, it).seconds }
        // AB-59: «кого предупредить» — из того же вердикта, что «кого закрыть» (с подставленной ночью): защищённое (R8),
        // даже положенное в группу, и режим «Ограничения сняты» предупреждений не получают (ревью FB4, I-3, P-1)
        val nv = fg?.let { nightVerdict(it) }
        val warnGroup = if (nv != null && !nv.allowed) fgGroup else null
        val fgFree = fgGroup == null && nv != null && nv.reasons == setOf(Reason.NIGHT)
        if ((warnGroup != null || fgFree) && screenOn) {
            val nightSoon = if (toNight != null && nightNext != null) {
                ru.atlas404.androidblock.domain.Upcoming(toNight, nightNext.atZone(zone).toEpochSecond().div(60).toString())
            } else null
            val breakSoon = if (warnGroup != null && warnGroup.group.restricted && secToBreak != null) ru.atlas404.androidblock.domain.Upcoming(secToBreak, (br.count + 1).toString()) else null
            val due = Warnings.due(warnGroup, fgFree, nightSoon, breakSoon, m2.warnFirst(), fired, day)
            for (w in due) {
                fired += w.key
                fired += w.alsoMark
                warn(w, warnGroup, state)
            }
        }

        // Закрыть приложение на экране, если время вышло / начались запретные часы / перерыв
        if (fg != null) {
            val v = verdict(fg)
            if (!v.allowed) _events.tryEmit(EngineEvent.BlockNow(fg))
        }

        return nextDelay(screenOn, fgGroup, toNight, secToBreak, breakUntil?.let { it - wall })
    }

    private fun nextDelay(screenOn: Boolean, fg: GroupToday?, toNight: Long?, toBreak: Long?, breakLeftMs: Long?): Long {
        if (!screenOn) return 30_000L
        var next = 5_000L
        fun consider(sec: Long?) {
            if (sec == null || sec <= 0) return
            // ближайший порог: конец, 1 мин, первое предупреждение
            for (thr in listOf(0L, 60L, 300L)) {
                val d = (sec - thr) * 1000L
                if (d in 1..next) next = d
            }
        }
        if (fg != null) consider(fg.remainingSec)
        consider(toNight)
        consider(toBreak)
        breakLeftMs?.let { if (it in 1..next) next = it }
        return next.coerceAtLeast(300L)
    }

    private suspend fun onNewDay(day: String) {
        val prev = currentDay
        if (prev != null && ledger.usedSec.isNotEmpty()) Graph.time.saveUsage(prev, ledger.usedSec)
        currentDay = day
        fold = null
        ledger = Ledger()
        ledgerFromSaved = false
        fired.clear()
        synchronized(overlayIntervals) { overlayIntervals.clear(); overlayStart = null }
        val ts = Graph.time
        ts.saveDayState(ts.dayState(day).copy(accountingOk = ts.dayState(day).accountingOk && usage.hasAccess()))
        accruePiggy(day)
        ts.trimUsage(LocalDate.parse(day).minusDays(90).toString())
    }

    /** R16: начисление за прошедшие дни, в которые программа работала (R-7), один раз. */
    private suspend fun accruePiggy(today: String) {
        val ts = Graph.time
        val perTen = Graph.m2.piggyPerTen()
        val groupsAll = Graph.groups.all()
        // Правила — из базы, а не из памяти: сразу после старта процесса кэш ещё пуст (ревью M2, п. 5)
        val pkgToGroup = Graph.rules.all().filter { it.status == AppStatus.GROUP && it.groupId != null }.associate { it.packageName to it.groupId!! }
        for (st in ts.daysToAccrue(today)) {
            val d = LocalDate.parse(st.day)
            val wd = d.dayOfWeek.value
            val used = Budget.usedByGroup(ts.usage(st.day), pkgToGroup)
            val bonuses = ts.bonuses(st.day)
            val days = groupsAll.map { g ->
                PiggyDay(g.def, g.limitOn(wd), bonuses.filter { it.groupId == g.def.id && !it.fromPiggy }.sumOf { it.minutes }, used[g.def.id] ?: 0L)
            }
            val add = Piggy.accrual(days, perTen, st.accountingOk)
            ts.accruePiggy(st.day, add, "не потратил время")
        }
    }

    // ---- решения для службы спецвозможности

    /** Вердикт для приложения на экране (R-5): все причины сразу. */
    fun verdict(pkg: String): Verdict {
        val s = _state.value
        val active = ::app.isInitialized && ParentModeRepo.isActive(app)
        val nightMs = s.nightUntil?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
        return Verdicts.of(
            VerdictInput(
                pkg = pkg,
                protected = protectedPkgs,
                blocked = blocked,
                pkgToGroup = s.pkgToGroup,
                groups = s.groups.associate { it.today.group.id to it.today },
                nightUntilMs = nightMs,
                breakUntilMs = s.breakUntilMs,
                parentMode = active,
                launchable = launchablePkgs,
            ),
        )
    }

    /** Вердикт для [pkg], как если бы сейчас шли запретные часы: что из него закроется (FB4-1, AB-59). */
    private fun nightVerdict(pkg: String): Verdict {
        val s = _state.value
        val active = ::app.isInitialized && ParentModeRepo.isActive(app)
        return Verdicts.of(
            VerdictInput(
                pkg = pkg,
                protected = protectedPkgs,
                blocked = blocked,
                pkgToGroup = s.pkgToGroup,
                groups = s.groups.associate { it.today.group.id to it.today },
                nightUntilMs = Long.MAX_VALUE,
                breakUntilMs = null,
                parentMode = active,
                launchable = launchablePkgs,
            ),
        )
    }

    /** Тексты окна по времени (FR-15, макет M2). null — причина не про время (запрещено — прежнее окно). */
    fun blockInfo(pkg: String, v: Verdict): BlockInfo? {
        val s = _state.value
        val main = v.main ?: return null
        if (main == Reason.FORBIDDEN) return null
        val g = s.group(v.groupId)?.today
        val name = g?.group?.name ?: ""
        val nightText = s.nightUntil?.let { "Из копилки можно взять с ${TimeText.hhmm(it.toLocalTime())}" }
        val whyNot = when {
            Reason.NIGHT in v.reasons -> nightText ?: "Сейчас запретные часы"
            Reason.BREAK in v.reasons -> "Сейчас перерыв"
            else -> null
        }
        val kind: BlockKind
        val title: String
        val again: String
        val detail: String
        val sticker: String
        when (main) {
            Reason.TIME_UP -> {
                kind = BlockKind.TIME_UP
                title = "$name: время на сегодня закончилось"
                again = "Можно снова: завтра"
                detail = "Сегодня: ${TimeText.minutes((g!!.usedSec / 60).toInt())} из ${TimeText.minutes(g.givenMin)}"
                sticker = "048"
            }
            Reason.CLOSED_TODAY -> {
                kind = BlockKind.CLOSED_TODAY
                title = "$name: сегодня нельзя"
                again = "Можно снова: завтра в 00:00"
                detail = "По ${WEEKDAY_DATIVE[s.weekday - 1]} «$name» закрыты"
                sticker = "048"
            }
            Reason.NIGHT -> {
                kind = BlockKind.NIGHT
                title = "Сейчас нельзя"
                again = "Можно снова в ${s.nightUntil?.let { TimeText.hhmm(it.toLocalTime()) } ?: ""}"
                detail = nightTodayText(s) ?: "Запретные часы"
                sticker = "104"
            }
            else -> {
                kind = BlockKind.BREAK
                title = "Перерыв на отдых"
                again = "Можно снова в ${s.breakUntilMs?.let { TimeText.hhmm(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime()) } ?: ""}"
                detail = ""
                sticker = "031"
            }
        }
        // R-5: «можно снова» — самое позднее из причин (время вышло + запретные часы до 07:00 → «завтра в 07:00»)
        val tomorrow = s.date.plusDays(1)
        val nightEnd = if (Reason.NIGHT in v.reasons) s.nightUntil else null
        val againFinal = when {
            (kind == BlockKind.TIME_UP || kind == BlockKind.CLOSED_TODAY) && nightEnd != null && nightEnd.isAfter(tomorrow.atStartOfDay()) ->
                "Можно снова: завтра в ${TimeText.hhmm(nightEnd.toLocalTime())}"
            kind == BlockKind.BREAK && nightEnd != null -> "Можно снова в ${TimeText.hhmm(nightEnd.toLocalTime())}"
            else -> again
        }
        return BlockInfo(
            kind = kind, pkg = pkg, title = title, again = againFinal, detail = detail, sticker = sticker,
            hasNight = Reason.NIGHT in v.reasons, hasBreak = Reason.BREAK in v.reasons,
            groupId = g?.group?.id, groupName = name, piggyBalance = s.piggy,
            piggyHelps = v.piggyHelps && g?.group?.restricted == true,
            piggyWhyNot = when {
                g?.group?.restricted == false -> "Копилка — только для игр и соцсетей"
                Reason.CLOSED_TODAY in v.reasons -> "Сегодня «$name» закрыты — время добавит только родитель"
                else -> whyNot
            },
            bonusHelps = v.bonusHelps,
            breakUntilMs = s.breakUntilMs, breakMessage = if (kind == BlockKind.BREAK) s.breakMessage else null,
        )
    }

    /** «Нельзя с 21:00 до 07:00» на сегодня, «Сегодня запрет снят» или null. */
    fun nightTodayText(s: TodayState): String? {
        if (s.nightWaived) return "Сегодня запрет снят"
        val list = NightHours.todayIntervals(s.night, s.weekday)
        if (list.isEmpty()) return null
        return list.joinToString(", ") { "Нельзя с ${hm(it.startMin)} до ${hm(it.endMin)}" }
    }

    fun hm(min: Int): String = TimeText.hhmm(LocalTime.of((min / 60) % 24, min % 60))

    private val WEEKDAY_DATIVE = listOf("понедельникам", "вторникам", "средам", "четвергам", "пятницам", "субботам", "воскресеньям")

    // ---- действия (окна, экран ребёнка, родитель)

    /** Бонус родителя (R9). false — группы нет (экран не пишет «Добавлено»). */
    suspend fun addBonus(groupId: Long, minutes: Int): Boolean {
        val s = _state.value
        val name = s.group(groupId)?.today?.group?.name ?: Graph.groups.all().firstOrNull { it.def.id == groupId }?.def?.name ?: return false
        Graph.time.addParentBonus(s.day, groupId, name, minutes)
        recompute()
        _events.tryEmit(EngineEvent.Added("Добавлено ${TimeText.minuteWord(minutes)}"))
        return true
    }

    /** R16: проверка — в domain (Piggy.canTake); здесь запись. Возвращает текст причины отказа или null. */
    suspend fun takePiggy(groupId: Long, minutes: Int): String? {
        recompute()
        val s = _state.value
        val g = s.group(groupId)?.today ?: return "Нет такой группы"
        if (g.limitMin == 0) return "Сегодня «${g.group.name}» закрыты — время добавит только родитель"
        val nightMs = s.nightUntil?.atZone(ZoneId.systemDefault())?.toInstant()?.toEpochMilli()
        return when (val r = Piggy.canTake(minutes, s.piggy, g.group, nightMs, s.breakUntilMs)) {
            Piggy.Take.Ok -> {
                if (!Graph.time.takeFromPiggy(s.day, groupId, g.group.name, minutes)) return "В копилке столько нет"
                recompute()
                _events.tryEmit(EngineEvent.Added("Добавлено ${TimeText.minuteWord(minutes)}"))
                null
            }
            is Piggy.Take.NotEnough -> "В копилке только ${TimeText.minutes(r.balance)}"
            is Piggy.Take.Night -> "Сейчас запретные часы"
            Piggy.Take.Break -> "Сейчас перерыв"
            Piggy.Take.WrongGroup -> "Копилка — только для игр и соцсетей"
        }
    }

    // Под тем же замком, что пересчёт: tick тоже пишет состояние дня (ревью M2, п. 15)
    suspend fun waiveNight() {
        kotlinx.coroutines.withContext(Dispatchers.Default) { lock.withLock { Graph.time.waiveNightToday(_state.value.day) } }
        recompute()
    }

    suspend fun endBreak() {
        kotlinx.coroutines.withContext(Dispatchers.Default) { lock.withLock { Graph.time.endBreakEarly(_state.value.day, wallNow()) } }
        recompute()
    }

    // ---- предупреждения

    /** [g] = null — свободное приложение вне групп (FB4-1): бывает только предупреждение о ночи. */
    private fun warn(w: Warning, g: GroupToday?, s: TodayState) {
        Graph.events.let { log -> scope.launch { log.add(EventType.LIMIT, "предупреждение: ${w.kind} ${w.thresholdMin} мин (${g?.group?.name ?: "свободное приложение"})") } }
        if (w.thresholdMin == 1) {
            _events.tryEmit(EngineEvent.LastMinute(w, g?.group?.name, g != null && w.kind == WarnKind.LIMIT && g.group.restricted && g.limitMin > 0 && s.piggy > 0 && s.nightUntil == null && s.breakUntilMs == null))
            return
        }
        val text = when (w.kind) {
            WarnKind.LIMIT -> "${g?.group?.name}: через ${TimeText.minuteWord(w.thresholdMin)} время закончится" to "Сохрани игру"
            WarnKind.NIGHT -> "Через ${TimeText.minuteWord(w.thresholdMin)} начнутся запретные часы" to "Сохрани игру"
            WarnKind.BREAK -> "Через ${TimeText.minuteWord(w.thresholdMin)} перерыв на ${TimeText.minutes(s.breakCfg.restMin)}" to "Сохрани игру"
        }
        Notifications.warning(app, text.first, text.second)
    }

    // ---- надёжные часы: сохранение

    private fun encodeAnchor(a: ClockAnchor) = "${a.wallMs},${a.elapsedMs},${a.trustedMs},${a.boot}"
    private fun decodeAnchor(raw: String?): ClockAnchor? {
        val p = raw?.split(',')?.mapNotNull { it.toLongOrNull() } ?: return null
        return when (p.size) {
            3 -> ClockAnchor(p[0], p[1], p[2])
            4 -> ClockAnchor(p[0], p[1], p[2], p[3].toInt())
            else -> null
        }
    }

    /** Для S-сценариев: сбросить накопленное (после подмены учёта). */
    fun resetForTest() {
        currentDay = null
        fold = null
        ledger = Ledger()
        ledgerFromSaved = false
        fired.clear()
        anchor = null
        lastScreenOnWall = null
        lastAliveWall = Long.MIN_VALUE
        synchronized(overlayIntervals) { overlayIntervals.clear(); overlayStart = null }
    }

    @Suppress("unused")
    private fun groupDefOf(id: Long): GroupDef? = _state.value.group(id)?.today?.group
}
