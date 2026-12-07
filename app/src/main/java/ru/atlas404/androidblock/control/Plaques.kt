package ru.atlas404.androidblock.control

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.PixelFormat
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ru.atlas404.androidblock.MainActivity
import ru.atlas404.androidblock.data.ParentMessage
import ru.atlas404.androidblock.domain.TimeText
import ru.atlas404.androidblock.domain.WarnKind
import ru.atlas404.androidblock.ui.lobby.Coin
import ru.atlas404.androidblock.ui.lobby.LobbyButton
import ru.atlas404.androidblock.ui.lobby.LobbyButtonKind
import ru.atlas404.androidblock.ui.lobby.LobbyText
import ru.atlas404.androidblock.ui.lobby.OutlinedText
import ru.atlas404.androidblock.ui.lobby.Sticker
import ru.atlas404.androidblock.ui.lobby.lobbyBackground
import ru.atlas404.androidblock.ui.lobby.lobbyPanel

/**
 * Плашки поверх приложения (FR-14) и сообщение от родителя (FR-17).
 * Плашка — внизу экрана, не во весь экран и не модальная (R-16): игра под ней работает, звонок её убирает.
 */
class Plaques(private val service: AccessibilityService) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val owner = OverlayOwner()

    private sealed interface Plaque {
        data class Last(val kind: WarnKind, val groupName: String?, val untilWallMs: Long, val piggyHelps: Boolean, val groupId: Long?) : Plaque
        data class Added(val text: String) : Plaque
    }

    private var plaque by mutableStateOf<Plaque?>(null)
    private var plaqueRoot: View? = null
    private var message by mutableStateOf<ParentMessage?>(null)
    private var messageRoot: View? = null

    /** Для S-сценариев. */
    val plaqueShown get() = plaqueRoot != null
    val messageShown get() = messageRoot != null

    private val plaqueView by lazy {
        owner.composeView(service) { plaque?.let { PlaqueContent(it) } }
    }
    private val messageView by lazy {
        owner.composeView(service) { message?.let { MessageContent(it) } }
    }

    fun lastMinute(kind: WarnKind, groupName: String?, secondsLeft: Long, piggyHelps: Boolean, groupId: Long?) {
        show(Plaque.Last(kind, groupName, System.currentTimeMillis() + secondsLeft * 1000, piggyHelps, groupId))
        lastShown = "last:$kind"
    }

    fun added(text: String) {
        show(Plaque.Added(text))
        lastShown = text
    }

    private fun show(p: Plaque) {
        plaque = p
        if (plaqueRoot != null) return
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply { gravity = Gravity.BOTTOM }
        runCatching { wm.addView(plaqueView, lp) }.onSuccess { plaqueRoot = plaqueView; plaqueVisible = true }
    }

    fun hidePlaque() {
        val v = plaqueRoot ?: return
        runCatching { wm.removeView(v) }
        plaqueRoot = null
        plaque = null
        plaqueVisible = false
    }

    /** FR-17: карточка поверх экрана; «Понял» — в журнал. */
    fun showMessage(m: ParentMessage, onAck: (ParentMessage) -> Unit) {
        if (messageRoot != null) return
        message = m
        ackHandler = onAck
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // Тёмный фон сообщения — и под строкой состояния (как окно блокировки); от панели навигации — отступ
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            if (android.os.Build.VERSION.SDK_INT >= 30) {
                fitInsetsTypes = android.view.WindowInsets.Type.navigationBars()
            }
        }
        runCatching { wm.addView(messageView, lp) }.onSuccess { messageRoot = messageView; messageVisible = true }
    }

    fun hideMessage() {
        val v = messageRoot ?: return
        runCatching { wm.removeView(v) }
        messageRoot = null
        messageVisible = false
    }

    private var ackHandler: (ParentMessage) -> Unit = {}

    fun destroy() {
        hidePlaque()
        hideMessage()
        owner.destroy()
    }

    private fun openChild(action: String, groupId: Long?) {
        hidePlaque()
        runCatching {
            service.startActivity(
                Intent(service, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    .putExtra(MainActivity.EXTRA_CHILD_ACTION, action)
                    .putExtra(MainActivity.EXTRA_GROUP, groupId ?: -1L),
            )
        }
    }

    @Composable
    private fun PlaqueContent(p: Plaque) {
        Box(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 24.dp, top = 8.dp)) {
            Column(Modifier.fillMaxWidth().lobbyPanel(radius = 24.dp).padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when (p) {
                    is Plaque.Last -> {
                        var left by remember(p) { mutableLongStateOf(((p.untilWallMs - System.currentTimeMillis()) / 1000).coerceAtLeast(0)) }
                        LaunchedEffect(p) {
                            while (left > 0) {
                                delay(1000)
                                left = ((p.untilWallMs - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
                            }
                            delay(3000)
                            hidePlaque()
                        }
                        val head = when (p.kind) {
                            WarnKind.LIMIT -> "${p.groupName}: осталась 1 минута"
                            WarnKind.NIGHT -> "Через минуту запретные часы"
                            WarnKind.BREAK -> "Через минуту перерыв"
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Sticker("031", 86.dp, animate = true)
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                OutlinedText(head, 19.sp)
                                OutlinedText(TimeText.countdown(left), 40.sp, color = Color(0xFFFFD54A))
                            }
                        }
                        if (p.kind == WarnKind.LIMIT) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LobbyButton("Из копилки", LobbyButtonKind.GREEN, { openChild(MainActivity.ACTION_PIGGY, p.groupId) }, Modifier.weight(1f), enabled = p.piggyHelps, height = 52.dp, fontSize = 15.sp, leading = { Coin(22.dp) })
                                LobbyButton("Попросить ещё", LobbyButtonKind.GOLD, { openChild(MainActivity.ACTION_ASK, p.groupId) }, Modifier.weight(1f), height = 52.dp, fontSize = 16.sp)
                            }
                        }
                    }
                    is Plaque.Added -> {
                        LaunchedEffect(p) {
                            delay(4000)
                            hidePlaque()
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Sticker("017", 86.dp, animate = true)
                            OutlinedText(p.text, 24.sp, color = Color(0xFF9FF0C4))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun MessageContent(m: ParentMessage) {
        Box(Modifier.fillMaxSize().lobbyBackground(dim = 0.62f).windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)).padding(18.dp), contentAlignment = Alignment.Center) {
            Column(
                Modifier.fillMaxWidth().lobbyPanel(radius = 26.dp).padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (m.sticker != null) Sticker(m.sticker, 150.dp, animate = true, loops = 0)
                LobbyText("Сообщение от родителя", 15.sp, Color(0xFFFFD54A), align = TextAlign.Center)
                OutlinedText(m.text, if (m.text.length > 120) 20.sp else 26.sp, align = TextAlign.Center, maxLines = 12, modifier = Modifier.fillMaxWidth())
                LobbyButton("Понял", LobbyButtonKind.GOLD, {
                    hideMessage()
                    ackHandler(m)
                }, Modifier.fillMaxWidth())
            }
        }
    }

    companion object {
        /** Для S-сценариев: последняя показанная плашка; что сейчас на экране. */
        @Volatile var lastShown: String? = null
        @Volatile var plaqueVisible = false
            private set
        @Volatile var messageVisible = false
            private set
    }
}
