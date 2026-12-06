package ru.atlas404.androidblock.data

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import ru.atlas404.androidblock.domain.BreakConfig
import ru.atlas404.androidblock.domain.GroupDef
import ru.atlas404.androidblock.domain.GroupKind
import ru.atlas404.androidblock.domain.NightInterval

/** Группа с лимитами по дням недели (индекс 0 — понедельник … 6 — воскресенье). */
data class GroupWithLimits(val def: GroupDef, val sort: Int, val limits: List<Int>) {
    fun limitOn(weekday: Int): Int = limits.getOrElse(weekday - 1) { 0 }
}

/** Группы и лимиты (FR-3, R-9 плана M2). */
class GroupStore(private val db: AppDatabase, private val log: EventLog) {
    private val dao = db.groups()

    fun observe(): Flow<List<GroupWithLimits>> =
        combine(dao.observeGroups(), dao.observeLimits()) { gs, ls -> join(gs, ls) }

    suspend fun all(): List<GroupWithLimits> = join(dao.groups(), dao.limits())

    private fun join(gs: List<GroupEntity>, ls: List<GroupLimit>): List<GroupWithLimits> {
        val byGroup = ls.groupBy { it.groupId }
        return gs.map { g ->
            val m = byGroup[g.id].orEmpty().associate { it.weekday to it.minutes }
            GroupWithLimits(GroupDef(g.id, g.name, kindOf(g.kind)), g.sort, (1..7).map { m[it] ?: 0 })
        }
    }

    /**
     * Стартовые группы (решение заказчицы 05.12.2026, лимиты по умолчанию — R-9 плана M2):
     * «Игры» Пн–Пт 1 ч, Сб–Вс 2 ч; «Соцсети» Пн–Пт 45 мин, Сб–Вс 1 ч 30 мин; «Учёба» 2 ч каждый день.
     * Только если групп ещё нет (новая установка или обновление с 0.1.x).
     */
    suspend fun ensureDefaults(): Boolean = db.withTransaction {
        if (dao.groups().isNotEmpty()) return@withTransaction false
        val defaults = listOf(
            Triple("Игры", GroupKind.GAMES, listOf(60, 60, 60, 60, 60, 120, 120)),
            Triple("Соцсети", GroupKind.SOCIAL, listOf(45, 45, 45, 45, 45, 90, 90)),
            Triple("Учёба", GroupKind.STUDY, List(7) { 120 }),
        )
        defaults.forEachIndexed { i, (name, kind, mins) ->
            val id = dao.insertGroup(GroupEntity(name = name, kind = kind.name, sort = i))
            dao.upsertLimits(mins.mapIndexed { d, m -> GroupLimit(id, d + 1, m) })
        }
        true
    }

    suspend fun create(name: String): Long {
        val sort = (dao.groups().maxOfOrNull { it.sort } ?: 0) + 1
        val id = dao.insertGroup(GroupEntity(name = name.trim(), kind = GroupKind.CUSTOM.name, sort = sort))
        dao.upsertLimits((1..7).map { GroupLimit(id, it, 60) })
        log.add(EventType.LIMIT, "новая группа «${name.trim()}»")
        return id
    }

    suspend fun save(id: Long, name: String, limits: List<Int>) {
        val g = dao.groups().firstOrNull { it.id == id } ?: return
        db.withTransaction {
            dao.updateGroup(g.copy(name = name.trim().ifEmpty { g.name }))
            dao.upsertLimits(limits.take(7).mapIndexed { d, m -> GroupLimit(id, d + 1, m.coerceIn(0, 24 * 60)) })
        }
        log.add(EventType.LIMIT, "«${name.trim()}»: ${limits.joinToString(" ")} мин (Пн…Вс)")
    }

    /** Удалить группу: её приложения становятся свободными. «Игры», «Соцсети», «Учёбу» удалить можно — как любую. */
    suspend fun delete(id: Long) {
        val g = dao.groups().firstOrNull { it.id == id } ?: return
        db.withTransaction {
            db.rules().freeGroup(id)
            dao.deleteLimits(id)
            dao.deleteGroup(id)
        }
        log.add(EventType.LIMIT, "группа «${g.name}» удалена")
    }

    companion object {
        fun kindOf(raw: String): GroupKind = runCatching { GroupKind.valueOf(raw) }.getOrDefault(GroupKind.CUSTOM)
    }
}

/** Настройки M2 (таблица settings, ключ-значение). */
class M2Settings(private val dao: SettingDao) {
    companion object {
        const val CHILD_NAME = "child_name"
        const val WARN_FIRST = "warn_first_min"
        const val BREAK_ON = "break_on"
        const val BREAK_PLAY = "break_play_min"
        const val BREAK_REST = "break_rest_min"
        const val BREAK_MSG = "break_message"
        const val PIGGY_PER_TEN = "piggy_per_ten"
        const val AUTOGROUP_DONE = "m2_autogroup_done"
        const val CLOCK_ANCHOR = "clock_anchor"
        const val MESSENGERS_IN_SOCIAL = "messengers_in_social"
        const val DEFAULT_BREAK_MSG = "Разомнись, попей воды, посмотри в окно"
    }

    fun observeChildName(): Flow<String> = dao.observe(CHILD_NAME).map { it.orEmpty() }
    suspend fun childName(): String = dao.get(CHILD_NAME).orEmpty()
    suspend fun setChildName(v: String) = dao.put(Setting(CHILD_NAME, v.trim().take(30)))

    fun observeWarnFirst(): Flow<Int> = dao.observe(WARN_FIRST).map { parseWarn(it) }
    suspend fun warnFirst(): Int = parseWarn(dao.get(WARN_FIRST))
    suspend fun setWarnFirst(m: Int) = dao.put(Setting(WARN_FIRST, m.coerceIn(1, 15).toString()))
    private fun parseWarn(v: String?) = v?.toIntOrNull()?.coerceIn(1, 15) ?: 5

    fun observeBreak(): Flow<Pair<BreakConfig, String>> =
        combine(dao.observe(BREAK_ON), dao.observe(BREAK_PLAY), dao.observe(BREAK_REST), dao.observe(BREAK_MSG)) { on, play, rest, msg ->
            breakOf(on, play, rest) to (msg?.takeIf { it.isNotBlank() } ?: DEFAULT_BREAK_MSG)
        }

    suspend fun breakConfig(): BreakConfig = breakOf(dao.get(BREAK_ON), dao.get(BREAK_PLAY), dao.get(BREAK_REST))
    suspend fun breakMessage(): String = dao.get(BREAK_MSG)?.takeIf { it.isNotBlank() } ?: DEFAULT_BREAK_MSG

    /** Перерыв по умолчанию включён: 45 мин игры → 15 мин отдыха (согласованное предложение 6, R-9). */
    private fun breakOf(on: String?, play: String?, rest: String?) = BreakConfig(
        enabled = on != "0",
        playMin = play?.toIntOrNull()?.coerceIn(15, 240) ?: 45,
        restMin = rest?.toIntOrNull()?.coerceIn(5, 60) ?: 15,
    )

    suspend fun saveBreak(cfg: BreakConfig, message: String) {
        dao.put(Setting(BREAK_ON, if (cfg.enabled) "1" else "0"))
        dao.put(Setting(BREAK_PLAY, cfg.playMin.coerceIn(15, 240).toString()))
        dao.put(Setting(BREAK_REST, cfg.restMin.coerceIn(5, 60).toString()))
        dao.put(Setting(BREAK_MSG, message.trim().take(120)))
    }

    fun observePiggyPerTen(): Flow<Int> = dao.observe(PIGGY_PER_TEN).map { parsePerTen(it) }
    suspend fun piggyPerTen(): Int = parsePerTen(dao.get(PIGGY_PER_TEN))
    suspend fun setPiggyPerTen(n: Int) = dao.put(Setting(PIGGY_PER_TEN, n.coerceIn(0, 10).toString()))
    private fun parsePerTen(v: String?) = v?.toIntOrNull()?.coerceIn(0, 10) ?: 5

    suspend fun get(key: String): String? = dao.get(key)
    suspend fun put(key: String, value: String) = dao.put(Setting(key, value))
}

/** Бонусы, копилка, запретные часы, состояние и учёт дня. */
class TimeStore(private val db: AppDatabase, private val log: EventLog) {
    private val dao = db.time()

    // ---- бонусы (R9) и копилка (R16)
    suspend fun bonuses(day: String) = dao.bonuses(day)
    fun observeBonuses(day: String) = dao.observeBonuses(day)

    suspend fun addParentBonus(day: String, groupId: Long, groupName: String, minutes: Int) {
        dao.insertBonus(BonusEntity(day = day, groupId = groupId, minutes = minutes, fromPiggy = false, createdAt = System.currentTimeMillis()))
        log.add(EventType.BONUS, "бонус +$minutes, $groupName")
    }

    /** Ребёнок взял из копилки: трата в копилке + бонус «из копилки» на сегодня. Одной транзакцией. */
    /** Баланс проверяется внутри той же транзакции: двойное касание не уводит копилку в минус (ревью M2, п. 4). */
    suspend fun takeFromPiggy(day: String, groupId: Long, groupName: String, minutes: Int): Boolean {
        val ok = db.withTransaction {
            if (minutes <= 0 || dao.piggyBalance() < minutes) return@withTransaction false
            val now = System.currentTimeMillis()
            dao.insertPiggy(PiggyEntity(ts = now, day = day, minutes = -minutes, kind = PiggyKind.TAKE, groupId = groupId, note = groupName))
            dao.insertBonus(BonusEntity(day = day, groupId = groupId, minutes = minutes, fromPiggy = true, createdAt = now))
            true
        }
        if (ok) log.add(EventType.PIGGY, "взял из копилки $minutes мин в «$groupName»")
        return ok
    }

    suspend fun accruePiggy(day: String, minutes: Int, note: String) {
        db.withTransaction {
            if (minutes > 0) {
                dao.insertPiggy(PiggyEntity(ts = System.currentTimeMillis(), day = day, minutes = minutes, kind = PiggyKind.AUTO, groupId = null, note = note))
            }
            val st = dao.dayState(day) ?: emptyDay(day)
            dao.upsertDayState(st.copy(accrued = true))
        }
        if (minutes > 0) log.add(EventType.PIGGY, "в копилку +$minutes мин за $day ($note)")
    }

    suspend fun piggyBalance() = dao.piggyBalance()
    fun observePiggyBalance() = dao.observePiggyBalance()
    fun observePiggyHistory(limit: Int = 30) = dao.observePiggyHistory(limit)

    // ---- запретные часы (R17)
    fun observeNight(): Flow<List<NightInterval>> = dao.observeNight().map { l -> l.map { NightInterval(it.weekday, it.startMin, it.endMin) } }
    suspend fun night(): List<NightInterval> = dao.night().map { NightInterval(it.weekday, it.startMin, it.endMin) }

    suspend fun saveNight(list: List<NightInterval>) {
        db.withTransaction {
            dao.clearNight()
            dao.insertNight(list.map { NightEntity(weekday = it.weekday, startMin = it.startMin, endMin = it.endMin) })
        }
        log.add(EventType.NIGHT, "запретные часы изменены: ${list.size} интерв.")
    }

    // ---- состояние дня
    suspend fun dayState(day: String): DayState = dao.dayState(day) ?: emptyDay(day)
    fun observeDayState(day: String): Flow<DayState> = dao.observeDayState(day).map { it ?: emptyDay(day) }
    suspend fun saveDayState(s: DayState) = dao.upsertDayState(s)
    suspend fun daysToAccrue(today: String) = dao.daysToAccrue(today)

    suspend fun waiveNightToday(day: String) {
        dao.upsertDayState(dayState(day).copy(nightWaived = true))
        log.add(EventType.NIGHT, "сегодня запретные часы не действуют")
    }

    suspend fun endBreakEarly(day: String, atMs: Long) {
        val st = dayState(day)
        val list = (st.breakEndedEarly.split(',').filter { it.isNotBlank() } + atMs.toString()).joinToString(",")
        dao.upsertDayState(st.copy(breakEndedEarly = list))
        log.add(EventType.BREAK, "перерыв закончен родителем")
    }

    // ---- учёт дня
    suspend fun saveUsage(day: String, secondsByPkg: Map<String, Long>) =
        dao.upsertUsage(secondsByPkg.map { (p, s) -> UsageDay(day, p, s) })

    suspend fun usage(day: String): Map<String, Long> = dao.usage(day).associate { it.pkg to it.seconds }

    /** Учёт хранится 90 дней (FR-7). */
    suspend fun trimUsage(beforeDay: String) = dao.deleteUsageBefore(beforeDay)

    companion object {
        fun emptyDay(day: String) = DayState(day, accrued = false, nightWaived = false, breakEndedEarly = "", accountingOk = true, clockChanged = false)
    }
}

/** Сообщения от родителя (FR-17). */
class MessageStore(private val dao: MessageDao, private val log: EventLog) {
    suspend fun send(text: String, sticker: String?) {
        dao.insert(ParentMessage(createdAt = System.currentTimeMillis(), text = text.trim().take(300), sticker = sticker, shownAt = null, ackAt = null))
        log.add(EventType.MESSAGE, "сообщение: «${text.trim().take(60)}»")
    }

    suspend fun pending(): ParentMessage? = dao.pending()
    fun observeRecent(limit: Int = 5) = dao.observeRecent(limit)

    suspend fun markShown(m: ParentMessage) {
        if (m.shownAt == null) dao.update(m.copy(shownAt = System.currentTimeMillis()))
    }

    suspend fun ack(m: ParentMessage) {
        val now = System.currentTimeMillis()
        dao.update(m.copy(shownAt = m.shownAt ?: now, ackAt = now))
        log.add(EventType.MESSAGE, "«Понял»: «${m.text.take(60)}»")
    }
}
