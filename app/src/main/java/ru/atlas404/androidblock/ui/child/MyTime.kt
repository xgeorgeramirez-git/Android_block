@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package ru.atlas404.androidblock.ui.child

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import ru.atlas404.androidblock.domain.NightHours
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.atlas404.androidblock.Graph
import ru.atlas404.androidblock.control.AdultButton
import ru.atlas404.androidblock.control.AdultChip
import ru.atlas404.androidblock.control.ControlEngine
import ru.atlas404.androidblock.control.GroupNow
import ru.atlas404.androidblock.control.Keypad
import ru.atlas404.androidblock.control.PinDots
import ru.atlas404.androidblock.control.TodayState
import ru.atlas404.androidblock.data.PinResult
import ru.atlas404.androidblock.domain.GroupToday
import ru.atlas404.androidblock.domain.HeroText
import ru.atlas404.androidblock.domain.MyTimeLayout
import ru.atlas404.androidblock.domain.NightInterval
import ru.atlas404.androidblock.domain.Piggy
import ru.atlas404.androidblock.domain.TimeText
import ru.atlas404.androidblock.ui.lobby.Coin
import ru.atlas404.androidblock.ui.lobby.EnergyBar
import ru.atlas404.androidblock.ui.lobby.GlyphBadge
import ru.atlas404.androidblock.ui.lobby.Glyphs
import ru.atlas404.androidblock.ui.lobby.Lobby
import ru.atlas404.androidblock.ui.lobby.LobbyButton
import ru.atlas404.androidblock.ui.lobby.LobbyButtonKind
import ru.atlas404.androidblock.ui.lobby.LobbyText
import ru.atlas404.androidblock.ui.lobby.OutlinedText
import ru.atlas404.androidblock.ui.lobby.Sticker
import ru.atlas404.androidblock.ui.lobby.colorsOf
import ru.atlas404.androidblock.ui.lobby.glyphOf
import ru.atlas404.androidblock.ui.lobby.lobbyBackground
import ru.atlas404.androidblock.ui.lobby.lobbyPanel
import ru.atlas404.androidblock.ui.parent.Adult
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Что открыть сразу (из плашки за 1 минуту). */
enum class ChildSheet { NONE, PIGGY, ASK }

/**
 * «Моё время» (FR-13, макет M2): экран ребёнка без PIN, только просмотр + копилка и «Попросить ещё».
 * Цифры — те же, что считает двигатель (R1–R2).
 */
@Composable
fun MyTimeScreen(onParent: () -> Unit, initialSheet: ChildSheet = ChildSheet.NONE, initialGroup: Long = -1L) {
    val s by ControlEngine.state.collectAsState()
    var sheet by remember(initialSheet) { mutableStateOf(initialSheet) }
    var toast by remember { mutableStateOf<String?>(null) }
    val scroll = rememberScrollState()
    var rulesY by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) { ControlEngine.poke() }
    LaunchedEffect(toast) {
        if (toast != null) {
            delay(3000)
            toast = null
        }
    }

    // Метки карточек видны автотестам (S13: «Игры» — только в большой карточке, FB2-1)
    Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.lobbyBackground(dim = if (sheet != ChildSheet.NONE) 0.55f else 0f)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Header(s)
                if (!s.accountingOn) {
                    Box(Modifier.fillMaxWidth().lobbyPanel(Color(0xFF7A1F2B), Color(0xFFB8394A), 18.dp).padding(14.dp)) {
                        LobbyText("Время сейчас не считается — позови родителя", 15.sp, Color.White)
                    }
                }
                // FB2-1/FB2-5: большая карточка со смайликом — всегда «Игры», под ней остальные группы без смайлика и без повтора
                val layout = MyTimeLayout.of(s.groups.map { it.today })
                val night = s.nightUntil
                if (night != null) {
                    // FB4-2 (вариант Б макета 0.2.3): ночью закрыто всё — одна карточка, без «осталось» у групп и без плиток
                    NightHero(TimeText.hhmm(night.toLocalTime()), layout.mascot(true))
                } else {
                    Hero(s, layout.hero, layout.mascot(false))
                    layout.list.forEach { GroupCard(it) }
                    NightBreakRow(s)
                }
                Box(Modifier.onGloballyPositioned { rulesY = it.positionInParent().y.toInt() }) { MyRules(s) }
            }
            BottomBar(
                onPiggy = { sheet = ChildSheet.PIGGY },
                onAsk = { sheet = ChildSheet.ASK },
                onRules = { scope.launch { scroll.animateScrollTo(rulesY) } },
                onParent = onParent,
            )
        }
        val t = toast
        if (t != null) {
            Box(Modifier.fillMaxWidth().padding(16.dp).align(Alignment.TopCenter).lobbyPanel(radius = 20.dp).padding(14.dp), contentAlignment = Alignment.Center) {
                OutlinedText(t, 22.sp, color = Color(0xFF9FF0C4), align = TextAlign.Center)
            }
        }
        if (sheet != ChildSheet.NONE) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                when (sheet) {
                    ChildSheet.PIGGY -> PiggySheet(s, initialGroup, onClose = { sheet = ChildSheet.NONE }) { toast = it; sheet = ChildSheet.NONE }
                    ChildSheet.ASK -> AskSheet(s, initialGroup, onClose = { sheet = ChildSheet.NONE }) { toast = it; sheet = ChildSheet.NONE }
                    ChildSheet.NONE -> Unit
                }
            }
        }
    }
}

private val RU = Locale("ru")

@Composable
private fun Header(s: TodayState) {
    val name = s.childName.trim()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(Color(0xFFFFC21A)).border(3.dp, Lobby.Ink, CircleShape),
            contentAlignment = Alignment.Center,
        ) { OutlinedText(name.take(1).uppercase().ifEmpty { "★" }, 22.sp) }
        Column(Modifier.weight(1f)) {
            OutlinedText(if (name.isEmpty()) "Привет!" else "Привет, $name!", 23.sp, maxLines = 2)
            // FB2-4: день недели и дата — на двух строках («Понедельник» / «7 декабря»), а не перенос посреди
            val weekday = s.date.format(DateTimeFormatter.ofPattern("EEEE", RU)).replaceFirstChar { it.titlecase(RU) }
            val date = weekday + "\n" + s.date.format(DateTimeFormatter.ofPattern("d MMMM", RU))
            LobbyText(date, 14.sp)
        }
        PiggyPill(s.piggy)
    }
}

@Composable
fun PiggyPill(minutes: Int) {
    Row(
        Modifier.clip(RoundedCornerShape(23.dp)).background(Color(0xFF0E1F66)).border(3.dp, Lobby.Ink, RoundedCornerShape(23.dp)).padding(start = 6.dp, end = 14.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Coin(32.dp)
        Column {
            LobbyText("В копилке", 14.sp)
            OutlinedText(TimeText.minutes(minutes), 17.sp, color = Lobby.Gold)
        }
    }
}

/** Главная панель: «Игры» (FB2-1, иначе группа, где осталось меньше всего), талисман; в перерыв — «Перерыв». Ночью — [NightHero]. */
@Composable
private fun Hero(s: TodayState, closest: GroupToday?, mascot: String) {
    Box(Modifier.fillMaxWidth().testTag("hero-${closest?.group?.kind ?: "none"}").lobbyPanel(Lobby.PanelMain, Lobby.PanelMainHi, 24.dp).padding(14.dp)) {
        val brk = s.breakUntilMs
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                // FB2-5: карточка всегда про «Игры» — и в запретные часы, и в перерыв
                if (closest != null) {
                    val c = colorsOf(closest.group.kind)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlyphBadge(glyphOf(closest.group.kind), c.badge, 28.dp, 16.dp)
                        LobbyText(closest.group.name, 18.sp, Color.White, FontWeight.ExtraBold)
                    }
                }
                val leftLine = closest?.takeIf { !it.closedToday && !it.timeUp }?.let { "Останется ${nb(TimeText.seconds(it.remainingSec))}" }
                when {
                    brk != null -> {
                        OutlinedText("Перерыв до ${ControlEngine.hm(minuteOfDay(brk))}", 30.sp)
                        LobbyText(s.breakMessage, 14.sp)
                        if (leftLine != null) LobbyText(leftLine, 14.sp, Color(0xFFD9D3FF))
                    }
                    closest != null -> {
                        val c = colorsOf(closest.group.kind)
                        if (closest.closedToday) {
                            OutlinedText("Сегодня нельзя", 34.sp)
                        } else {
                            // FB3-2: «осталось» над крупным числом, под ним «потратил X из Y» (иначе «0 мин из 1 ч»
                            // читалось как «потрачено 0»); FB2-6: значения времени не рвутся посреди
                            val h = HeroText.of(closest)
                            LobbyText(h.label, 15.sp, weight = FontWeight.ExtraBold)
                            OutlinedText(nb(h.big), 44.sp, shrinkToFit = true)
                            LobbyText(heroSub(closest), 15.sp)
                        }
                        EnergyBar(fractionLeft(closest), c.barTop, c.barBottom, height = 30.dp, ticks = (closest.givenMin / 15).coerceIn(1, 12), label = HeroText.barLabel(closest))
                    }
                    else -> OutlinedText("Сегодня без ограничений", 26.sp)
                }
            }
            // Талисман — по группе в большой карточке, с градацией (FB2-3)
            Sticker(mascot, 104.dp)
        }
    }
}

/**
 * FB4-2, макет plans/design-0.2.3/mock-my-time.png (ночь, вариант Б): фиолетовая карточка — луна, «Запретные часы»,
 * «Сейчас нельзя», «Можно снова в …», «Работают только звонки и сообщения», талисман.
 */
@Composable
private fun NightHero(until: String, mascot: String) {
    Box(Modifier.fillMaxWidth().heightIn(min = 230.dp).testTag("hero-night").lobbyPanel(Lobby.Night, Lobby.NightHi, 24.dp).padding(horizontal = 14.dp, vertical = 16.dp)) {
        Sticker(mascot, 118.dp, Modifier.align(Alignment.TopEnd).padding(top = 28.dp))
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GlyphBadge(Glyphs.Moon, Lobby.NightAccent, 30.dp, 18.dp)
                LobbyText("Запретные часы", 18.sp, Color.White, FontWeight.ExtraBold)
            }
            OutlinedText("Сейчас нельзя", 36.sp, modifier = Modifier.padding(end = 112.dp))
            LobbyText("Можно снова в\u00A0$until", 16.sp, NightSub)
            LobbyText("Работают только звонки и сообщения", 14.sp, NightSub, FontWeight.SemiBold, modifier = Modifier.padding(end = 100.dp))
        }
    }
}

private val NightSub = Color(0xFFD9D3FF)

private fun minuteOfDay(ms: Long): Int {
    val t = java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()).toLocalTime()
    return t.hour * 60 + t.minute
}

/** «потратил 1 ч из 1 ч 30 мин» — переносится только между словами, значения времени целиком (FB2-6). */
private fun heroSub(g: GroupToday): String =
    "потратил ${nb(TimeText.minutes((g.usedSec / 60).toInt()))} из ${nb(TimeText.minutes(g.givenMin))}"

/** Неразрывные пробелы внутри значения времени: «1 ч 30 мин» переносится только целиком (FB2-6). */
private fun nb(text: String): String = text.replace(' ', '\u00A0')

private fun fractionLeft(g: GroupToday): Float = if (g.givenMin <= 0) 0f else (g.remainingSec.toFloat() / (g.givenMin * 60f)).coerceIn(0f, 1f)

@Composable
private fun GroupCard(g: GroupToday) {
    val c = colorsOf(g.group.kind)
    Column(Modifier.fillMaxWidth().testTag("card-${g.group.kind}").lobbyPanel(radius = 18.dp).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GlyphBadge(glyphOf(g.group.kind), c.badge)
            Column(Modifier.weight(1f)) {
                LobbyText(g.group.name, 17.sp, Color.White, FontWeight.ExtraBold)
                if (g.closedToday) {
                    LobbyText("сегодня нельзя", 12.sp, weight = FontWeight.SemiBold)
                } else {
                    // FB4-3: «дано» и «потратил» — каждое своей строкой (одной строкой переносилось посреди: «… потратил» / «0 мин»);
                    // FB2-6: время не рвётся посреди — неразрывные пробелы внутри значения
                    LobbyText("дано ${nb(TimeText.minutes(g.givenMin))}", 12.sp, weight = FontWeight.SemiBold)
                    LobbyText("потратил ${nb(TimeText.minutes((g.usedSec / 60).toInt()))}", 12.sp, weight = FontWeight.SemiBold)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                LobbyText("осталось", 14.sp)
                OutlinedText(if (g.closedToday) "нельзя" else TimeText.seconds(g.remainingSec), 22.sp, color = c.light)
            }
        }
        HeroText.barLabel(g).let { EnergyBar(fractionLeft(g), c.barTop, c.barBottom, height = if (it != null) 24.dp else 18.dp, label = it) }
    }
}

/**
 * FB4-4, макет 0.2.3 (днём): плитки «Нельзя» и «Перерыв через» — одной высоты 64dp, значок 32dp, подпись и значение
 * по одной строке; в «Нельзя» — один слитый интервал сегодня («21:00–13:00»), а не все подряд.
 */
@Composable
private fun NightBreakRow(s: TodayState) {
    val nightValue: Pair<String, String>? = when {
        s.nightWaived && s.night.isNotEmpty() -> "Запрет снят" to "сегодня"
        s.nightTile != null -> "Нельзя" to NightHours.text(s.nightTile)
        else -> null
    }
    val brk = s.breakUntilMs
    val toBreak = s.secondsToBreak
    if (nightValue == null && !s.breakCfg.enabled) return
    // Ревью FB4 (M-7): высота — не меньше 64dp и одинаковая у обеих плиток (по самой высокой) — крупный шрифт не обрезается
    Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (nightValue != null) {
            Tile(Glyphs.Moon, Lobby.NightAccent, nightValue.first, nightValue.second, Modifier.weight(1f).testTag("tile-night"), night = true)
        }
        if (s.breakCfg.enabled) {
            val value = when {
                brk != null -> ControlEngine.hm(minuteOfDay(brk))
                toBreak != null -> TimeText.seconds(toBreak)
                else -> TimeText.minutes(s.breakCfg.playMin)
            }
            Tile(Glyphs.Pause, Lobby.Break, if (brk != null) "Перерыв до" else "Перерыв через", nb(value), Modifier.weight(1f).testTag("tile-break"))
        }
    }
}

@Composable
private fun Tile(icon: androidx.compose.ui.graphics.vector.ImageVector, badge: Color, label: String, value: String, modifier: Modifier, night: Boolean = false) {
    Row(
        modifier.fillMaxHeight().heightIn(min = 64.dp).then(if (night) Modifier.lobbyPanel(Lobby.Night, Lobby.NightHi, 18.dp) else Modifier.lobbyPanel(radius = 18.dp)).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        GlyphBadge(icon, badge, 32.dp, 18.dp)
        Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontFamily = Lobby.Rubik, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = if (night) NightSub else Lobby.Sub),
            )
            OutlinedText(value, 15.sp, maxLines = 1, shrinkToFit = true)
        }
    }
}

/** «Мои правила» (FR-13): лимиты по дням, запретные часы, перерыв, копилка — текстом, без полей ввода. */
@Composable
private fun MyRules(s: TodayState) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedText("Мои правила", 24.sp)
        s.groups.forEach { g -> RuleSection(glyphOf(g.today.group.kind), colorsOf(g.today.group.kind).badge, g.today.group.name, Rules.weekText(g.weekLimits)) }
        RuleSection(Glyphs.Moon, Lobby.NightAccent, "Запретные часы", Rules.nightText(s.night) + listOf("Работают только звонки и сообщения"))
        RuleSection(
            Glyphs.Pause, Lobby.Break, "Перерыв на отдых",
            if (s.breakCfg.enabled) listOf("После ${TimeText.minutes(s.breakCfg.playMin)} игр и соцсетей — отдых ${TimeText.minutes(s.breakCfg.restMin)}", "Учёба не считается")
            else listOf("Перерыва нет"),
        )
        RuleSection(
            Glyphs.Chart, Color(0xFFE8A200), "Копилка",
            listOf("За каждые 10 мин, которые не потратил, — ${TimeText.minutes(s.piggyPerTen)} в копилку", "Считается в полночь, учёба не считается"),
        )
        val bonus = s.parentBonusToday.filterValues { it > 0 }
        if (bonus.isNotEmpty()) {
            LobbyText(
                "Сегодня родитель добавил: " + bonus.entries.joinToString { (id, m) -> "+${TimeText.minutes(m)} к «${s.group(id)?.today?.group?.name}»" },
                13.sp,
                weight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun RuleSection(icon: androidx.compose.ui.graphics.vector.ImageVector, bg: Color, title: String, lines: List<String>) {
    Row(Modifier.fillMaxWidth().lobbyPanel(radius = 18.dp).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlyphBadge(icon, bg)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LobbyText(title, 16.sp, weight = FontWeight.ExtraBold)
            lines.forEach { LobbyText(it, 14.sp, Color.White, FontWeight.SemiBold) }
        }
    }
}

/** Правила словами. */
object Rules {
    private val DAYS = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    private fun <T> runs(values: List<T>): List<Pair<IntRange, T>> {
        val out = ArrayList<Pair<IntRange, T>>()
        var start = 0
        for (i in 1..values.size) {
            if (i == values.size || values[i] != values[start]) {
                out += (start until i) to values[start]
                start = i
            }
        }
        return out
    }

    private fun days(r: IntRange) = if (r.first == r.last) DAYS[r.first] else "${DAYS[r.first]}–${DAYS[r.last]}"

    /** «Пн–Пт: 1 ч», «Сб–Вс: 2 ч»; 0 — «нельзя»; одинаково — «Каждый день: 2 ч». */
    fun weekText(limits: List<Int>): List<String> {
        val r = runs(limits)
        if (r.size == 1) return listOf("Каждый день: ${if (limits[0] == 0) "нельзя" else TimeText.minutes(limits[0])}")
        return r.map { (range, m) -> "${days(range)}: ${if (m == 0) "нельзя" else TimeText.minutes(m)}" }
    }

    fun nightText(list: List<NightInterval>): List<String> {
        if (list.isEmpty()) return listOf("Нет")
        val perDay = (1..7).map { d -> list.filter { it.weekday == d }.sortedBy { it.startMin }.joinToString(", ") { "с ${ControlEngine.hm(it.startMin)} до ${ControlEngine.hm(it.endMin)}" } }
        return runs(perDay).filter { it.second.isNotEmpty() }.map { (range, t) -> "${days(range)}: $t" }
    }
}

@Composable
private fun BottomBar(onPiggy: () -> Unit, onAsk: () -> Unit, onRules: () -> Unit, onParent: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Color(0x730B1D5C)).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LobbyButton("Взять из копилки", LobbyButtonKind.GREEN, onPiggy, Modifier.weight(1f), height = 58.dp, fontSize = 16.sp, leading = { Coin(26.dp) })
            LobbyButton("Попросить ещё", LobbyButtonKind.GOLD, onAsk, Modifier.weight(1f), height = 58.dp, fontSize = 17.sp)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            LinkText("Мои правила", Lobby.Gold, onRules)
            LinkText("Настройки (родитель)", Lobby.Sub, onParent)
        }
    }
}

@Composable
private fun LinkText(text: String, color: Color, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        LobbyText(text, 15.sp, color, FontWeight.ExtraBold)
    }
}

/** «Взять из копилки» (R16, макет): сколько, куда (только группы, считающиеся в копилку — решение Б), подтверждение. */
@Composable
private fun PiggySheet(s: TodayState, initialGroup: Long, onClose: () -> Unit, onDone: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    // Решение Б + R3: копилка — только в игры/соцсети и не в группу, закрытую сегодня (лимит 0)
    val targets = s.groups.map { it.today }.filter { it.group.restricted && it.limitMin > 0 }
    var amount by remember { mutableIntStateOf(0) }
    var groupId by remember { mutableLongStateOf(targets.firstOrNull { it.group.id == initialGroup }?.group?.id ?: targets.firstOrNull()?.group?.id ?: -1L) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val options = Piggy.options(s.piggy)
    val groupName = targets.firstOrNull { it.group.id == groupId }?.group?.name ?: ""
    Column(
        Modifier.fillMaxWidth().lobbyPanel(radius = 28.dp).padding(18.dp).safeDrawingPadding(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedText("Взять из копилки", 24.sp, modifier = Modifier.weight(1f))
            PiggyPill(s.piggy)
        }
        when {
            s.nightUntil != null -> LobbyText("Сейчас запретные часы. Из копилки можно взять с ${TimeText.hhmm(s.nightUntil.toLocalTime())}", 15.sp, Color.White)
            s.breakUntilMs != null -> LobbyText("Сейчас перерыв — из копилки взять нельзя", 15.sp, Color.White)
            s.piggy <= 0 -> LobbyText("В копилке пока пусто. Не трать всё время — и в полночь сюда придут минуты", 15.sp, Color.White)
            else -> {
                LobbyText("Сколько взять", 15.sp, weight = FontWeight.ExtraBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    options.forEachIndexed { i, (m, ok) ->
                        val all = i == options.lastIndex && options.size > 3
                        LobbyButton(if (all) "Всё" else "$m мин", if (amount == m) LobbyButtonKind.GOLD else LobbyButtonKind.NAVY, { amount = m }, Modifier.weight(1f), enabled = ok, height = 48.dp, fontSize = 15.sp)
                    }
                }
                options.firstOrNull { !it.second }?.let { LobbyText("${it.first} мин нельзя: в копилке ${TimeText.minutes(s.piggy)}", 13.sp) }
                LobbyText("Куда", 15.sp, weight = FontWeight.ExtraBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    targets.forEach { g ->
                        LobbyButton(g.group.name, if (groupId == g.group.id) LobbyButtonKind.GOLD else LobbyButtonKind.NAVY, { groupId = g.group.id }, Modifier.weight(1f), height = 48.dp, fontSize = 15.sp)
                    }
                }
                if (amount > 0 && groupId > 0) {
                    Column(Modifier.fillMaxWidth().lobbyPanel(Color(0xFF0E1F66), radius = 18.dp).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        OutlinedText("Взять ${TimeText.minutes(amount)} в «$groupName»?", 19.sp, align = TextAlign.Center)
                        LobbyText("В копилке останется ${TimeText.minutes(s.piggy - amount)}", 14.sp, align = TextAlign.Center)
                    }
                }
                error?.let { LobbyText(it, 14.sp, Color(0xFFFFB199)) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LobbyButton("Отмена", LobbyButtonKind.NAVY, onClose, Modifier.weight(1f))
            LobbyButton(
                if (busy) "Беру…" else "Взять", LobbyButtonKind.GREEN,
                {
                    if (!busy) {
                        busy = true
                        scope.launch {
                            val why = ControlEngine.takePiggy(groupId, amount)
                            busy = false
                            if (why == null) onDone("Добавлено ${TimeText.minuteWord(amount)}") else error = why
                        }
                    }
                },
                Modifier.weight(1f),
                enabled = !busy && amount > 0 && groupId > 0 && s.nightUntil == null && s.breakUntilMs == null,
            )
        }
    }
}

/** «Попросить ещё» (С2, FR-13): PIN родителя на своей клавиатуре, кому, сколько. */
@Composable
private fun AskSheet(s: TodayState, initialGroup: Long, onClose: () -> Unit, onDone: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val groups: List<GroupNow> = s.groups
    var groupId by remember { mutableLongStateOf(groups.firstOrNull { it.today.group.id == initialGroup }?.today?.group?.id ?: groups.firstOrNull()?.today?.group?.id ?: -1L) }
    var amount by remember { mutableIntStateOf(30) }
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val groupName = groups.firstOrNull { it.today.group.id == groupId }?.today?.group?.name ?: ""
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Color.White).padding(18.dp).safeDrawingPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Позови родителя", style = Adult.title)
        Text("Время добавит только родитель", style = Adult.muted)
        Text("Кому добавить время", style = Adult.small)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEach { g -> AdultChip(g.today.group.name, groupId == g.today.group.id, Modifier.weight(1f)) { groupId = g.today.group.id } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(15, 30, 60).forEach { m -> AdultChip("+$m мин", amount == m, Modifier.weight(1f)) { amount = m } }
        }
        PinDots(pin.length)
        error?.let { Text(it, style = Adult.error) }
        Keypad(onDigit = { d -> if (pin.length < 8) { pin += d; error = null } }, onErase = { pin = pin.dropLast(1) })
        AdultButton("Добавить $amount мин в «$groupName»", primary = true, enabled = pin.length >= 4 && !busy && groupId > 0) {
            busy = true
            scope.launch {
                when (val r = Graph.security.checkPin(pin)) {
                    PinResult.Ok -> {
                        if (ControlEngine.addBonus(groupId, amount)) onDone("Добавлено ${TimeText.minuteWord(amount)}") else error = "Не получилось — группы нет"
                    }
                    is PinResult.Wrong -> error = if (r.lockedMs > 0) "Слишком много попыток. Подождите ${TimeText.countdown(r.lockedMs / 1000)}" else "Неверный PIN. Осталось попыток: ${r.attemptsLeft}"
                    is PinResult.Locked -> error = "Слишком много попыток. Подождите ${TimeText.countdown(r.remainingMs / 1000)}"
                }
                pin = ""
                busy = false
            }
        }
        Text("Отмена", style = Adult.link, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { onClose() }.padding(top = 14.dp))
    }
}
