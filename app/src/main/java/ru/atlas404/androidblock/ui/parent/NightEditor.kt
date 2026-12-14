@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

package ru.atlas404.androidblock.ui.parent

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import ru.atlas404.androidblock.Graph
import ru.atlas404.androidblock.control.AdultButton
import ru.atlas404.androidblock.control.ControlEngine
import ru.atlas404.androidblock.domain.NightHours
import ru.atlas404.androidblock.domain.NightPlan
import ru.atlas404.androidblock.domain.NightSpan

/** Что выбирается листом «час + минуты»: время группы дней или интервал [index] дня [day]; [end] — «до». */
private sealed interface PickTarget {
    val end: Boolean

    data class Group(val range: IntRange, val title: String, override val end: Boolean) : PickTarget
    data class Day(val day: Int, val index: Int, override val end: Boolean) : PickTarget
}

private enum class NightPage { MAIN, DAYS }

private val DAY_SHORT = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
private val DAY_FULL = listOf("Понедельник", "Вторник", "Среда", "Четверг", "Пятница", "Суббота", "Воскресенье")
private val VIOLET = Color(0xFF5B4BD6)

/**
 * FB4-5, макет plans/design-0.2.3/mock-night-editor.png (согласован 14.12.2026): «Будни» и «Выходные» — по одному
 * времени, нажатие на время → лист «час + минуты» → «Готово» ЗАМЕНЯЕТ время; «Разное время по дням» — у дня своё время,
 * переключатель и «Добавить второй интервал»; «Только сегодня». Сохранение — слитыми интервалами (NightHours.normalize).
 */
@Composable
fun NightEditor(onBack: () -> Unit) {
    val s by ControlEngine.state.collectAsState()
    val scope = rememberCoroutineScope()
    val (toast, show) = rememberToast()
    // Читаем из базы, а не из состояния двигателя: пустой список до первого тика не должен стать «запрета нет» при сохранении
    var saved by remember { mutableStateOf<NightPlan?>(null) }
    var plan by remember { mutableStateOf<NightPlan?>(null) }
    var page by remember { mutableStateOf(NightPage.MAIN) }
    var pick by remember { mutableStateOf<PickTarget?>(null) }
    var dayEdit by remember { mutableStateOf<Int?>(null) }
    var askLeave by remember { mutableStateOf(false) }
    val last = remember { mutableMapOf<IntRange, NightSpan>() } // время группы до выключения — вернуть при включении
    LaunchedEffect(Unit) {
        val p = NightPlan.of(Graph.time.night())
        saved = p
        plan = p
    }
    val p = plan
    var saving by remember { mutableStateOf(false) }
    val sv = saved
    val dirty = p != null && sv != null && !p.sameAs(sv) // по сохраняемым интервалам (ревью FB4, M-1)
    fun leave() {
        when {
            pick != null -> pick = null
            dayEdit != null -> dayEdit = null
            page == NightPage.DAYS -> page = NightPage.MAIN
            dirty -> askLeave = true
            else -> onBack()
        }
    }
    fun save(then: () -> Unit = {}) {
        val cur = plan ?: return
        if (cur.problem() != null || saving) return
        saving = true // двойное нажатие — одно сохранение (ревью FB4, M-2)
        scope.launch {
            try {
                val list = cur.toIntervals()
                Graph.time.saveNight(list)
                ControlEngine.poke()
                val norm = NightPlan.of(list)
                saved = norm
                plan = norm
                show("Изменения действуют сразу")
                then()
            } finally {
                saving = false
            }
        }
    }
    androidx.activity.compose.BackHandler { leave() }

    val sheetOpen = pick != null || dayEdit != null
    Box(Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }) {
        // Пока открыт лист — экранный чтец не уходит под затемнение (ревью FB4, M-4)
        Column(Modifier.fillMaxSize().then(if (sheetOpen) Modifier.clearAndSetSemantics {} else Modifier)) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (p == null) {
                    BackTitle("Запретные часы", onBack)
                    return@Column
                }
                when (page) {
                    NightPage.MAIN -> {
                        BackTitle("Запретные часы") { leave() }
                        Text("В эти часы закрыто всё, кроме звонков, сообщений, будильника и этой программы. Нажмите на время, чтобы изменить.", style = Adult.muted)
                        Period(p, NightPlan.WEEKDAYS, "Будни", "понедельник – пятница", "wd", last, onChange = { plan = it }) { end -> pick = PickTarget.Group(NightPlan.WEEKDAYS, "Будни", end) }
                        Period(p, NightPlan.WEEKEND, "Выходные", "суббота и воскресенье", "we", last, onChange = { plan = it }) { end -> pick = PickTarget.Group(NightPlan.WEEKEND, "Выходные", end) }
                        AdultCard {
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { page = NightPage.DAYS }.testTag("night-days"),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("Разное время по дням", style = Adult.h2)
                                    Text("Например, в пятницу — до 23:00", style = Adult.small)
                                }
                                Text("›", style = Adult.title.copy(color = Adult.Muted))
                            }
                        }
                        AdultCard {
                            Text("Только сегодня", style = Adult.h2)
                            Text("Копилка и «+15» запретные часы не снимают — только эта кнопка. Запишется в журнал.", style = Adult.small)
                            AdultButton(if (s.nightWaived) "Сегодня запретные часы сняты" else "Сегодня запретные часы не действуют", primary = false, enabled = !s.nightWaived && s.night.isNotEmpty()) {
                                scope.launch { ControlEngine.waiveNight(); show("Сегодня запретные часы не действуют") }
                            }
                        }
                    }
                    NightPage.DAYS -> {
                        BackTitle("Разное время по дням") { page = NightPage.MAIN }
                        Text("Нажмите на день, чтобы изменить его время или добавить второй интервал; переключатель — включить или выключить запрет в этот день.", style = Adult.muted)
                        AdultCard {
                            (1..7).forEach { d -> DayRow(p, d, onOpen = { dayEdit = d }) { on -> plan = if (on) p.dayOn(d) else p.setDay(d, emptyList()) } }
                        }
                        Text("Нужен ещё и дневной запрет (например, на время уроков)? Нажмите на день → «Добавить второй интервал».", style = Adult.small)
                    }
                }
                Toast(toast)
            }
            if (p != null) SaveBar(p.problem(), dirty, saving) { save() }
        }
        val d = dayEdit
        if (p != null && d != null && pick == null) {
            Sheet(onDismiss = { dayEdit = null }) { DaySheet(p, d, onChange = { plan = it }, onPick = { idx, end -> pick = PickTarget.Day(d, idx, end) }) { dayEdit = null } }
        }
        val t = pick
        if (p != null && t != null) {
            val cur = when (t) {
                is PickTarget.Group -> p.common(t.range) ?: NightPlan.DEFAULT
                is PickTarget.Day -> p.day(t.day).getOrNull(t.index) ?: NightPlan.DEFAULT
            }
            val title = when (t) {
                is PickTarget.Group -> t.title
                is PickTarget.Day -> DAY_FULL[t.day - 1]
            } + if (t.end) ": до какого часа" else ": с какого часа"
            Sheet(onDismiss = { pick = null }) {
                TimePicker(title, if (t.end) cur.endMin else cur.startMin) { v ->
                    val span = if (t.end) cur.copy(endMin = v) else cur.copy(startMin = v)
                    plan = when (t) {
                        is PickTarget.Group -> p.setGroup(t.range, span)
                        is PickTarget.Day -> p.setDay(t.day, p.day(t.day).toMutableList().also { l -> if (t.index < l.size) l[t.index] = span else l += span })
                    }
                    pick = null
                }
            }
        }
        if (askLeave) {
            // Ревью FB4 (M-3): если сохранить нельзя — диалог говорит почему и предлагает исправить, а не закрывается молча
            val problem = p?.problem()
            AlertDialog(
                onDismissRequest = { askLeave = false },
                title = { Text(if (problem == null) "Сохранить изменения?" else "Изменения не сохранить", style = Adult.title) },
                text = { Text(problem ?: "Запретные часы изменены, но не сохранены.", style = Adult.body) },
                confirmButton = {
                    if (problem == null) TextButton(onClick = { askLeave = false; save(onBack) }) { Text("Сохранить", style = Adult.link) }
                    else TextButton(onClick = { askLeave = false }) { Text("Исправить", style = Adult.link) }
                },
                dismissButton = { TextButton(onClick = { askLeave = false; onBack() }) { Text("Не сохранять", style = Adult.link.copy(color = Adult.Muted)) } },
            )
        }
    }
}

/** Карточка «Будни»/«Выходные»: переключатель, «с» и «до» крупно (нажатие → лист выбора), пояснение. */
@Composable
private fun Period(
    p: NightPlan,
    range: IntRange,
    name: String,
    days: String,
    tag: String,
    last: MutableMap<IntRange, NightSpan>,
    onChange: (NightPlan) -> Unit,
    onPick: (end: Boolean) -> Unit,
) {
    val on = p.isOn(range)
    val span = p.common(range)
    AdultCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(name, style = Adult.h2.copy(fontSize = 17.sp, fontWeight = FontWeight.ExtraBold))
                Text(days, style = Adult.small)
            }
            BlueSwitch(on, "$name: запрет", Modifier.testTag("night-$tag-switch")) { checked ->
                if (checked) {
                    onChange(p.setGroup(range, last[range] ?: NightPlan.DEFAULT))
                } else {
                    span?.let { last[range] = it }
                    onChange(p.groupOff(range))
                }
            }
        }
        if (on && span != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TimeBox("с", span.startMin, Modifier.weight(1f).testTag("night-$tag-start")) { onPick(false) }
                TimeBox("до", span.endMin, Modifier.weight(1f).testTag("night-$tag-end")) { onPick(true) }
            }
            val extra = p.extra(range)
            if (extra.isNotEmpty()) Text("Ещё днём: ${extra.joinToString(", ") { it.text }}", style = Adult.small)
            if (!p.uniform(range)) {
                Text("Сейчас у дней разное время (см. «Разное время по дням»). Новое время здесь заменит его на всех днях.", style = Adult.small.copy(color = VIOLET))
            } else if (span.overnight) {
                Text("Ночь через полночь: с вечера до утра следующего дня", style = Adult.small)
            }
        } else {
            Text("Запрета нет — телефоном можно пользоваться весь день", style = Adult.muted)
        }
    }
}

@Composable
private fun TimeBox(label: String, min: Int, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = Adult.small.copy(fontWeight = FontWeight.SemiBold))
        Box(
            Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFFF8FAFD))
                .border(1.dp, Adult.Line, RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = "$label ${NightHours.hm(min)}, изменить" },
            contentAlignment = Alignment.Center,
        ) { Text(NightHours.hm(min), style = Adult.big.copy(fontSize = 26.sp)) }
    }
}

@Composable
private fun BlueSwitch(checked: Boolean, desc: String, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        modifier = modifier.semantics { contentDescription = desc },
        colors = SwitchDefaults.colors(checkedTrackColor = Adult.Blue, checkedThumbColor = Color.White),
    )
}

/** Строка дня в «Разное время по дням»: «Пт 23:00–09:00 изменено» + переключатель. */
@Composable
private fun DayRow(p: NightPlan, d: Int, onOpen: () -> Unit, onToggle: (Boolean) -> Unit) {
    val spans = p.day(d)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onOpen).testTag("night-day-$d"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(DAY_SHORT[d - 1], style = Adult.bodyStrong.copy(fontSize = 16.sp, fontWeight = FontWeight.ExtraBold), modifier = Modifier.width(34.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (spans.isEmpty()) {
                Text("нет запрета", style = Adult.muted)
            } else {
                Text(spans.joinToString(", ") { it.text }, style = Adult.bodyStrong.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold))
            }
            if (p.edited(d)) Text("изменено", style = Adult.small.copy(color = VIOLET, fontWeight = FontWeight.Bold))
        }
        BlueSwitch(spans.isNotEmpty(), "${DAY_FULL[d - 1]}: запрет", Modifier.testTag("night-day-$d-switch"), onToggle)
    }
}

/** Лист дня: интервалы (нажатие на время — выбор), «Убрать» у второго, «Добавить второй интервал», «Готово». */
@Composable
private fun DaySheet(p: NightPlan, d: Int, onChange: (NightPlan) -> Unit, onPick: (index: Int, end: Boolean) -> Unit, onDone: () -> Unit) {
    val spans = p.day(d)
    Text(DAY_FULL[d - 1], style = Adult.title)
    if (spans.isEmpty()) {
        Text("Запрета нет — телефоном можно пользоваться весь день", style = Adult.muted)
        AdultButton("Включить запрет", primary = false) { onChange(p.dayOn(d)) }
    }
    spans.forEachIndexed { i, sp ->
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TimeBox("с", sp.startMin, Modifier.weight(1f).testTag("night-sheet-$i-start")) { onPick(i, false) }
            TimeBox("до", sp.endMin, Modifier.weight(1f).testTag("night-sheet-$i-end")) { onPick(i, true) }
            if (spans.size > 1) {
                TextButton(onClick = { onChange(p.setDay(d, spans.filterIndexed { j, _ -> j != i })) }, modifier = Modifier.heightIn(min = 56.dp)) {
                    Text("Убрать", style = Adult.link)
                }
            }
        }
    }
    if (spans.size == 1) {
        AdultButton("Добавить второй интервал", primary = false) { onChange(p.addSecond(d)) }
    }
    AdultButton("Готово", primary = true, onClick = onDone)
}

/** Лист выбора времени (макет, экран 2): «Час» — сетка 00–23, «Минуты» — :00/:15/:30/:45, «Готово». */
@Composable
private fun TimePicker(title: String, initial: Int, onDone: (Int) -> Unit) {
    var v by remember(initial) { mutableIntStateOf(initial) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = Adult.h2.copy(fontSize = 18.sp, fontWeight = FontWeight.ExtraBold), modifier = Modifier.weight(1f))
        Text(NightHours.hm(v), style = Adult.big.copy(fontSize = 26.sp, color = Adult.Blue), modifier = Modifier.testTag("picker-value"))
    }
    Text("Час", style = Adult.small.copy(fontWeight = FontWeight.SemiBold))
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (0 until 4).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0 until 6).forEach { col ->
                    val h = row * 6 + col
                    Cell("%02d".format(h), v / 60 == h, Modifier.weight(1f).testTag("picker-hour-$h")) { v = NightPlan.withHour(v, h) }
                }
            }
        }
    }
    Text("Минуты", style = Adult.small.copy(fontWeight = FontWeight.SemiBold))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        NightPlan.MINUTES.forEach { m ->
            Cell(":%02d".format(m), v % 60 == m, Modifier.weight(1f).testTag("picker-min-$m")) { v = NightPlan.withMinute(v, m) }
        }
    }
    AdultButton("Готово", primary = true, modifier = Modifier.testTag("picker-done")) { onDone(v) }
}

@Composable
private fun Cell(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        // Ревью FB4 (M-4): цель касания 48dp, «выбрано» слышно экранному чтецу
        modifier.height(48.dp).clip(RoundedCornerShape(10.dp)).background(if (selected) Adult.Blue else Adult.Ground)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Adult.bodyStrong.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold, color = if (selected) Color.White else Adult.Ink), textAlign = TextAlign.Center) }
}

/** Нижний лист поверх затемнения; касание по затемнению закрывает. */
@Composable
private fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().background(Color(0x5C1A2238)).clickable(onClick = onDismiss, indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)).background(Color.White)
                .clickable(indication = null, interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }) {}
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.size(width = 40.dp, height = 4.dp).clip(RoundedCornerShape(2.dp)).background(Adult.Line).align(Alignment.CenterHorizontally))
            content()
        }
    }
}

/** «Сохранить» внизу; ошибка — над кнопкой. */
@Composable
private fun SaveBar(problem: String?, dirty: Boolean, saving: Boolean, onSave: () -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color.White).padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        problem?.let { Text(it, style = Adult.error) }
        AdultButton(
            when {
                saving -> "Сохраняю…"
                dirty || problem != null -> "Сохранить"
                else -> "Сохранено"
            },
            primary = true, enabled = dirty && problem == null && !saving, modifier = Modifier.testTag("night-save"), onClick = onSave,
        )
    }
}
