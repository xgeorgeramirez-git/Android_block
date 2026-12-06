package ru.atlas404.androidblock

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Только для S-сценариев (отладочная сборка): экран «недавних», устроенный как у Meizu Lucky 08 по журналу
 * заказчицы — карточки-рамки с названием приложения в описании. Смахивание карточки вверх убирает её.
 * Pixel Launcher эмулятора карточки службам спецвозможностей не показывает — проверить FB-17 иначе нельзя.
 */
class FakeRecentsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = this
        // «;» в подписи — запятая (команда оболочки делит список по запятой): «Contacts;Unpinned» → «Contacts,Unpinned»
        val labels = intent.getStringArrayExtra(EXTRA_LABELS).orEmpty().map { it.replace(';', ',') }
        val dm = resources.displayMetrics
        val w = (dm.widthPixels * 0.44).toInt()
        val h = (dm.heightPixels * 0.5).toInt()
        val margin = dm.widthPixels / 50
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.DKGRAY)
        }
        for (label in labels) {
            val card = FrameLayout(this).apply {
                contentDescription = label
                setBackgroundColor(Color.LTGRAY)
            }
            var downY = 0f
            card.setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> downY = e.rawY
                    MotionEvent.ACTION_UP -> if (downY - e.rawY > h / 4) {
                        row.removeView(v)
                        synchronized(removed) { removed += label }
                    }
                }
                true
            }
            row.addView(card, LinearLayout.LayoutParams(w, h).apply { setMargins(margin, 0, margin, 0) })
        }
        setContentView(row)
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_LABELS = "labels"
        val removed: MutableList<String> = mutableListOf()
        @Volatile var current: FakeRecentsActivity? = null
    }
}
