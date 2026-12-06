package ru.atlas404.androidblock.control

import android.accessibilityservice.AccessibilityService
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import ru.atlas404.androidblock.R

/**
 * Экран блокировки (FR-4): окно поверх всего от имени спецвозможности.
 * Одно окно на раз: повторный показ только меняет текст.
 *
 * FB-22 (заказчица 06.12.2026): кнопка «Понятно». После нажатия текст и кнопка сразу исчезают,
 * на их месте — крутящийся значок и «Закрываю приложение…» (видно, что программа работает, нажимать
 * повторно нечего). Окно закрывается, когда служба скажет (карточка убрана из недавних или вышло время).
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
) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private var title: TextView? = null
    private var hintView: TextView? = null
    private var pinButton: TextView? = null
    private var content: View? = null
    private var closingView: View? = null

    val isShown get() = root != null

    /** Нажата «Понятно», окно показывает «Закрываю приложение…». */
    var isClosing = false
        private set

    fun show(appLabel: String) = showText(service.getString(R.string.block_title, appLabel), service.getString(R.string.block_hint), pin = false)

    /** R13: окно на Настройках / «Безопасности» / установщике. */
    fun showGuard() = showText(service.getString(R.string.guard_title), service.getString(R.string.guard_hint), pin = true)

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), service.resources.displayMetrics).toInt()

    private fun rounded(color: Int, radiusDp: Int, strokeColor: Int? = null) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radiusDp).toFloat()
        strokeColor?.let { setStroke(dp(2), it) }
    }

    private fun button(text: String, filled: Boolean, onClick: () -> Unit) = TextView(service).apply {
        this.text = text
        gravity = Gravity.CENTER
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
        typeface = Typeface.DEFAULT_BOLD
        minHeight = dp(56)
        setPadding(dp(24), dp(14), dp(24), dp(14))
        isClickable = true
        isFocusable = true
        setTextColor(if (filled) Color.WHITE else PRIMARY)
        background = if (filled) rounded(PRIMARY, 28) else rounded(Color.TRANSPARENT, 28, strokeColor = PRIMARY)
        setOnClickListener { onClick() }
    }

    private fun showText(text: String, hintText: String, pin: Boolean) {
        // Идёт «Закрываю…» — окно закроется само; текст не меняем, чтобы кнопка не появилась снова
        if (isClosing) return
        title?.let {
            it.text = text
            hintView?.text = hintText
            pinButton?.visibility = if (pin) View.VISIBLE else View.GONE
            return
        }
        val lock = TextView(service).apply {
            this.text = "🔒"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 56f)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(16))
        }
        val heading = TextView(service).apply {
            this.text = text
            setTextColor(TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
        }
        val hint = TextView(service).apply {
            this.text = hintText
            setTextColor(TEXT_SOFT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(28))
        }
        val okBtn = button(service.getString(R.string.block_ok), filled = true) { startClosing() }
        val pinBtn = button(service.getString(R.string.guard_enter_pin), filled = false) {
            beforePin()
            hide()
            onEnterPin()
        }.apply { visibility = if (pin) View.VISIBLE else View.GONE }
        val gap = { LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) } }
        val main = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            addView(lock)
            addView(heading)
            addView(hint)
            addView(okBtn, gap())
            addView(pinBtn, gap())
        }
        val closing = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            visibility = View.GONE
            setPadding(0, dp(24), 0, dp(24))
            addView(
                ProgressBar(service).apply {
                    isIndeterminate = true
                    indeterminateTintList = ColorStateList.valueOf(PRIMARY)
                },
                LinearLayout.LayoutParams(dp(56), dp(56)),
            )
            addView(
                TextView(service).apply {
                    this.text = service.getString(R.string.block_closing)
                    setTextColor(TEXT)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setPadding(0, dp(20), 0, dp(8))
                },
            )
            addView(
                TextView(service).apply {
                    this.text = service.getString(R.string.block_closing_hint)
                    setTextColor(TEXT_SOFT)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                    gravity = Gravity.CENTER
                },
            )
        }
        val card = FrameLayout(service).apply {
            background = rounded(Color.WHITE, 28)
            elevation = dp(6).toFloat()
            setPadding(dp(24), dp(32), dp(24), dp(24))
            addView(main)
            addView(closing)
        }
        val layout = FrameLayout(service).apply {
            setBackgroundColor(BACKGROUND)
            setPadding(dp(20), dp(20), dp(20), dp(20))
            addView(
                card,
                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER),
            )
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        runCatching { wm.addView(layout, params) }.onSuccess {
            root = layout
            title = heading
            hintView = hint
            pinButton = pinBtn
            content = main
            closingView = closing
            visible = true
        }
    }

    /** «Понятно»: сразу «Закрываю приложение…», окно закрывается, когда служба вызовет done(). */
    private fun startClosing() {
        if (isClosing || root == null) return
        isClosing = true
        closingShown = true
        content?.visibility = View.GONE
        closingView?.visibility = View.VISIBLE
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
        val view = root ?: return
        val lp = view.layoutParams as? WindowManager.LayoutParams ?: return
        val flags = if (on) lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        else lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        if (flags == lp.flags) return
        lp.flags = flags
        runCatching { wm.updateViewLayout(view, lp) }
    }

    fun hide() {
        val view = root ?: return
        ru.atlas404.androidblock.DebugLog.i("окно блокировки скрыто")
        runCatching { wm.removeView(view) }
        root = null
        title = null
        hintView = null
        pinButton = null
        content = null
        closingView = null
        isClosing = false
        visible = false
    }

    companion object {
        private val PRIMARY = Color.parseColor("#6750A4")
        private val BACKGROUND = Color.parseColor("#F3EDF7")
        private val TEXT = Color.parseColor("#1D1B20")
        private val TEXT_SOFT = Color.parseColor("#49454F")

        /** Для S-сценариев: окно блокировки сейчас на экране. */
        @Volatile var visible = false
            private set

        /** Для S-сценариев: после «Понятно» показывалось «Закрываю приложение…». */
        @Volatile var closingShown = false
    }
}
