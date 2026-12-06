package ru.atlas404.androidblock.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.atlas404.androidblock.Graph
import ru.atlas404.androidblock.control.LaunchableApp
import ru.atlas404.androidblock.control.ParentModeRepo
import ru.atlas404.androidblock.control.SystemPackages
import ru.atlas404.androidblock.data.AppStatus
import ru.atlas404.androidblock.data.EventType
import ru.atlas404.androidblock.data.PinResult
import ru.atlas404.androidblock.domain.PinPolicy
import ru.atlas404.androidblock.domain.PinProblem
import ru.atlas404.androidblock.domain.RecoveryCode

sealed interface Screen {
    data object Loading : Screen
    data object Wizard : Screen
    data object Pin : Screen
    data object Recovery : Screen
    data object Home : Screen
    /** M2 (FR-13): «Моё время» — экран ребёнка без PIN, программа открывается на нём. */
    data object Child : Screen
}

/** Шаги мастера (FR-1). Номер шага хранится — мастер можно прервать и продолжить. */
object WizardStep {
    const val WELCOME = 0
    const val PIN = 1
    const val PIN_REPEAT = 2
    const val RECOVERY = 3
    const val PERMISSIONS = 4
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val security get() = Graph.security

    private val _screen = MutableStateFlow<Screen>(Screen.Loading)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val _wizardStep = MutableStateFlow(WizardStep.WELCOME)
    val wizardStep: StateFlow<Int> = _wizardStep.asStateFlow()

    /** Черновик PIN держится только в памяти до шага «Я записала код». */
    private var pinDraft: String? = null
    private val _recoveryCode = MutableStateFlow<String?>(null)
    val recoveryCode: StateFlow<String?> = _recoveryCode.asStateFlow()

    private val _apps = MutableStateFlow<List<LaunchableApp>?>(null)
    val apps: StateFlow<List<LaunchableApp>?> = _apps.asStateFlow()
    private val _protected = MutableStateFlow<Set<String>>(emptySet())
    val protectedApps: StateFlow<Set<String>> = _protected.asStateFlow()
    val rules by lazy { Graph.rules.observeAll() }

    /** Мама ушла в системные настройки из программы — короткое окно без повторного PIN. */
    private var keepSessionUntil = 0L

    init {
        Graph.init(app)
        viewModelScope.launch {
            if (security.isSetUp()) {
                _screen.value = if (parentUnlockPending) Screen.Pin else Screen.Child
            } else {
                val saved = security.wizardStep()
                _wizardStep.value = if (saved >= WizardStep.PERMISSIONS) WizardStep.PERMISSIONS else WizardStep.WELCOME
                _screen.value = Screen.Wizard
            }
        }
    }

    // ---------- Сессия ----------

    /** Программа снова на экране: окно «без PIN» после системных настроек закрывается. */
    fun onForeground() {
        // Окно «без PIN» после системных настроек — 5 минут; вернулись позже — снова PIN
        // (раньше окно лишь сбрасывалось, и экран оставался открытым — ревью 0.1.10, P1)
        val s = _screen.value
        if (keepSessionUntil != 0L && SystemClock.elapsedRealtime() > keepSessionUntil && (s == Screen.Home || s == Screen.Recovery)) {
            _screen.value = Screen.Child
        }
        keepSessionUntil = 0
        leavingToExternal = false
    }

    /**
     * FB-14: программа ушла на свой системный экран (настройки, окно администратора, «Поделиться») —
     * её задачу не убирать, чтобы «Назад» вернул в программу. В остальных случаях при уходе задача
     * программы удаляется из недавних (MainActivity.onStop).
     */
    @Volatile var leavingToExternal = false
        private set

    fun expectReturnFromExternal() {
        leavingToExternal = true
    }

    fun expectReturnFromSettings() {
        leavingToExternal = true
        keepSessionUntil = SystemClock.elapsedRealtime() + 5 * 60_000
        // R14: мама ушла в системные настройки из программы — Настройки не должны закрываться
        ParentModeRepo.start(getApplication(), "переход в настройки из Android_block")
    }

    /** Пришли с окна «Нужен PIN»: после верного PIN — режим «Ограничения сняты». */
    @Volatile private var parentUnlockPending = false

    fun requestParentUnlock() {
        parentUnlockPending = true
        if (_screen.value == Screen.Home || _screen.value == Screen.Child) {
            _screen.value = Screen.Pin
        }
    }

    fun startParentMode() = ParentModeRepo.start(getApplication(), "кнопка в Настройках Android_block")
    fun stopParentMode() = ParentModeRepo.stop(getApplication())

    /** Программа ушла в фон: снова нужен PIN (кроме возврата из системных настроек). */
    fun onBackground() {
        val s = _screen.value
        if ((s == Screen.Home || s == Screen.Recovery) && SystemClock.elapsedRealtime() > keepSessionUntil) {
            _screen.value = Screen.Child
        }
    }

    /** «Выйти» у родителя — снова «Моё время». */
    fun lock() {
        _screen.value = Screen.Child
    }

    /** «Настройки (родитель)» на «Моём времени» — ввод PIN. */
    fun toParent() {
        _screen.value = Screen.Pin
    }

    /** «Назад» с ввода PIN — снова «Моё время». */
    fun toChild() {
        _screen.value = Screen.Child
    }

    // ---------- Мастер ----------

    fun wizardGo(step: Int) {
        _wizardStep.value = step
    }

    /** Шаг PIN: null — подходит, иначе причина. */
    fun wizardSetPin(pin: String): PinProblem? {
        PinPolicy.validate(pin)?.let { return it }
        pinDraft = pin
        _wizardStep.value = WizardStep.PIN_REPEAT
        return null
    }

    /** false — не совпал, мастер возвращается к вводу PIN. */
    fun wizardRepeatPin(pin: String): Boolean {
        if (pin != pinDraft) {
            pinDraft = null
            _wizardStep.value = WizardStep.PIN
            return false
        }
        _recoveryCode.value = RecoveryCode.generate()
        _wizardStep.value = WizardStep.RECOVERY
        return true
    }

    fun wizardConfirmRecovery() {
        val pin = pinDraft ?: return wizardGo(WizardStep.PIN)
        val code = _recoveryCode.value?.let(RecoveryCode::normalize) ?: return wizardGo(WizardStep.PIN)
        viewModelScope.launch {
            security.saveSecrets(pin, code)
            security.setWizardStep(WizardStep.PERMISSIONS)
            pinDraft = null
            _recoveryCode.value = null
            _wizardStep.value = WizardStep.PERMISSIONS
        }
    }

    fun wizardFinish() {
        viewModelScope.launch {
            security.markSetUpDone()
            Graph.events.add(EventType.PIN_CHANGED, "первая настройка")
            _screen.value = Screen.Home
        }
    }

    // ---------- Вход ----------

    suspend fun enterPin(pin: String): PinResult {
        val r = security.checkPin(pin)
        if (r == PinResult.Ok) {
            if (parentUnlockPending) {
                parentUnlockPending = false
                ParentModeRepo.start(getApplication(), "PIN с окна «Нужен PIN родителя»")
            }
            _screen.value = Screen.Home
        }
        return r
    }

    suspend fun remainingLockMs() = security.remainingLockMs()

    fun openRecovery() {
        _screen.value = Screen.Recovery
    }

    fun closeRecovery() {
        _screen.value = Screen.Pin
    }

    /** Неверный формат кода не тратит попытку: секрет не проверялся. */
    suspend fun checkRecovery(input: String): PinResult {
        val code = RecoveryCode.normalize(input)
            ?: return PinResult.Wrong(ru.atlas404.androidblock.domain.PinLockout.attemptsLeft(security.lockout()), 0)
        return security.checkRecovery(code)
    }

    suspend fun setPinAfterRecovery(pin: String) {
        security.setPin(pin, EventType.RECOVERY_USED)
        _screen.value = Screen.Home
    }

    /** Смена PIN в настройках: нужен текущий. */
    suspend fun changePin(old: String, new: String): PinResult {
        val r = security.checkPin(old)
        if (r == PinResult.Ok) security.setPin(new, EventType.PIN_CHANGED)
        return r
    }

    // ---------- Приложения ----------

    fun loadApps(force: Boolean = false) {
        if (!force && _apps.value != null) return
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val (list, prot) = withContext(Dispatchers.IO) {
                SystemPackages.launchableApps(ctx) to SystemPackages.protectedSet(ctx)
            }
            _protected.value = prot
            _apps.value = list
        }
    }

    /** FR-2: Свободно / группа / Запрещено; отметка «новое» снимается (R12). */
    fun setAppStatus(app: LaunchableApp, choice: AppChoice) {
        if (app.packageName in _protected.value) return
        viewModelScope.launch {
            when (choice) {
                AppChoice.Free -> Graph.rules.setStatus(app.packageName, app.label, AppStatus.FREE)
                AppChoice.Blocked -> Graph.rules.setStatus(app.packageName, app.label, AppStatus.BLOCKED)
                is AppChoice.Group -> {
                    val name = Graph.groups.all().firstOrNull { it.def.id == choice.id }?.def?.name ?: ""
                    Graph.rules.setGroup(app.packageName, app.label, choice.id, name)
                }
            }
            ru.atlas404.androidblock.control.AutoGroups.clearNew(app.packageName)
            ru.atlas404.androidblock.control.ControlEngine.poke()
        }
    }

    /** R12/AB-14: новые приложения, пропущенные службой, — в группы по категории при открытии «Приложений». */
    fun assignMissingApps() {
        viewModelScope.launch(Dispatchers.IO) { runCatching { ru.atlas404.androidblock.control.AutoGroups.assignMissing(getApplication()) } }
    }

    fun setBlocked(app: LaunchableApp, blocked: Boolean) {
        if (app.packageName in _protected.value) return
        viewModelScope.launch {
            Graph.rules.setStatus(app.packageName, app.label, if (blocked) AppStatus.BLOCKED else AppStatus.FREE)
        }
    }
}
