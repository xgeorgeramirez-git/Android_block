package ru.atlas404.androidblock.control

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.atlas404.androidblock.data.PinResult
import ru.atlas404.androidblock.domain.TimeText
import ru.atlas404.androidblock.ui.lobby.Coin
import ru.atlas404.androidblock.ui.lobby.Lobby
import ru.atlas404.androidblock.ui.lobby.LobbyButton
import ru.atlas404.androidblock.ui.lobby.LobbyButtonKind
import ru.atlas404.androidblock.ui.lobby.LobbyText
import ru.atlas404.androidblock.ui.lobby.OutlinedText
import ru.atlas404.androidblock.ui.lobby.Sticker
import ru.atlas404.androidblock.ui.lobby.TimerTile
import ru.atlas404.androidblock.ui.lobby.lobbyBackground
import ru.atlas404.androidblock.ui.lobby.lobbyPanel
import ru.atlas404.androidblock.ui.parent.Adult

/** Причина окна по времени (FR-15). */
enum class BlockKind { TIME_UP, CLOSED_TODAY, NIGHT, BREAK }

/** Всё, что окно по времени показывает; тексты готовит двигатель (ControlEngine.blockInfo). */
data class BlockInfo(
    val kind: BlockKind,
    val pkg: String,
    val title: String,
    val again: String,
    val detail: String,
    val sticker: String,
    /** R-5: есть ещё запретные часы / перерыв — на окне «Пароль родителя». */
    val hasNight: Boolean = false,
    val hasBreak: Boolean = false,
    val groupId: Long?,
    val groupName: String,
    val piggyBalance: Int,
    val piggyHelps: Boolean,
    val piggyWhyNot: String?,
    val bonusHelps: Boolean,
    val breakUntilMs: Long?,
    val breakMessage: String?,
)

/** Что сейчас в окне поверх. */
sealed interface OverlayModel {
    data class Forbidden(val appLabel: String) : OverlayModel
    data object Guard : OverlayModel
    data class Limit(val info: BlockInfo) : OverlayModel
}

/** Действия окна; реализует служба (BlockAccessibilityService) через двигатель. */
interface OverlayActions {
    fun ok()
    fun enterGuardPin()
    suspend fun checkPin(pin: String): PinResult
    /** false — бонус не записан (окно не пишет «Добавлено»). */
    suspend fun addTime(info: BlockInfo, minutes: Int): Boolean
    /** null — взято; иначе — почему нельзя. */
    suspend fun takePiggy(info: BlockInfo, minutes: Int): String?
    suspend fun waiveNight()
    suspend fun parentModeOn()
    suspend fun endBreak()
    /** Время добавлено / ограничение снято: окно закрыть и снова открыть приложение. */
    fun reopen(info: BlockInfo)
    /** Перерыв кончился сам. */
    fun breakOver()
    /** Касание кнопки окна — пауза событий окон (как прежняя onButton). */
    fun touched()
}

private enum class Sheet { NONE, PIN_ADD, PIN_NIGHT, PIN_BREAK, PIGGY }

/** Окно поверх целиком. closing — «Понятно» нажата, идёт уборка (FB-22). */
@Composable
fun OverlayContent(model: OverlayModel, closing: Boolean, actions: OverlayActions) {
    if (model is OverlayModel.Guard) {
        GuardContent(closing, actions)
        return
    }
    var sheet by remember(model) { mutableStateOf(Sheet.NONE) }
    var added by remember(model) { mutableStateOf<String?>(null) }
    Box(Modifier.fillMaxSize().lobbyBackground(dim = if (sheet != Sheet.NONE) 0.55f else 0f)) {
        when (model) {
            is OverlayModel.Forbidden -> LobbyBlock(
                top = { Sticker("110", 168.dp, animate = !closing) },
                title = "Приложение «${model.appLabel}» запрещено родителем",
                info = { LobbyText("Остальные приложения работают как обычно", 16.sp, align = TextAlign.Center) },
                closing = closing,
                buttons = { LobbyButton("Понятно", LobbyButtonKind.NAVY, { actions.touched(); actions.ok() }, Modifier.fillMaxWidth()) },
                footer = null,
            )
            is OverlayModel.Limit -> LimitBlock(model.info, closing, added, actions) { sheet = it }
            OverlayModel.Guard -> Unit
        }
        val info = (model as? OverlayModel.Limit)?.info
        if (info != null && sheet != Sheet.NONE) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                when (sheet) {
                    Sheet.PIGGY -> PiggySheet(info, onCancel = { sheet = Sheet.NONE }) { minutes ->
                        val why = actions.takePiggy(info, minutes)
                        if (why == null) {
                            sheet = Sheet.NONE
                            added = "Добавлено ${TimeText.minuteWord(minutes)}"
                        }
                        why
                    }
                    else -> PinSheet(
                        mode = sheet,
                        info = info,
                        actions = actions,
                        onCancel = { sheet = Sheet.NONE },
                        onDone = { text -> sheet = Sheet.NONE; added = text },
                    )
                }
            }
        }
    }
    val addedText = added
    if (addedText != null && model is OverlayModel.Limit) {
        LaunchedEffect(addedText) {
            delay(1200)
            actions.reopen(model.info)
        }
    }
}

@Composable
private fun LimitBlock(info: BlockInfo, closing: Boolean, added: String?, actions: OverlayActions, open: (Sheet) -> Unit) {
    val isBreak = info.kind == BlockKind.BREAK
    LobbyBlock(
        top = {
            if (isBreak) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SleepingCat()
                    BreakTimer(info.breakUntilMs ?: 0L, actions)
                }
            } else {
                Sticker(info.sticker, 160.dp, animate = !closing)
            }
        },
        title = info.title,
        info = {
            if (info.again.isNotEmpty()) OutlinedText(info.again, 20.sp, align = TextAlign.Center, color = if (info.kind == BlockKind.NIGHT) Color(0xFFD9D3FF) else Color.White)
            if (info.detail.isNotEmpty()) LobbyText(info.detail, 15.sp, align = TextAlign.Center)
            if (isBreak && !info.breakMessage.isNullOrBlank()) LobbyText(info.breakMessage, 17.sp, Color.White, align = TextAlign.Center)
        },
        closing = closing,
        buttons = {
            if (added != null) {
                OutlinedText(added, 26.sp, color = Color(0xFF9FF0C4), align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                return@LobbyBlock
            }
            when (info.kind) {
                BlockKind.TIME_UP, BlockKind.CLOSED_TODAY -> {
                    // R-5: кнопки — по всем причинам: в запретные часы / перерыв маме нужен «Пароль родителя», а не «+N»
                    when {
                        info.bonusHelps -> LobbyButton("Попросить ещё", LobbyButtonKind.GOLD, { actions.touched(); open(Sheet.PIN_ADD) }, Modifier.fillMaxWidth())
                        info.hasNight -> LobbyButton("Пароль родителя", LobbyButtonKind.GOLD, { actions.touched(); open(Sheet.PIN_NIGHT) }, Modifier.fillMaxWidth())
                        info.hasBreak -> LobbyButton("Пароль родителя", LobbyButtonKind.GOLD, { actions.touched(); open(Sheet.PIN_BREAK) }, Modifier.fillMaxWidth())
                    }
                    PiggyButton(info) { actions.touched(); open(Sheet.PIGGY) }
                }
                BlockKind.NIGHT -> {
                    LobbyButton("Пароль родителя", LobbyButtonKind.GOLD, { actions.touched(); open(Sheet.PIN_NIGHT) }, Modifier.fillMaxWidth())
                    // Ревью FB4 (M-6): у свободного приложения вне групп копилки нет — серая кнопка только путала бы
                    if (info.groupId != null) PiggyButton(info) {}
                }
                BlockKind.BREAK -> {
                    LobbyButton("Пароль родителя", LobbyButtonKind.NAVY, { actions.touched(); open(Sheet.PIN_BREAK) }, Modifier.fillMaxWidth())
                }
            }
            LobbyButton("Понятно", if (isBreak) LobbyButtonKind.GOLD else LobbyButtonKind.NAVY, { actions.touched(); actions.ok() }, Modifier.fillMaxWidth())
        },
        footer = when (info.kind) {
            BlockKind.NIGHT -> "Работают только звонки и сообщения"
            BlockKind.BREAK -> "Перерыв не тратит время на игры"
            else -> "Звонки, учёба и другие приложения работают"
        },
    )
}

/** «Взять из копилки (45 мин)»; недоступна — с пояснением почему (ТЗ 8.0, урок L-17). */
@Composable
private fun PiggyButton(info: BlockInfo, onClick: () -> Unit) {
    val enabled = info.piggyHelps && info.piggyBalance > 0
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LobbyButton(
            if (info.piggyBalance > 0) "Взять из копилки (${TimeText.minutes(info.piggyBalance)})" else "Взять из копилки",
            if (enabled) LobbyButtonKind.GREEN else LobbyButtonKind.NAVY,
            onClick,
            Modifier.fillMaxWidth(),
            enabled = enabled,
            fontSize = 16.sp,
            leading = { Coin(26.dp) },
        )
        val why = when {
            !info.piggyHelps -> info.piggyWhyNot
            info.piggyBalance <= 0 -> "В копилке пока пусто"
            else -> null
        }
        if (why != null) LobbyText(why, 14.sp, Color(0xFFD9D3FF), align = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 6.dp))
    }
}

@Composable
private fun LobbyBlock(
    top: @Composable () -> Unit,
    title: String,
    info: @Composable () -> Unit,
    closing: Boolean,
    buttons: @Composable () -> Unit,
    footer: String?,
) {
    // Крупный шрифт телефона (до 130 %) — содержимое прокручивается, кнопки внизу под пальцем.
    // Окно заходит под вырез камеры (SHORT_EDGES); в альбомной ориентации вырез сбоку — отступ от него (ревью)
    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))) {
        val minH = maxHeight
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = minH)
                .padding(start = 18.dp, end = 18.dp, top = 40.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                top()
                OutlinedText(title, 27.sp, align = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Column(
                    Modifier.fillMaxWidth().lobbyPanel(radius = 20.dp).padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) { info() }
            }
            Column(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (closing) {
                    CircularProgressIndicator(color = Color(0xFFFFE066), trackColor = Color.White.copy(alpha = 0.25f), strokeWidth = 6.dp, modifier = Modifier.size(54.dp).graphicsLayer())
                    OutlinedText("Закрываю приложение…", 20.sp, align = TextAlign.Center)
                    LobbyText("Подожди пару секунд", 15.sp, align = TextAlign.Center)
                } else {
                    buttons()
                    if (footer != null) LobbyText(footer, 14.sp, align = TextAlign.Center, weight = FontWeight.SemiBold, modifier = Modifier.fillMaxWidth())
                }
            }
        }
    }
}

/** Таймер перерыва «14 : 59», идёт вживую; на нуле — breakOver. */
@Composable
private fun BreakTimer(untilMs: Long, actions: OverlayActions) {
    // Время — в шкале двигателя (та же, что у untilMs), а не системные часы напрямую
    var left by remember(untilMs) { mutableLongStateOf(((untilMs - ControlEngine.nowWallMs()) / 1000).coerceAtLeast(0)) }
    LaunchedEffect(untilMs) {
        while (left > 0) {
            delay(1000)
            left = ((untilMs - ControlEngine.nowWallMs()) / 1000).coerceAtLeast(0)
        }
        actions.breakOver()
    }
    // Час и больше — показываем часы и минуты, чтобы в плитке всегда было не больше двух цифр
    val (big, small, bigLabel, smallLabel) = if (left >= 3600) {
        Quad(left / 3600, (left % 3600) / 60, "часы", "минуты")
    } else {
        Quad(left / 60, left % 60, "минуты", "секунды")
    }
    Row(Modifier.graphicsLayer(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        TimerTile("%02d".format(big.coerceAtMost(99)), bigLabel)
        OutlinedText(":", 44.sp, modifier = Modifier.padding(top = 14.dp))
        TimerTile("%02d".format(small), smallLabel)
    }
}

/** Спящий котик на подушке (своя картинка, ТЗ PC_block_soft 8.2.3 п. 12). */
@Composable
private fun SleepingCat() {
    Canvas(Modifier.width(150.dp).height(110.dp).semantics { contentDescription = "Спящий котик" }) {
        val s = size.width / 150f
        val ink = Lobby.Ink
        val fur = Color(0xFFFFB36B)
        val st = Stroke(3f * s)
        drawOval(Color(0xFF2D4DC0), Offset(7f * s, 85f * s), Size(136f * s, 30f * s))
        drawOval(ink, Offset(7f * s, 85f * s), Size(136f * s, 30f * s), style = st)
        drawOval(fur, Offset(28f * s, 52f * s), Size(92f * s, 44f * s))
        drawOval(ink, Offset(28f * s, 52f * s), Size(92f * s, 44f * s), style = st)
        drawLine(ink, Offset(112f * s, 86f * s), Offset(128f * s, 70f * s), 8f * s, StrokeCap.Round)
        drawLine(fur, Offset(112f * s, 86f * s), Offset(128f * s, 70f * s), 4f * s, StrokeCap.Round)
        drawCircle(fur, 22f * s, Offset(46f * s, 74f * s))
        drawCircle(ink, 22f * s, Offset(46f * s, 74f * s), style = st)
        drawLine(ink, Offset(36f * s, 74f * s), Offset(44f * s, 76f * s), 2.5f * s, StrokeCap.Round)
        drawLine(ink, Offset(50f * s, 76f * s), Offset(58f * s, 74f * s), 2.5f * s, StrokeCap.Round)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedText("z", 18.sp)
        OutlinedText("z", 24.sp)
        OutlinedText("z", 15.sp)
    }
}

/** Лист «Взять из копилки» на окне: группа — та, что закрыта. */
@Composable
private fun PiggySheet(info: BlockInfo, onCancel: () -> Unit, onTake: suspend (Int) -> String?) {
    val scope = rememberCoroutineScope()
    var amount by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val options = ru.atlas404.androidblock.domain.Piggy.options(info.piggyBalance)
    Column(
        Modifier.fillMaxWidth().lobbyPanel(radius = 28.dp).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        OutlinedText("Взять из копилки", 24.sp)
        LobbyText("В копилке ${TimeText.minutes(info.piggyBalance)}. Куда: «${info.groupName}»", 15.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, (m, ok) ->
                val all = i == options.lastIndex && options.size > 3
                LobbyButton(
                    if (all) "Всё" else "$m мин",
                    if (amount == m) LobbyButtonKind.GOLD else LobbyButtonKind.NAVY,
                    { amount = m },
                    Modifier.weight(1f),
                    enabled = ok,
                    height = 50.dp,
                    fontSize = 15.sp,
                )
            }
        }
        val disabled = options.firstOrNull { !it.second }
        if (disabled != null) LobbyText("${disabled.first} мин нельзя: в копилке ${TimeText.minutes(info.piggyBalance)}", 14.sp)
        if (amount > 0) {
            Column(Modifier.fillMaxWidth().lobbyPanel(Color(0xFF0E1F66), radius = 18.dp).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                OutlinedText("Взять ${TimeText.minutes(amount)} в «${info.groupName}»?", 19.sp, align = TextAlign.Center)
                LobbyText("В копилке останется ${TimeText.minutes(info.piggyBalance - amount)}", 14.sp, align = TextAlign.Center)
            }
        }
        error?.let { LobbyText(it, 14.sp, Color(0xFFFFB199)) }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            LobbyButton("Отмена", LobbyButtonKind.NAVY, onCancel, Modifier.weight(1f))
            // Защита от двойного касания (ревью M2, п. 4; AB-33): кнопка гаснет сразу
            LobbyButton(if (busy) "Беру…" else "Взять", LobbyButtonKind.GREEN, {
                if (!busy) {
                    busy = true
                    scope.launch { error = onTake(amount); busy = false }
                }
            }, Modifier.weight(1f), enabled = amount > 0 && !busy)
        }
    }
}

/**
 * Лист PIN родителя на окне поверх — своя цифровая клавиатура (системная под окном спецвозможности не появляется).
 * Попытки — общий счётчик R10 (SecurityStore.checkPin).
 */
@Composable
private fun PinSheet(mode: Sheet, info: BlockInfo, actions: OverlayActions, onCancel: () -> Unit, onDone: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var amount by remember { mutableIntStateOf(30) }
    var unlocked by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun check(after: suspend () -> Unit) {
        if (busy || pin.length < 4) return
        busy = true
        scope.launch {
            when (val r = actions.checkPin(pin)) {
                PinResult.Ok -> { error = null; after() }
                is PinResult.Wrong -> error = if (r.lockedMs > 0) "Слишком много попыток. Подождите ${TimeText.countdown(r.lockedMs / 1000)}" else "Неверный PIN. Осталось попыток: ${r.attemptsLeft}"
                is PinResult.Locked -> error = "Слишком много попыток. Подождите ${TimeText.countdown(r.remainingMs / 1000)}"
            }
            pin = ""
            busy = false
        }
    }

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).background(Color.White).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            when (mode) { Sheet.PIN_ADD -> "Позови родителя"; else -> "Пароль родителя" },
            style = Adult.title,
        )
        Text(
            when (mode) {
                Sheet.PIN_ADD -> "Время добавит только родитель"
                Sheet.PIN_NIGHT -> "Сейчас запретные часы"
                else -> "Перерыв закончит только родитель"
            },
            style = Adult.muted,
        )
        if (mode == Sheet.PIN_ADD) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15, 30, 60).forEach { m -> AdultChip("+$m мин", amount == m, Modifier.weight(1f)) { amount = m } }
            }
        }
        if (unlocked && mode == Sheet.PIN_NIGHT) {
            AdultButton("Сегодня запретные часы не действуют", primary = true) {
                scope.launch { actions.waiveNight(); onDone("Запретные часы сегодня сняты") }
            }
            AdultButton("Снять все ограничения на 30 минут", primary = false) {
                scope.launch { actions.parentModeOn(); onDone("Ограничения сняты на 30 минут") }
            }
            Text("Добавить время сейчас нельзя: идут запретные часы. Запись попадёт в журнал.", style = Adult.small)
        } else if (unlocked && mode == Sheet.PIN_BREAK) {
            AdultButton("Закончить перерыв", primary = true) {
                scope.launch { actions.endBreak(); onDone("Перерыв закончен") }
            }
        } else {
            PinDots(pin.length)
            if (error != null) Text(error!!, style = Adult.error)
            Keypad(
                onDigit = { d -> if (pin.length < 8) { pin += d; error = null } },
                onErase = { pin = pin.dropLast(1) },
            )
            AdultButton(
                if (mode == Sheet.PIN_ADD) "Добавить $amount мин в «${info.groupName}»" else "Дальше",
                primary = true,
                enabled = pin.length >= 4 && !busy,
            ) {
                check {
                    if (mode == Sheet.PIN_ADD) {
                        if (actions.addTime(info, amount)) onDone("Добавлено ${TimeText.minuteWord(amount)}") else error = "Не получилось добавить время"
                    } else {
                        unlocked = true
                    }
                }
            }
        }
        Text(
            "Отмена",
            style = Adult.link,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { onCancel() }.padding(top = 14.dp),
        )
    }
}

@Composable
internal fun PinDots(n: Int) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        repeat(maxOf(4, n)) { i ->
            Box(
                Modifier.padding(6.dp).size(14.dp).clip(CircleShape)
                    .background(if (i < n) Adult.Blue else Color.Transparent)
                    .border(2.dp, if (i < n) Adult.Blue else Adult.Line, CircleShape),
            )
        }
    }
}

@Composable
internal fun Keypad(onDigit: (String) -> Unit, onErase: () -> Unit) {
    val rows = listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("", "0", "⌫"))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { r ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                r.forEach { k ->
                    val mod = Modifier.weight(1f).height(52.dp)
                    if (k.isEmpty()) {
                        Spacer(mod)
                    } else {
                        Box(
                            mod.clip(RoundedCornerShape(12.dp)).background(Color(0xFFF3F5F9))
                                .clickable(role = Role.Button) { if (k == "⌫") onErase() else onDigit(k) }
                                .semantics { contentDescription = if (k == "⌫") "Стереть" else k },
                            contentAlignment = Alignment.Center,
                        ) { Text(k, style = Adult.keypad) }
                    }
                }
            }
        }
    }
}

@Composable
fun AdultButton(text: String, primary: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(12.dp))
            .background(if (primary) (if (enabled) Adult.Blue else Adult.Blue.copy(alpha = 0.4f)) else Color.White)
            .border(1.dp, if (primary) Color.Transparent else Adult.Line, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = if (primary) Adult.buttonPrimary else Adult.button, textAlign = TextAlign.Center)
    }
}

@Composable
fun AdultChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp))
            .background(if (selected) Adult.BlueBg else Color(0xFFE7F5EC))
            .border(if (selected) 2.dp else 1.dp, if (selected) Adult.Blue else Color(0xFFE7F5EC), RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TextStyle(fontFamily = Adult.Inter, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = if (selected) Adult.Blue else Color(0xFF0F7A45)))
    }
}

/** Окно «Нужен PIN родителя» (R13) — взрослый спокойный вид. */
@Composable
private fun GuardContent(closing: Boolean, actions: OverlayActions) {
    Box(Modifier.fillMaxSize().background(Adult.Ground).padding(20.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).border(1.dp, Adult.Line, RoundedCornerShape(20.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Нужен PIN родителя", style = Adult.title, textAlign = TextAlign.Center)
            Text("Эти настройки меняет только родитель. Обои, звук, экран, уведомления, Wi-Fi и Bluetooth — открыты.", style = Adult.muted, textAlign = TextAlign.Center)
            if (closing) {
                CircularProgressIndicator(color = Adult.Blue, modifier = Modifier.size(48.dp))
                Text("Закрываю приложение…", style = Adult.title, textAlign = TextAlign.Center)
                Text("Подожди пару секунд", style = Adult.muted)
            } else {
                AdultButton("Понятно", primary = true) { actions.touched(); actions.ok() }
                AdultButton("Ввести PIN", primary = false) { actions.touched(); actions.enterGuardPin() }
            }
        }
    }
}

private data class Quad(val a: Long, val b: Long, val c: String, val d: String)
