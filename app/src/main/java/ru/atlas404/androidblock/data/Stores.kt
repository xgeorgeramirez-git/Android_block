package ru.atlas404.androidblock.data

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ru.atlas404.androidblock.domain.LockoutState
import ru.atlas404.androidblock.domain.Now
import ru.atlas404.androidblock.domain.PinLockout
import ru.atlas404.androidblock.domain.SecretHasher

fun nowPoint() = Now(System.currentTimeMillis(), SystemClock.elapsedRealtime())

/** Журнал событий. */
class EventLog(private val dao: EventDao) {
    suspend fun add(type: String, details: String = "") =
        dao.insert(EventEntry(ts = System.currentTimeMillis(), type = type, details = details))

    suspend fun recent(limit: Int = 50) = dao.recent(limit)

    suspend fun clearAll() = dao.clearAll()
}

/** Правила приложений. */
class RuleStore(private val dao: RuleDao, private val log: EventLog) {
    fun observeBlocked(): Flow<Set<String>> = dao.observeBlocked().map { it.toSet() }
    fun observeAll(): Flow<Map<String, AppRule>> = dao.observeAll().map { list -> list.associateBy { it.packageName } }

    suspend fun setStatus(packageName: String, label: String, status: String) {
        dao.upsert(AppRule(packageName, label, status))
        log.add(EventType.RULE_CHANGED, "$label: $status")
    }

    /** Приложение в группу (статус GROUP). auto — автораспределение по категории (R12), без записи «изменено мамой». */
    suspend fun setGroup(packageName: String, label: String, groupId: Long, groupName: String, auto: Boolean = false) {
        dao.upsert(AppRule(packageName, label, AppStatus.GROUP, groupId))
        log.add(EventType.RULE_CHANGED, "$label: ${if (auto) "сама в" else "в группу"} «$groupName»")
    }

    suspend fun all(): List<AppRule> = dao.all()
}

/** Результат попытки PIN. */
sealed interface PinResult {
    data object Ok : PinResult
    data class Wrong(val attemptsLeft: Int, val lockedMs: Long) : PinResult
    data class Locked(val remainingMs: Long) : PinResult
}

/**
 * PIN, код восстановления, попытки (R10, R11), прогресс мастера.
 * Секреты — только хешами; хеширование — не на главном потоке.
 */
class SecurityStore(private val dao: SettingDao, private val log: EventLog) {
    private companion object {
        const val PIN_HASH = "pin_hash"
        const val RECOVERY_HASH = "recovery_hash"
        const val LOCKOUT = "pin_lockout"
        const val SETUP_DONE = "setup_done"
        const val WIZARD_STEP = "wizard_step"
        const val ACK_PREFIX = "ack_"
    }

    suspend fun isSetUp(): Boolean = dao.get(SETUP_DONE) == "1"
    fun observeSetUp(): Flow<Boolean> = dao.observe(SETUP_DONE).map { it == "1" }

    suspend fun wizardStep(): Int = dao.get(WIZARD_STEP)?.toIntOrNull() ?: 0
    suspend fun setWizardStep(step: Int) = dao.put(Setting(WIZARD_STEP, step.toString()))

    suspend fun markSetUpDone() = dao.put(Setting(SETUP_DONE, "1"))

    /** Сохраняет PIN и код восстановления вместе — после шага «Я записала код». */
    suspend fun saveSecrets(pin: String, recoveryNormalized: String) {
        val pinHash = withContext(Dispatchers.Default) { SecretHasher.create(pin) }
        val recHash = withContext(Dispatchers.Default) { SecretHasher.create(recoveryNormalized) }
        dao.put(Setting(PIN_HASH, pinHash))
        dao.put(Setting(RECOVERY_HASH, recHash))
        saveLockout(LockoutState())
    }

    suspend fun lockout(): LockoutState = decodeLockout(dao.get(LOCKOUT))
    private suspend fun saveLockout(s: LockoutState) =
        dao.put(Setting(LOCKOUT, "${s.failures},${s.lockStartWallMs},${s.lockStartElapsedMs},${s.lockDurationMs}"))

    suspend fun remainingLockMs(): Long = PinLockout.remainingLockMs(lockout(), nowPoint())

    /** Чтение-изменение-запись попыток — под замком: два быстрых нажатия не теряют попытку. */
    private val attempts = Mutex()

    suspend fun checkPin(pin: String): PinResult = attempts.withLock { checkSecret(PIN_HASH, pin, EventType.PIN_FAIL) }

    /** R11 + R10: код восстановления под тем же лимитом попыток, что и PIN. */
    suspend fun checkRecovery(normalized: String): PinResult =
        attempts.withLock { checkSecret(RECOVERY_HASH, normalized, EventType.RECOVERY_FAIL) }

    private suspend fun checkSecret(key: String, secret: String, failEvent: String): PinResult {
        val state = lockout()
        val now = nowPoint()
        val remaining = PinLockout.remainingLockMs(state, now)
        if (remaining > 0) return PinResult.Locked(remaining)
        val stored = dao.get(key) ?: return PinResult.Wrong(PinLockout.attemptsLeft(state), 0)
        val t0 = SystemClock.elapsedRealtime()
        val ok = withContext(Dispatchers.Default) { SecretHasher.verify(secret, stored) }
        val took = SystemClock.elapsedRealtime() - t0
        ru.atlas404.androidblock.DebugLog.i("проверка секрета: $took мс")
        // Заказчица 06.12.2026: «долго, но пускает» (Xiaomi) — время проверки в журнал, чтобы видеть на телефоне
        log.add(EventType.PIN_TIME, "проверка ${if (key == PIN_HASH) "PIN" else "кода восстановления"}: $took мс")
        return if (ok) {
            saveLockout(PinLockout.onSuccess())
            PinResult.Ok
        } else {
            val next = PinLockout.onFailure(state, now)
            saveLockout(next)
            log.add(failEvent)
            PinResult.Wrong(PinLockout.attemptsLeft(next), PinLockout.remainingLockMs(next, now))
        }
    }

    suspend fun setPin(pin: String, event: String) {
        val hash = withContext(Dispatchers.Default) { SecretHasher.create(pin) }
        dao.put(Setting(PIN_HASH, hash))
        saveLockout(LockoutState())
        log.add(event)
    }

    /** Ручные отметки мастера («Я сделала» для автозапуска и закрепления). */
    suspend fun ack(key: String): Boolean = dao.get(ACK_PREFIX + key) == "1"
    suspend fun setAck(key: String) = dao.put(Setting(ACK_PREFIX + key, "1"))

    suspend fun getRaw(key: String) = dao.get(key)
    suspend fun putRaw(key: String, value: String) = dao.put(Setting(key, value))
}

internal fun decodeLockout(raw: String?): LockoutState {
    val p = raw?.split(",")?.mapNotNull { it.toLongOrNull() } ?: return LockoutState()
    if (p.size != 4) return LockoutState()
    return LockoutState(p[0].toInt(), p[1], p[2], p[3])
}
