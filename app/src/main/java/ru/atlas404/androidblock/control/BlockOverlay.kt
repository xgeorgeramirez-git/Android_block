package ru.atlas404.androidblock.control

import android.accessibilityservice.AccessibilityService
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import ru.atlas404.androidblock.data.PinResult

/** Что окно умеет делать по причинам времени (M2): реализует служба через двигатель. */
interface LimitHandler {
    suspend fun checkPin(pin: String): PinResult
    suspend fun addTime(info: BlockInfo, minutes: Int): Boolean
    suspend fun takePiggy(info: BlockInfo, minutes: Int): String?
    suspend fun waiveNight()
    suspend fun parentModeOn()
    suspend fun endBreak()
    fun reopen(info: BlockInfo)
    fun breakOver()
}

/**
 * Экран блокировки (FR-4, FR-15): окно поверх всего от имени спецвозможности. Одно окно на раз:
 * повторный показ только меняет содержимое.
 *
 * Машина состояний — как в 0.1.13 (FB-22, AB-25, AB-31, AB-33): «Понятно» → сразу «Закрываю приложение…»,
 * окно закрывается, когда служба скажет (карточка убрана из недавних или вышло время); на время жеста
 * в недавних окно пропускает касания. M2: содержимое — Compose в стиле «Игрового лобби» (ТЗ 8.0);
 * одна композиция на всё время службы (NFR-1).
 */
class BlockOverlay(
    private val service: AccessibilityService,
    private val onButton: () -> Unit,
    /** «Ввести PIN» на окне защищённых Настроек (R13). */
    private val onEnterPin: () -> Unit = {},
    /** Нажата «Понятно», окно уже показывает «Закрываю…». Служба вызывает done(), когда можно закрыть. */
    private val onClosing: (done: () -> Unit) -> Unit = { it() },
    /** Нажата «Ввести PIN» (до действия): служба бросает уборку недавних. */
    private val beforePin: () -> Unit = {},
    private val limit: LimitHandler? = null,
) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val owner = OverlayOwner()
    private var root: View? = null

    private var model by mutableStateOf<OverlayModel>(OverlayModel.Guard)
    private var closingState by mutableStateOf(false)

    private val actions = object : OverlayActions {
        override fun ok() = startClosing()
        override fun enterGuardPin() {
            beforePin()
            hide()
            onEnterPin()
        }
        override suspend fun checkPin(pin: String): PinResult = limit?.checkPin(pin) ?: PinResult.Wrong(0, 0)
        override suspend fun addTime(info: BlockInfo, minutes: Int): Boolean = limit?.addTime(info, minutes) ?: false
        override suspend fun takePiggy(info: BlockInfo, minutes: Int): String? = limit?.takePiggy(info, minutes) ?: "Не получилось"
        override suspend fun waiveNight() { limit?.waiveNight() }
        override suspend fun parentModeOn() { limit?.parentModeOn() }
        override suspend fun endBreak() { limit?.endBreak() }
        override fun reopen(info: BlockInfo) {
            beforePin()
            hide()
            limit?.reopen(info)
        }
        override fun breakOver() {
            if ((model as? OverlayModel.Limit)?.info?.kind == BlockKind.BREAK && !isClosing) {
                hide()
                limit?.breakOver()
            }
        }
        // Касание кнопок окна (кроме «Понятно») паузы событий не требует
        override fun touched() = Unit
    }

    private val view: ComposeView by lazy {
        owner.composeView(service) { OverlayContent(model, closingState, actions) }
    }

    val isShown get() = root != null

    /** Нажата «Понятно», окно показывает «Закрываю приложение…». */
    var isClosing = false
        private set

    /** Что сейчас показано (для решения службы: не перерисовывать то же самое). */
    val current: OverlayModel? get() = if (root != null) model else null

    fun show(appLabel: String) = present(OverlayModel.Forbidden(appLabel))

    /** R13: окно на Настройках / «Безопасности» / установщике. */
    fun showGuard() = present(OverlayModel.Guard)

    /** M2: время вышло, лимит 0, запретные часы, перерыв (FR-15). */
    fun showLimit(info: BlockInfo) = present(OverlayModel.Limit(info))

    private fun present(m: OverlayModel) {
        // Идёт «Закрываю…» — окно закроется само; содержимое не меняем, чтобы кнопки не появились снова
        if (isClosing) return
        if (model != m) model = m
        if (root != null) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.CENTER
            // Фон окна заходит под строку состояния (раньше сверху оставалась серая полоса чужого приложения);
            // от панели навигации окно по-прежнему отступает — кнопки не уходят под неё
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                fitInsetsTypes = android.view.WindowInsets.Type.navigationBars()
            }
        }
        runCatching { wm.addView(view, params) }
            .onSuccess {
                root = view
                visible = true
                // R-1а: время под своим окном (кроме «Нужен PIN») не идёт в учёт
                if (m !is OverlayModel.Guard) ControlEngine.overlayShown(true)
            }
            .onFailure { ru.atlas404.androidblock.DebugLog.i("окно блокировки не показано: $it") }
    }

    /** «Понятно»: сразу «Закрываю приложение…», окно закрывается, когда служба вызовет done(). */
    private fun startClosing() {
        if (isClosing || root == null) return
        isClosing = true
        closingShown = true
        closingState = true
        ru.atlas404.androidblock.DebugLog.i("окно блокировки: «Понятно» — закрываю")
        onClosing {
            // Окно уже убрано другим путём (например, вперёд вышел звонок) — «Домой» не нажимаем (AB-11)
            if (isClosing && root != null) {
                hide()
                onButton()
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }
        }
    }

    /**
     * FB-17: на время жеста в недавних окно пропускает касания насквозь (жест иначе попал бы в окно),
     * но остаётся на экране — ребёнок видит надпись, а не недавние.
     */
    fun setPassThrough(on: Boolean) {
        val v = root ?: return
        val lp = v.layoutParams as? WindowManager.LayoutParams ?: return
        val flags = if (on) lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        else lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        if (flags == lp.flags) return
        lp.flags = flags
        runCatching { wm.updateViewLayout(v, lp) }
    }

    fun hide() {
        val v = root ?: return
        ru.atlas404.androidblock.DebugLog.i("окно блокировки скрыто")
        runCatching { wm.removeView(v) }
        ControlEngine.overlayShown(false)
        root = null
        isClosing = false
        closingState = false
        visible = false
    }

    /** Служба отключается: композиция больше не нужна. */
    fun destroy() {
        hide()
        owner.destroy()
    }

    companion object {
        /** Для S-сценариев: окно блокировки сейчас на экране. */
        @Volatile var visible = false
            private set

        /** Для S-сценариев: после «Понятно» показывалось «Закрываю приложение…». */
        @Volatile var closingShown = false
    }
}
