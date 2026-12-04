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
class BlockOverlay(private val service: AccessibilityService, private val onButton: () -> Unit) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private var root: View? = null
    private var title: TextView? = null

    val isShown get() = root != null

    fun show(appLabel: String) {
        val text = service.getString(R.string.block_title, appLabel)
        title?.let { it.text = text; return }
        val dp = { v: Int -> TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), service.resources.displayMetrics).toInt() }
        val heading = TextView(service).apply {
            this.text = text
            setTextColor(Color.parseColor("#1B1B1F"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
            gravity = Gravity.CENTER
        }
        val hint = TextView(service).apply {
            this.text = service.getString(R.string.block_hint)
            setTextColor(Color.parseColor("#46464F"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(32))
        }
        val button = Button(service).apply {
            this.text = service.getString(R.string.block_to_home)
            setOnClickListener {
                hide()
                onButton()
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            }
        }
        val layout = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#FFFBFE"))
            setPadding(dp(32), dp(32), dp(32), dp(32))
            addView(heading)
            addView(hint)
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
            visible = true
        }
    }

    fun hide() {
        val view = root ?: return
        android.util.Log.i("ABMETRIC", "окно блокировки скрыто", Throwable("кто скрыл").takeIf { android.util.Log.isLoggable("ABTRACE", android.util.Log.DEBUG) })
        runCatching { wm.removeView(view) }
        root = null
        title = null
        visible = false
    }

    companion object {
        /** Для S-сценариев: окно блокировки сейчас на экране. */
        @Volatile var visible = false
            private set
    }
}
