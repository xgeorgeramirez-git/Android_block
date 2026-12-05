package ru.atlas404.androidblock.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import ru.atlas404.androidblock.Diagnostics
import ru.atlas404.androidblock.data.EventType
import ru.atlas404.androidblock.domain.Box
import ru.atlas404.androidblock.domain.CardPick
import ru.atlas404.androidblock.domain.RecentsCard
import ru.atlas404.androidblock.domain.RecentsNode
import ru.atlas404.androidblock.domain.Swipe
import kotlin.coroutines.resume

/**
 * FB-17: убрать карточку приложения из недавних, как это сделал бы человек: открыть недавние,
 * найти карточку с точным названием, смахнуть её жестом, проверить, что она исчезла, и вернуться
 * на рабочий стол. Чужую карточку программа удалить иначе не может (Android не даёт).
 * На Meizu и в AOSP смахивание карточки ещё и завершает приложение — «Остановить» тогда не нужно.
 * Решение, какую карточку смахнуть, — в [RecentsCard] (при сомнении — ничего).
 */
class RecentsCleaner(
    private val service: AccessibilityService,
    private val overlay: BlockOverlay,
) {
    enum class Outcome { REMOVED, NO_CARD, DOUBT, NOT_REMOVED, SKIPPED }

    private val lastAt = HashMap<String, Long>()

    /** Ребёнок нажал «На рабочий стол», пока шла уборка: недавние закрыты — проверке карточки верить нельзя. */
    @Volatile private var interrupted = false

    fun interrupt() {
        if (inProgress) interrupted = true
    }

    /**
     * [labels] — названия приложения (уже без общих с другими приложениями), [recentsPackages] — пакеты,
     * которые показывают недавние (рабочие столы, системный интерфейс).
     */
    suspend fun clean(pkg: String, labels: Set<String>, recentsPackages: Set<String>): Outcome {
        val now = SystemClock.elapsedRealtime()
        if (inProgress) return Outcome.SKIPPED
        if (lastAt[pkg]?.let { now - it < REPEAT_MS } == true) return Outcome.SKIPPED
        lastAt[pkg] = now
        inProgress = true
        interrupted = false
        val result = try {
            run(labels, recentsPackages)
        } finally {
            service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            overlay.setPassThrough(false)
            inProgress = false
        }
        Diagnostics.log(EventType.RECENTS, "$pkg: ${result.second}")
        return result.first
    }

    private suspend fun run(labels: Set<String>, recentsPackages: Set<String>): Pair<Outcome, String> {
        if (labels.isEmpty()) return Outcome.DOUBT to "сомнение: название есть и у другого приложения — не трогаю"
        if (!service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)) {
            return Outcome.NO_CARD to "недавние не открылись"
        }
        val screen = screenBox()
        // Недавние открываются с анимацией — ждём карточку до 2,5 с
        var pick: CardPick = CardPick.Doubt("недавние не открылись")
        val until = SystemClock.elapsedRealtime() + OPEN_WAIT_MS
        while (SystemClock.elapsedRealtime() < until) {
            delay(250)
            if (interrupted) return Outcome.NOT_REMOVED to "прервано кнопкой"
            pick = RecentsCard.pick(collect(labels, recentsPackages), labels, screen)
            if (pick is CardPick.Found) break
        }
        val first = when (val p = pick) {
            is CardPick.Found -> p
            is CardPick.Doubt -> {
                // Данные для подгонки под прошивку: что было на экране недавних
                val snap = describe()
                ru.atlas404.androidblock.DebugLog.i("снимок недавних: $snap")
                Diagnostics.log(EventType.RECENTS, "снимок недавних: $snap")
                return (if (p.reason == RecentsCard.NO_CARD) Outcome.NO_CARD else Outcome.DOUBT) to "не смахиваю: ${p.reason}"
            }
        }
        var card = first.card
        for (s in first.swipes) {
            val ok = swipe(card, s, screen)
            delay(SETTLE_MS)
            if (interrupted) return Outcome.NOT_REMOVED to "прервано кнопкой"
            val nodes = collect(labels, recentsPackages)
            if (RecentsCard.onlyMatching(nodes, labels).isEmpty()) {
                return Outcome.REMOVED to "карточка убрана (жест ${s.name.lowercase()})"
            }
            val again = RecentsCard.pick(nodes, labels, screen)
            if (again !is CardPick.Found) return Outcome.NOT_REMOVED to "после жеста ${s.name.lowercase()}: ${(again as CardPick.Doubt).reason}"
            if (!ok) return Outcome.NOT_REMOVED to "жест не выполнен"
            card = again.card
        }
        return Outcome.NOT_REMOVED to "карточка осталась после ${first.swipes.size} жестов"
    }

    private fun screenBox(): Box {
        val wm = service.getSystemService(WindowManager::class.java)
        val r: Rect = if (Build.VERSION.SDK_INT >= 30) {
            wm.currentWindowMetrics.bounds
        } else {
            val dm = android.util.DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(dm)
            Rect(0, 0, dm.widthPixels, dm.heightPixels)
        }
        return Box(r.left, r.top, r.right, r.bottom)
    }

    /** Узлы недавних с совпавшей надписью — с рамками самого узла и предков (до 8 уровней). */
    private fun collect(labels: Set<String>, recentsPackages: Set<String>): List<RecentsNode> {
        val out = ArrayList<RecentsNode>()
        val roots = runCatching { service.windows }.getOrNull().orEmpty().mapNotNull { w -> runCatching { w.root }.getOrNull() }
            .filter { r ->
                val p = r.packageName?.toString()
                p != null && p != service.packageName && p in recentsPackages
            }
        for (root in roots) {
            val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
            var seen = 0
            while (queue.isNotEmpty() && seen < MAX_NODES) {
                val n = queue.removeFirst()
                seen++
                val text = n.text?.toString()
                val desc = n.contentDescription?.toString()
                if (RecentsCard.matches(text, labels) || RecentsCard.matches(desc, labels)) {
                    out += RecentsNode(text, desc, chainOf(n))
                }
                for (i in 0 until n.childCount) runCatching { n.getChild(i) }.getOrNull()?.let(queue::add)
            }
        }
        return out
    }

    /** Снимок экрана недавних для журнала: пакет и тип окна, надписи (t:) и описания (d:) с размерами. */
    private fun describe(): String {
        val sb = StringBuilder()
        runCatching { service.windows }.getOrNull().orEmpty().forEach { w ->
            val root = runCatching { w.root }.getOrNull() ?: return@forEach
            if (root.packageName?.toString() == service.packageName) return@forEach
            sb.append("[").append(root.packageName).append(" тип ").append(w.type).append("] ")
            val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
            var seen = 0
            var shown = 0
            while (queue.isNotEmpty() && seen < MAX_NODES && shown < 30) {
                val n = queue.removeFirst()
                seen++
                val t = n.text?.toString()?.takeIf { it.isNotBlank() }
                val d = n.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                if (t != null || d != null) {
                    val r = Rect().also(n::getBoundsInScreen)
                    sb.append(n.className?.toString()?.substringAfterLast('.') ?: "?").append(' ')
                    t?.let { sb.append("t:").append(it.take(30)).append(' ') }
                    d?.let { sb.append("d:").append(it.take(30)).append(' ') }
                    sb.append(r.width()).append('x').append(r.height()).append("; ")
                    shown++
                }
                for (i in 0 until n.childCount) runCatching { n.getChild(i) }.getOrNull()?.let(queue::add)
            }
            sb.append("(узлов ").append(seen).append(") ")
        }
        return sb.toString().take(2000)
    }

    private fun chainOf(node: AccessibilityNodeInfo): List<Box> {
        val chain = ArrayList<Box>()
        var n: AccessibilityNodeInfo? = node
        repeat(8) {
            val cur = n ?: return chain
            val r = Rect().also(cur::getBoundsInScreen)
            chain += Box(r.left, r.top, r.right, r.bottom)
            n = runCatching { cur.parent }.getOrNull()
        }
        return chain
    }

    /** Жест по экрану. Окно блокировки на время жеста пропускает касания насквозь — иначе жест попал бы в него. */
    private suspend fun swipe(card: Box, s: Swipe, screen: Box): Boolean {
        overlay.setPassThrough(true)
        delay(120)
        val (from, to) = RecentsCard.path(card, s, screen)
        val path = Path().apply {
            moveTo(from.first.toFloat(), from.second.toFloat())
            lineTo(to.first.toFloat(), to.second.toFloat())
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, GESTURE_MS))
            .build()
        val ok = suspendCancellableCoroutine { cont ->
            val sent = service.dispatchGesture(
                gesture,
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(d: GestureDescription?) { if (cont.isActive) cont.resume(true) }
                    override fun onCancelled(d: GestureDescription?) { if (cont.isActive) cont.resume(false) }
                },
                null,
            )
            if (!sent && cont.isActive) cont.resume(false)
        }
        overlay.setPassThrough(false)
        return ok
    }

    companion object {
        private const val REPEAT_MS = 20_000L
        private const val OPEN_WAIT_MS = 2_500L
        private const val SETTLE_MS = 900L
        private const val GESTURE_MS = 250L
        private const val MAX_NODES = 800

        /** Для S-сценариев и службы: идёт уборка недавних. */
        @Volatile var inProgress = false
            private set
    }
}
