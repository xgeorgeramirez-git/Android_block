package ru.atlas404.androidblock.control

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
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
/**
 * Для S-сценариев: эмулятор (Pixel Launcher) не показывает карточки недавних службам спецвозможностей,
 * поэтому тест открывает свой экран «недавних», устроенный как у Meizu (карточка = рамка с названием).
 * В обычной работе — пусто.
 */
object RecentsTestHook {
    @Volatile var openRecents: (() -> Boolean)? = null
    @Volatile var extraPackages: Set<String> = emptySet()
    /** Забыть, какие приложения недавно убирали (каждый сценарий начинает с чистого листа). */
    @Volatile var resetHistory = false
}

class RecentsCleaner(
    private val service: AccessibilityService,
    private val overlay: BlockOverlay,
) {
    /** NO_OVERLAY — окна блокировки уже нет (вперёд вышел звонок): ничего не делаем, «Остановить» тоже нет. */
    enum class Outcome { REMOVED, NO_CARD, DOUBT, NOT_REMOVED, SKIPPED, NO_OVERLAY }

    private val lastAt = HashMap<String, Long>()

    /**
     * [labels] — названия приложения (уже без общих с другими приложениями), [recentsPackages] — пакеты,
     * которые показывают недавние (рабочие столы, системный интерфейс).
     */
    suspend fun clean(pkg: String, labels: Set<String>, recentsPackages: Set<String>): Outcome {
        val now = SystemClock.elapsedRealtime()
        if (inProgress) return Outcome.SKIPPED
        if (RecentsTestHook.resetHistory) {
            lastAt.clear()
            RecentsTestHook.resetHistory = false
        }
        if (lastAt[pkg]?.let { now - it < REPEAT_MS } == true) {
            Diagnostics.log(EventType.RECENTS, "$pkg: пропущено — уже убирали меньше 20 с назад")
            return Outcome.SKIPPED
        }
        lastAt[pkg] = now
        inProgress = true
        opened = false
        geometry = null
        val result = try {
            run(labels, recentsPackages + RecentsTestHook.extraPackages)
        } finally {
            // Недавние открывали мы — вернуть на рабочий стол. Не нажимаем, если окна блокировки
            // уже нет (вперёд вышел звонок — «Домой» закрыл бы его, AB-11)
            if (opened && overlay.isShown) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            overlay.setPassThrough(false)
            inProgress = false
        }
        Diagnostics.log(EventType.RECENTS, "$pkg: ${result.second}${geometry?.let { "; $it" } ?: ""}")
        return result.first
    }

    /**
     * Недавние уже открыл сам ребёнок: смахнуть карточку, которую не успели убрать (кнопка окна нажата сразу).
     * Недавние не открываем, «Домой» не жмём, окна блокировки не нужно; молча, если карточки нет.
     */
    suspend fun cleanVisible(pkg: String, labels: Set<String>, recentsPackages: Set<String>): Outcome {
        if (inProgress) return Outcome.SKIPPED
        inProgress = true
        geometry = null
        val result = try {
            run(labels, recentsPackages + RecentsTestHook.extraPackages, visible = true)
        } finally {
            overlay.setPassThrough(false)
            inProgress = false
        }
        if (result.first != Outcome.NO_CARD) {
            Diagnostics.log(EventType.RECENTS, "$pkg (недавние открыл ребёнок): ${result.second}${geometry?.let { "; $it" } ?: ""}")
        }
        return result.first
    }

    private var opened = false
    private var geometry: String? = null

    private fun openRecents(): Boolean =
        RecentsTestHook.openRecents?.invoke() ?: service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)

    private suspend fun run(labels: Set<String>, recentsPackages: Set<String>, visible: Boolean = false): Pair<Outcome, String> {
        if (labels.isEmpty()) return Outcome.DOUBT to "сомнение: название есть и у другого приложения — не трогаю"
        // Окна блокировки нет (например, вперёд вышел звонок) — недавние не открываем
        if (!visible && !overlay.isShown) return Outcome.NO_OVERLAY to "окна блокировки нет — недавние не открываю"
        collect(labels, recentsPackages)
        val before = lastSignature // экран до «Недавних» (рабочий стол)
        if (!visible) {
            if (!openRecents()) return Outcome.NO_CARD to "недавние не открылись"
            opened = true
        }
        val startedAt = SystemClock.elapsedRealtime()
        var retried = visible
        val screen = screenBox()
        // Недавние открываются с анимацией: карточка выбрана, только если два чтения подряд дали ту же рамку
        var last: CardPick = CardPick.Doubt("недавние не открылись")
        var prev: Box? = null
        var first: CardPick.Found? = null
        val until = SystemClock.elapsedRealtime() + if (visible) VISIBLE_WAIT_MS else OPEN_WAIT_MS
        while (SystemClock.elapsedRealtime() < until) {
            delay(READ_GAP_MS)
            if (!visible && !overlay.isShown) return Outcome.NO_OVERLAY to "окно блокировки убрано — прерываю"
            last = RecentsCard.pick(collect(labels, recentsPackages), labels, screen)
            val card = (last as? CardPick.Found)?.card
            if (card != null && card == prev) {
                first = last as CardPick.Found
                break
            }
            prev = card
            val sig = lastSignature
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            if (sig == before) {
                // FB-19 (Xiaomi, Brave): экран не сменился — «Недавние» не сработали (HyperOS глотает нажатие
                // во время анимации «Домой»). Один повтор
                if (elapsed >= RETRY_AFTER_MS && !retried) {
                    retried = true
                    openRecents()
                }
            }
        }
        if (first == null && visible) {
            val reason = (last as? CardPick.Doubt)?.reason ?: "карточка не стоит на месте"
            ru.atlas404.androidblock.DebugLog.i("недавние ребёнка: $reason; ${describe().take(600)}")
            // Карточки нет (ребёнок ещё не в недавних) — молча ждём; сомнение — в журнал, больше не пытаемся
            return (if (reason == RecentsCard.NO_CARD || reason.startsWith("надпись есть")) Outcome.NO_CARD else Outcome.DOUBT) to "не смахиваю: $reason"
        }
        if (first == null) {
            // Данные для подгонки под прошивку: что было на экране недавних
            val snap = describe()
            ru.atlas404.androidblock.DebugLog.i("снимок недавних: $snap")
            Diagnostics.log(EventType.RECENTS, "снимок недавних: $snap")
            val reason = (last as? CardPick.Doubt)?.reason ?: "карточка не стоит на месте"
            return (if (reason == RecentsCard.NO_CARD) Outcome.NO_CARD else Outcome.DOUBT) to "не смахиваю: $reason"
        }
        val card = first.card
        // Для подгонки под прошивку: где карточка и какие жесты (в журнал вместе с итогом)
        geometry = "карточка ${card.width}x${card.height} в (${card.left},${card.top}), экран ${screen.width}x${screen.height}, " +
            "жесты ${first.swipes.joinToString("+") { it.name.lowercase() }}"
        for (s in first.swipes) {
            if (!visible && !overlay.isShown) return Outcome.NO_OVERLAY to "окно блокировки убрано — прерываю"
            if (!recentsActive(recentsPackages)) return Outcome.NOT_REMOVED to "недавние закрылись — не смахиваю"
            // Прямо перед жестом — карточка на том же месте (список не едет)
            val now = RecentsCard.pick(collect(labels, recentsPackages), labels, screen)
            if (now !is CardPick.Found || now.card != card) return Outcome.NOT_REMOVED to "карточка сдвинулась — не смахиваю"
            val ok = swipe(card, s, screen)
            delay(SETTLE_MS)
            // Убрана — только если недавние ещё на экране и карточки нет в двух чтениях подряд
            val r1 = collect(labels, recentsPackages)
            delay(READ_GAP_MS)
            val r2 = collect(labels, recentsPackages)
            if (!recentsActive(recentsPackages)) return Outcome.NOT_REMOVED to "недавние закрылись — проверить нельзя"
            if (RecentsCard.onlyMatching(r1, labels).isEmpty() && RecentsCard.onlyMatching(r2, labels).isEmpty()) {
                return Outcome.REMOVED to "карточка убрана (жест ${s.name.lowercase()})"
            }
            val again = RecentsCard.pick(r2, labels, screen)
            if (again !is CardPick.Found) return Outcome.NOT_REMOVED to "после жеста ${s.name.lowercase()}: ${(again as CardPick.Doubt).reason}"
            // Второй жест — только если первый ничего не сдвинул (иначе список едет и можно задеть соседнюю)
            if (again.card != card) return Outcome.NOT_REMOVED to "после жеста ${s.name.lowercase()} карточка сдвинулась — второй жест не делаю"
            if (!ok) return Outcome.NOT_REMOVED to "жест не выполнен"
        }
        return Outcome.NOT_REMOVED to "карточка осталась после ${first.swipes.size} жестов"
    }

    /** Активное окно — недавние (рабочий стол / системный интерфейс), а не приложение и не наша программа. */
    private fun recentsActive(recentsPackages: Set<String>): Boolean {
        val list = runCatching { service.windows }.getOrNull() ?: return false
        return list.any { w ->
            val p = runCatching { w.root?.packageName?.toString() }.getOrNull()
            (w.isActive || w.isFocused) && p != null && p in recentsPackages
        }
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
    /** Отпечаток экрана недавних при последнем [collect]: меняется, пока экран меняется. */
    private var lastSignature = 0

    private fun collect(labels: Set<String>, recentsPackages: Set<String>): List<RecentsNode> {
        val out = ArrayList<RecentsNode>()
        var sig = 17
        // Своё окно блокировки (поверх всего) — не недавние
        val roots = runCatching { service.windows }.getOrNull().orEmpty()
            .filter { it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }
            .mapNotNull { w -> runCatching { w.root }.getOrNull() }
            .filter { r ->
                val p = r.packageName?.toString()
                p != null && p in recentsPackages
            }
        for (root in roots) {
            val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
            var seen = 0
            while (queue.isNotEmpty() && seen < MAX_NODES) {
                val n = queue.removeFirst()
                seen++
                val text = n.text?.toString()
                val desc = n.contentDescription?.toString()
                sig = 31 * sig + (n.className?.hashCode() ?: 0) + 7 * (text?.hashCode() ?: 0) + 13 * (desc?.hashCode() ?: 0)
                // Скрытые узлы — не карточки; значки с надписью — тоже (RecentsCard.isCardOf)
                if (n.isVisibleToUser && desc != null) {
                    val node = RecentsNode(text, desc, emptyList())
                    if (RecentsCard.isCardOf(node, labels)) out += node.copy(chain = chainOf(n))
                }
                for (i in 0 until n.childCount) runCatching { n.getChild(i) }.getOrNull()?.let(queue::add)
            }
        }
        lastSignature = sig
        return out
    }

    /** Снимок экрана недавних для журнала: пакет и тип окна, надписи (t:) и описания (d:) с размерами. */
    private fun describe(): String {
        val sb = StringBuilder()
        runCatching { service.windows }.getOrNull().orEmpty().forEach { w ->
            if (w.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY) return@forEach
            val root = runCatching { w.root }.getOrNull() ?: return@forEach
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
        val ok = try {
            withTimeoutOrNull(GESTURE_MS + 1_500) {
                suspendCancellableCoroutine { cont ->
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
            } ?: false
        } finally {
            // Окно не должно остаться «прозрачным» для касаний ни при каком исходе (AB-10)
            overlay.setPassThrough(false)
        }
        return ok
    }

    companion object {
        private const val REPEAT_MS = 20_000L
        /**
         * Недавние на телефоне открываются за доли секунды (Meizu, HyperOS — журналы 06.12); ждём до 4,5 с
         * (кнопка окна блокировки это время ждёт). Раньше конец по «экран перестал меняться» — нельзя:
         * рабочий стол после «Домой» тоже меняется и успокаивается (CI 06.12).
         */
        private const val OPEN_WAIT_MS = 4_500L
        private const val SETTLE_MS = 600L
        private const val READ_GAP_MS = 300L
        private const val RETRY_AFTER_MS = 1_500L
        private const val VISIBLE_WAIT_MS = 1_000L
        private const val GESTURE_MS = 250L
        private const val MAX_NODES = 800

        /** Для S-сценариев и службы: идёт уборка недавних. */
        @Volatile var inProgress = false
            private set
    }
}
