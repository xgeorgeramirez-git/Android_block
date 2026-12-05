package ru.atlas404.androidblock.control

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import ru.atlas404.androidblock.R

/**
 * Экран блокировки (FR-4): окно поверх всего от имени спецвозможности.
 * Одно окно на раз: повторный показ только меняет текст.
 */
class BlockOverlay(
    private val service: AccessibilityService,
    private val onButton: () -> Unit,
    /** «Ввести PIN» на окне защищённых Настроек (R13). */
    private val onEnterPin: () -> Unit = {},
    /**
     * FB-17: пока программа убирает карточку из недавних, нажатие кнопки откладывается до конца уборки
     * (окно остаётся, потом действие выполняется). true — действие отложено.
     */
    private val defer: (action: () -> Unit) -> Boolean = { false },
) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private var title: TextView? = null
    private var hintView: TextView? = null
    private var pinButton: Button? = null

    val isShown get() = root != null

    fun show(appLabel: String) = showText(service.getString(R.string.block_title, appLabel), service.getString(R.string.block_hint), pin = false)

    /** R13: окно на Настройках / «Безопасности» / установщике. */
    fun showGuard() = showText(service.getString(R.string.guard_title), service.getString(R.string.guard_hint), pin = true)

    private fun showText(text: String, hintText: String, pin: Boolean) {
        title?.let {
            it.text = text
            hintView?.text = hintText
            pinButton?.visibility = if (pin) View.VISIBLE else View.GONE
            return
        }
        val dp = { v: Int -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), service.resources.displayMetrics).toInt() }
        val heading = TextView(service).apply {
            this.text = text
            setTextColor(Color.parseColor("#1B1B1F"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            gravity = Gravity.CENTER
        }
        val hint = TextView(service).apply {
            this.text = hintText
            setTextColor(Color.parseColor("#46464F"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(32))
        }
        val button = Button(service).apply {
            this.text = service.getString(R.string.block_to_home)
            setOnClickListener {
                val action = {
                    hide()
                    onButton()
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
                    Unit
                }
                if (defer(action)) hintView?.text = service.getString(R.string.block_wait) else action()
            }
        }
        val pinBtn = Button(service).apply {
            this.text = service.getString(R.string.guard_enter_pin)
            visibility = if (pin) View.VISIBLE else View.GONE
            setOnClickListener {
                val action = {
                    hide()
                    onEnterPin()
                }
                if (defer(action)) hintView?.text = service.getString(R.string.block_wait) else action()
            }
        }
        val layout = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#FFFBFE"))
            setPadding(dp(32), dp(32), dp(32), dp(32))
            addView(heading)
            addView(hint)
            addView(pinBtn)
            addView(button)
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
            visible = true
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
        visible = false
    }

    companion object {
        /** Для S-сценариев: окно блокировки сейчас на экране. */
        @Volatile var visible = false
            private set
    }
}
