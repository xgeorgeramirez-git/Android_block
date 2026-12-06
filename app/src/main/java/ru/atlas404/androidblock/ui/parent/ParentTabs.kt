package ru.atlas404.androidblock.ui.parent

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.atlas404.androidblock.Graph
import ru.atlas404.androidblock.control.AdultButton
import ru.atlas404.androidblock.control.ControlEngine
import ru.atlas404.androidblock.control.GroupNow
import ru.atlas404.androidblock.data.M2Settings
import ru.atlas404.androidblock.domain.BreakConfig
import ru.atlas404.androidblock.domain.GroupKind
import ru.atlas404.androidblock.domain.NightInterval
import ru.atlas404.androidblock.domain.TimeText
import ru.atlas404.androidblock.ui.child.Rules
import ru.atlas404.androidblock.ui.lobby.Coin
import ru.atlas404.androidblock.ui.lobby.Sticker
import ru.atlas404.androidblock.ui.lobby.StickerCache
import ru.atlas404.androidblock.ui.lobby.colorsOf

// ---------- общие детали взрослого вида ----------

@Composable
fun AdultCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White).border(1.dp, Adult.Line, RoundedCornerShape(16.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { content() }
}

@Composable
fun AdultBar(fraction: Float, color: Color) {
    Canvas(Modifier.fillMaxWidth().height(10.dp)) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(Color(0xFFE3E8F2), cornerRadius = r)
        val f = fraction.coerceIn(0f, 1f)
        if (f > 0f) drawRoundRect(color, size = Size(size.width * f, size.height), cornerRadius = r)
    }
}

@Composable
fun Dot(color: Color, size: Int = 12) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(color))
}

@Composable
fun BackTitle(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).border(1.dp, Adult.Line, RoundedCornerShape(12.dp))
                .clickable(role = Role.Button) { onBack() }.semantics { contentDescription = "Назад" },
            contentAlignment = Alignment.Center,
        ) { Text("←", style = Adult.title) }
        Text(title, style = Adult.h1, modifier = Modifier.weight(1f))
    }
}

/** Степпер «− 45 мин +». */
@Composable
fun Stepper(value: String, onMinus: () -> Unit, onPlus: () -> Unit, minusEnabled: Boolean = true, plusEnabled: Boolean = true) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        StepButton("−", "Меньше", minusEnabled, onMinus)
        Text(value, style = Adult.bodyStrong, textAlign = TextAlign.Center, modifier = Modifier.width(96.dp))
        StepButton("+", "Больше", plusEnabled, onPlus)
    }
}

@Composable
private fun StepButton(t: String, desc: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(10.dp)).background(Color.White).border(1.dp, Adult.Line, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) { Text(t, style = Adult.title.copy(color = if (enabled) Adult.Ink else Adult.Line)) }
}

@Composable
fun Toast(text: String?) {
    if (text == null) return
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text(text, style = Adult.bodyStrong.copy(color = Color.White), modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Adult.Ink).padding(horizontal = 16.dp, vertical = 12.dp))
    }
}

/** Показ результата действия (ТЗ 8.0 п. 7). */
@Composable
fun rememberToast(): Pair<String?, (String) -> Unit> {
    var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(text) {
        if (text != null) {
            delay(2500)
            text = null
        }
    }
    return text to { t: String -> text = t }
}

fun groupColor(kind: GroupKind): Color = colorsOf(kind).badge

// ---------- Группы (FR-3) ----------

@Composable
fun GroupsTab() {
    val s by ControlEngine.state.collectAsState()
    var editing by remember { mutableStateOf<Long?>(null) }
    var creating by remember { mutableStateOf(false) }
    if (editing != null || creating) {
        GroupEditor(editing, onBack = { editing = null; creating = false })
        return
    }
    val scope = rememberCoroutineScope()
    val (toast, show) = rememberToast()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Группы", style = Adult.h1)
        if (!s.accountingOn) Text("Учёт времени выключен — выдайте «Статистику использования» в «Настройках» → «Проверить разрешения».", style = Adult.error)
        s.groups.forEach { g -> GroupCard(g, onOpen = { editing = g.today.group.id }) { m -> scope.launch { ControlEngine.addBonus(g.today.group.id, m); show("Добавлено ${TimeText.minuteWord(m)}") } } }
        AdultButton("+ Новая группа", primary = false) { creating = true }
        Toast(toast)
    }
}

@Composable
private fun GroupCard(g: GroupNow, onOpen: () -> Unit, onAdd: (Int) -> Unit) {
    val t = g.today
    val leftMin = t.remainingSec / 60
    AdultCard {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = onOpen), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Dot(groupColor(t.group.kind))
            Text(t.group.name, style = Adult.title, modifier = Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    when {
                        t.closedToday -> "сегодня нельзя"
                        t.timeUp -> "время вышло"
                        else -> "осталось ${TimeText.seconds(t.remainingSec)}"
                    },
                    style = Adult.bodyStrong.copy(color = if (t.closedToday || t.timeUp) Adult.Red else Adult.remainColor(leftMin)),
                )
                Text("из ${TimeText.minutes(t.givenMin)}", style = Adult.small)
            }
            Text("›", style = Adult.title.copy(color = Adult.Muted))
        }
        AdultBar(if (t.givenMin > 0) t.remainingSec / (t.givenMin * 60f) else 0f, Adult.remainBar(leftMin))
        Text(Rules.weekText(g.weekLimits).joinToString(" · "), style = Adult.small)
        Text(if (g.apps.isEmpty()) "Приложений пока нет — добавьте во вкладке «Приложения»" else g.apps.joinToString(", "), style = Adult.small)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Добавить сегодня", style = Adult.small, modifier = Modifier.weight(1f))
            listOf(15, 30, 60).forEach { m -> PlusChip("+$m") { onAdd(m) } }
        }
    }
}

@Composable
fun PlusChip(text: String, onClick: () -> Unit) {
    Box(
        Modifier.heightIn(min = 48.dp).width(56.dp).clip(RoundedCornerShape(10.dp)).background(Adult.PlusBg).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Adult.bodyStrong.copy(color = Adult.PlusText)) }
}

private val DAY_NAMES = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

/** Группа: название, лимит по дням недели (шаг 15 мин), быстрые кнопки, приложения, удаление (FR-3). */
@Composable
private fun GroupEditor(groupId: Long?, onBack: () -> Unit) {
    val s by ControlEngine.state.collectAsState()
    val g = s.groups.firstOrNull { it.today.group.id == groupId }
    var name by remember(groupId) { mutableStateOf(g?.today?.group?.name ?: "") }
    val limits = remember(groupId) { mutableStateListOf(*(g?.weekLimits ?: List(7) { 60 }).toTypedArray()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val (toast, show) = rememberToast()
    androidx.activity.compose.BackHandler { onBack() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackTitle(if (groupId == null) "Новая группа" else name.ifBlank { "Группа" }, onBack)
        OutlinedTextField(value = name, onValueChange = { name = it.take(30) }, label = { Text("Название") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text("Время на день", style = Adult.h2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdultButton("Одинаково на все дни", primary = false, modifier = Modifier.weight(1f)) { for (i in 1..6) limits[i] = limits[0] }
            AdultButton("Будни / выходные", primary = false, modifier = Modifier.weight(1f)) {
                for (i in 1..4) limits[i] = limits[0]
                limits[6] = limits[5]
            }
        }
        AdultCard {
            DAY_NAMES.forEachIndexed { i, d ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(d, style = Adult.bodyStrong, modifier = Modifier.width(40.dp))
                    Spacer(Modifier.weight(1f))
                    Stepper(
                        if (limits[i] == 0) "нельзя" else TimeText.minutes(limits[i]),
                        onMinus = { limits[i] = (limits[i] - 15).coerceAtLeast(0) },
                        onPlus = { limits[i] = (limits[i] + 15).coerceAtMost(24 * 60) },
                        minusEnabled = limits[i] > 0,
                    )
                }
            }
        }
        Text("Шаг — 15 минут. «Нельзя» — в этот день группа закрыта. Для «Будни / выходные» задайте понедельник и субботу.", style = Adult.small)
        if (g != null) {
            Text("Приложения в группе", style = Adult.h2)
            Text(if (g.apps.isEmpty()) "Пока нет. Добавить — во вкладке «Приложения»." else g.apps.joinToString(", "), style = Adult.body)
        }
        AdultButton("Сохранить", primary = true, enabled = name.isNotBlank()) {
            scope.launch {
                val id = groupId ?: Graph.groups.create(name)
                Graph.groups.save(id, name, limits.toList())
                ControlEngine.poke()
                show("Изменения действуют сразу")
                if (groupId == null) onBack()
            }
        }
        Toast(toast)
        if (groupId != null) {
            Text(
                "Удалить группу",
                style = Adult.bodyStrong.copy(color = Adult.Red),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { confirmDelete = true }.padding(top = 12.dp),
            )
        }
    }
    if (confirmDelete && groupId != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Удалить «$name»?") },
            text = { Text("Приложения группы станут свободными: без лимита.") },
            confirmButton = { TextButton(onClick = { scope.launch { Graph.groups.delete(groupId); ControlEngine.poke(); confirmDelete = false; onBack() } }) { Text("Удалить") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Отмена") } },
        )
    }
}

// ---------- Правила: копилка, запретные часы, перерыв, сообщение ----------

private enum class RulesPage { LIST, PIGGY, NIGHT, BREAK, MESSAGE }

@Composable
fun RulesTab() {
    var page by remember { mutableStateOf(RulesPage.LIST) }
    val back = { page = RulesPage.LIST }
    when (page) {
        RulesPage.LIST -> RulesList { page = it }
        RulesPage.PIGGY -> PiggyScreen(back)
        RulesPage.NIGHT -> NightScreen(back)
        RulesPage.BREAK -> BreakScreen(back)
        RulesPage.MESSAGE -> MessageScreen(back)
    }
}

@Composable
private fun RulesList(open: (RulesPage) -> Unit) {
    val s by ControlEngine.state.collectAsState()
    val scope = rememberCoroutineScope()
    val (toast, show) = rememberToast()
    val recent by Graph.messages.observeRecent(1).collectAsState(initial = emptyList())
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Правила", style = Adult.h1)
        RuleRow({ Coin(26.dp) }, "Копилка: ${TimeText.minutes(s.piggy)}", "${TimeText.minutes(s.piggyPerTen)} за каждые 10 неистраченных") { open(RulesPage.PIGGY) }
        AdultCard {
            RuleRowInner({ Dot(Color(0xFF7B6CFF), 16) }, "Запретные часы", Rules.nightText(s.night).joinToString(" · ")) { open(RulesPage.NIGHT) }
            if (s.night.isNotEmpty()) {
                AdultButton(if (s.nightWaived) "Сегодня запретные часы сняты" else "Сегодня запретные часы не действуют", primary = false, enabled = !s.nightWaived) {
                    scope.launch { ControlEngine.waiveNight(); show("Сегодня запретные часы не действуют") }
                }
            }
        }
        RuleRow(
            { Dot(Color(0xFFE88A00), 16) }, "Перерыв на отдых",
            if (s.breakCfg.enabled) "После ${TimeText.minutes(s.breakCfg.playMin)} — отдых ${TimeText.minutes(s.breakCfg.restMin)}" else "Выключен",
        ) { open(RulesPage.BREAK) }
        val last = recent.firstOrNull()
        RuleRow(
            { Dot(Adult.Blue, 16) }, "Сообщение ребёнку",
            when {
                last == null -> "Написать"
                last.ackAt != null -> "Последнее прочитано в ${TimeText.hhmm(localTime(last.ackAt))}"
                last.shownAt != null -> "Последнее показано, ещё не прочитано"
                else -> "Последнее ждёт показа"
            },
        ) { open(RulesPage.MESSAGE) }
        Text("Правила действуют на «Игры», «Соцсети» и ваши группы. «Учёба» не закрывается запретными часами и перерывом и не идёт в копилку.", style = Adult.small)
        Toast(toast)
    }
}

private fun localTime(ms: Long) = java.time.LocalTime.ofInstant(java.time.Instant.ofEpochMilli(ms), java.time.ZoneId.systemDefault())

@Composable
private fun RuleRow(icon: @Composable () -> Unit, title: String, sub: String, onClick: () -> Unit) {
    AdultCard { RuleRowInner(icon, title, sub, onClick) }
}

@Composable
private fun RuleRowInner(icon: @Composable () -> Unit, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        icon()
        Column(Modifier.weight(1f)) {
            Text(title, style = Adult.h2)
            Text(sub, style = Adult.small)
        }
        Text("›", style = Adult.title.copy(color = Adult.Muted))
    }
}

/** Копилка (R16): баланс, «N мин за каждые 10», история. */
@Composable
private fun PiggyScreen(onBack: () -> Unit) {
    val s by ControlEngine.state.collectAsState()
    val history by Graph.time.observePiggyHistory(30).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    androidx.activity.compose.BackHandler { onBack() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackTitle("Копилка", onBack)
        AdultCard {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Coin(48.dp)
                Column {
                    Text(TimeText.minutes(s.piggy), style = Adult.big)
                    Text(if (s.childName.isBlank()) "в копилке" else "в копилке у ${s.childName}", style = Adult.muted)
                }
            }
        }
        AdultCard {
            Text("Бонус за неистраченное время", style = Adult.h2)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("за каждые 10 мин", style = Adult.muted, modifier = Modifier.weight(1f))
                Stepper(
                    TimeText.minutes(s.piggyPerTen),
                    onMinus = { scope.launch { Graph.m2.setPiggyPerTen(s.piggyPerTen - 1); ControlEngine.poke() } },
                    onPlus = { scope.launch { Graph.m2.setPiggyPerTen(s.piggyPerTen + 1); ControlEngine.poke() } },
                    minusEnabled = s.piggyPerTen > 0,
                    plusEnabled = s.piggyPerTen < 10,
                )
            }
            Text("В полночь: не потратил 25 мин из «Игр» и «Соцсетей» → +${s.piggyPerTen * 2} мин. Неполные 10 мин и «Учёба» не считаются.", style = Adult.small)
        }
        Text("История", style = Adult.h2)
        AdultCard {
            if (history.isEmpty()) Text("Пока пусто", style = Adult.muted)
            history.forEach { h ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(dayText(h.day), style = Adult.bodyStrong)
                        Text(if (h.minutes < 0) "взял в «${h.note}»" else h.note, style = Adult.small)
                    }
                    Text(
                        (if (h.minutes > 0) "+" else "−") + TimeText.minutes(kotlin.math.abs(h.minutes)),
                        style = Adult.bodyStrong.copy(color = if (h.minutes > 0) Adult.Green else Adult.Orange),
                    )
                }
            }
        }
    }
}

private fun dayText(day: String): String = runCatching {
    java.time.LocalDate.parse(day).format(java.time.format.DateTimeFormatter.ofPattern("EE, d MMM", java.util.Locale("ru")))
}.getOrDefault(day)

/** Запретные часы (R17): интервалы по дням недели, через полночь; «Как в понедельник — на все будни»; снять на сегодня. */
@Composable
private fun NightScreen(onBack: () -> Unit) {
    val s by ControlEngine.state.collectAsState()
    val list = remember(s.night) { mutableStateListOf(*s.night.toTypedArray()) }
    var adding by remember { mutableStateOf<Int?>(null) }
    var start by remember { mutableIntStateOf(21 * 60) }
    var end by remember { mutableIntStateOf(7 * 60) }
    val scope = rememberCoroutineScope()
    val (toast, show) = rememberToast()
    androidx.activity.compose.BackHandler { onBack() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackTitle("Запретные часы", onBack)
        Text("В эти часы закрыты «Игры», «Соцсети» и ваши группы. Учёба, звонки, SMS и свободные приложения работают. Интервал может идти через полночь.", style = Adult.muted)
        AdultCard {
            DAY_NAMES.forEachIndexed { i, d ->
                val wd = i + 1
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(d, style = Adult.bodyStrong, modifier = Modifier.width(40.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val day = list.filter { it.weekday == wd }
                        if (day.isEmpty()) Text("нет", style = Adult.muted)
                        day.forEach { n ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${ControlEngine.hm(n.startMin)}–${ControlEngine.hm(n.endMin)}", style = Adult.bodyStrong.copy(color = Color(0xFF3D2FB0)), modifier = Modifier.weight(1f))
                                TextButton(onClick = { list.remove(n) }) { Text("Убрать") }
                            }
                        }
                    }
                    TextButton(onClick = { adding = wd }) { Text("+ Время") }
                }
            }
        }
        val a = adding
        if (a != null) {
            AdultCard {
                Text("${DAY_NAMES[a - 1]}: новый интервал", style = Adult.h2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("с", style = Adult.muted, modifier = Modifier.width(32.dp))
                    Stepper(ControlEngine.hm(start), { start = (start - 30 + 1440) % 1440 }, { start = (start + 30) % 1440 })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("до", style = Adult.muted, modifier = Modifier.width(32.dp))
                    Stepper(ControlEngine.hm(end), { end = (end - 30 + 1440) % 1440 }, { end = (end + 30) % 1440 })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AdultButton("Отмена", primary = false, modifier = Modifier.weight(1f)) { adding = null }
                    AdultButton("Добавить", primary = true, modifier = Modifier.weight(1f), enabled = start != end) {
                        list += NightInterval(a, start, end)
                        adding = null
                    }
                }
            }
        }
        AdultButton("Как в понедельник — на все будни", primary = false) {
            val mon = list.filter { it.weekday == 1 }
            list.removeAll { it.weekday in 2..5 }
            for (wd in 2..5) mon.forEach { list += it.copy(weekday = wd) }
        }
        AdultCard {
            Text("Только сегодня", style = Adult.h2)
            Text("Копилка и «+15» запретные часы не снимают — только эта кнопка. Запишется в журнал.", style = Adult.small)
            AdultButton(if (s.nightWaived) "Сегодня запретные часы сняты" else "Сегодня запретные часы не действуют", primary = false, enabled = !s.nightWaived) {
                scope.launch { ControlEngine.waiveNight(); show("Сегодня запретные часы не действуют") }
            }
        }
        AdultButton("Сохранить", primary = true) {
            scope.launch {
                Graph.time.saveNight(list.toList())
                ControlEngine.poke()
                show("Изменения действуют сразу")
            }
        }
        Toast(toast)
    }
}

/** Перерыв на отдых (R18). */
@Composable
private fun BreakScreen(onBack: () -> Unit) {
    val s by ControlEngine.state.collectAsState()
    var on by remember { mutableStateOf(s.breakCfg.enabled) }
    var play by remember { mutableIntStateOf(s.breakCfg.playMin) }
    var rest by remember { mutableIntStateOf(s.breakCfg.restMin) }
    var msg by remember { mutableStateOf(s.breakMessage) }
    val scope = rememberCoroutineScope()
    val (toast, show) = rememberToast()
    androidx.activity.compose.BackHandler { onBack() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        BackTitle("Перерыв на отдых", onBack)
        AdultCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Перерыв включён", style = Adult.h2, modifier = Modifier.weight(1f))
                Switch(checked = on, onCheckedChange = { on = it })
            }
        }
        AdultCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Через сколько игры", style = Adult.bodyStrong)
                    Text("подряд в «Играх» и «Соцсетях»", style = Adult.small)
                }
                Stepper(TimeText.minutes(play), { play = (play - 5).coerceAtLeast(15) }, { play = (play + 5).coerceAtMost(240) }, play > 15, play < 240)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Отдых", style = Adult.bodyStrong)
                    Text("приложения групп закрыты", style = Adult.small)
                }
                Stepper(TimeText.minutes(rest), { rest = (rest - 5).coerceAtLeast(5) }, { rest = (rest + 5).coerceAtMost(60) }, rest > 5, rest < 60)
            }
        }
        OutlinedTextField(value = msg, onValueChange = { msg = it.take(120) }, label = { Text("Сообщение на экране перерыва") }, modifier = Modifier.fillMaxWidth())
        Text(
            "После ${TimeText.minutes(play)} в играх и соцсетях подряд ребёнок увидит «Через 5 минут перерыв на ${TimeText.minutes(rest)}», затем они закроются на ${TimeText.minutes(rest)}. " +
                "Если 5 мин и больше не играл (экран погашен, другие приложения) — счёт начинается заново. Учёба не считается, перерыв не тратит лимит.",
            style = Adult.body.copy(color = Color(0xFF1C3A8F)),
            modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Adult.BlueBg).padding(14.dp),
        )
        AdultButton("Сохранить", primary = true) {
            scope.launch {
                Graph.m2.saveBreak(BreakConfig(enabled = on, playMin = play, restMin = rest), msg.ifBlank { M2Settings.DEFAULT_BREAK_MSG })
                ControlEngine.poke()
                show("Изменения действуют сразу")
            }
        }
        Toast(toast)
    }
}

/** Сообщение ребёнку (FR-17): текст до 300 знаков, стикер (решение А) или «Без стикера». */
@Composable
private fun MessageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val codes = remember { StickerCache.all(context) }
    var text by remember { mutableStateOf("") }
    var sticker by remember { mutableStateOf<String?>("017") }
    val recent by Graph.messages.observeRecent(5).collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val (toast, show) = rememberToast()
    androidx.activity.compose.BackHandler { onBack() }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BackTitle("Сообщение ребёнку", onBack)
        OutlinedTextField(value = text, onValueChange = { text = it.take(300) }, label = { Text("Текст") }, minLines = 2, modifier = Modifier.fillMaxWidth())
        Text("${text.length} / 300", style = Adult.small, modifier = Modifier.align(Alignment.End))
        AdultButton("Показать ребёнку", primary = true, enabled = text.isNotBlank()) {
            scope.launch {
                Graph.messages.send(text, sticker)
                ControlEngine.poke()
                text = ""
                show("Сообщение появится на экране ребёнка")
            }
        }
        Text("Появится поверх экрана сразу, как вы выйдете из программы, или когда ребёнок включит экран.", style = Adult.small)
        Toast(toast)
        recent.firstOrNull()?.let { m ->
            Text(
                "Последнее: «${m.text.take(40)}» — " + when {
                    m.ackAt != null -> "прочитано в ${TimeText.hhmm(localTime(m.ackAt))}"
                    m.shownAt != null -> "показано, ещё не прочитано"
                    else -> "ждёт показа"
                },
                style = Adult.small.copy(color = if (m.ackAt != null) Adult.Green else Adult.Muted),
            )
        }
        Text("Стикер", style = Adult.h2)
        LazyVerticalGrid(columns = GridCells.Fixed(4), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            item {
                StickerCell(sticker == null, "Без стикера", { sticker = null }) { Text("Без стикера", style = Adult.small, textAlign = TextAlign.Center) }
            }
            items(codes) { c ->
                StickerCell(sticker == c, "Стикер $c", { sticker = c }) { Sticker(c, 56.dp) }
            }
        }
    }
}

@Composable
private fun StickerCell(selected: Boolean, desc: String, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier.height(72.dp).clip(RoundedCornerShape(12.dp)).background(if (selected) Adult.BlueBg else Color.White)
            .border(if (selected) 2.dp else 1.dp, if (selected) Adult.Blue else Adult.Line, RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** Настройки M2 (FR-8): имя ребёнка (решение Г), первое предупреждение (1–15 мин). */
@Composable
fun ChildSettingsCard() {
    val name by Graph.m2.observeChildName().collectAsState(initial = "")
    val warn by Graph.m2.observeWarnFirst().collectAsState(initial = 5)
    var draft by remember(name) { mutableStateOf(name) }
    val scope = rememberCoroutineScope()
    val (toast, show) = rememberToast()
    AdultCard {
        OutlinedTextField(value = draft, onValueChange = { draft = it.take(30) }, label = { Text("Имя ребёнка — для «Привет, …!»") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        if (draft != name) {
            AdultButton("Сохранить имя", primary = true) { scope.launch { Graph.m2.setChildName(draft); ControlEngine.poke(); show("Сохранено") } }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Первое предупреждение", style = Adult.bodyStrong)
                Text("второе — всегда за 1 мин", style = Adult.small)
            }
            Stepper(
                "за ${TimeText.minutes(warn)}",
                onMinus = { scope.launch { Graph.m2.setWarnFirst(warn - 1) } },
                onPlus = { scope.launch { Graph.m2.setWarnFirst(warn + 1) } },
                minusEnabled = warn > 1,
                plusEnabled = warn < 15,
            )
        }
        Toast(toast)
    }
}

@Suppress("unused")
private fun unused(o: Offset) = o
