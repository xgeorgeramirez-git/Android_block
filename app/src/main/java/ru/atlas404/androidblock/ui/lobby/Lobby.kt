package ru.atlas404.androidblock.ui.lobby

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.rememberLottieComposition
import ru.atlas404.androidblock.R
import java.util.zip.GZIPInputStream

/**
 * «Игровое лобби» (ТЗ 8.0, макет M2): экран ребёнка и окна поверх приложений.
 * Токены — plans/design-0.2.0/kit.py (как в PC_block_soft 8.0 п. 9), без изменений.
 */
object Lobby {
    val Ink = Color(0xFF0B1D5C)
    val Panel = Color(0xFF13287A)
    val PanelHi = Color(0xFF2D4DC0)
    val PanelMain = Color(0xFF132C8A)
    val PanelMainHi = Color(0xFF3A5DD6)
    val Night = Color(0xFF2E2A8F)
    val NightHi = Color(0xFF4A44C2)
    val Sub = Color(0xFFC7D4FF)
    val Track = Color(0xFF0A1A55)
    val Gold = Color(0xFFFFD54A)
    val Games = Color(0xFFFF6A4A)
    val Social = Color(0xFF3D86FF)
    val Study = Color(0xFF22B573)
    val NightAccent = Color(0xFF7B6CFF)
    val Break = Color(0xFFFF9F1A)
    val Bg1 = Color(0xFF4A86FF)
    val Bg2 = Color(0xFF2A5CE0)
    val Bg3 = Color(0xFF15318C)

    // Отдельные файлы начертаний: переменный шрифт открывался светлым (CI 07.12, визуальная приёмка)
    val Rubik = FontFamily(
        Font(R.font.rubik_medium, FontWeight.Medium),
        Font(R.font.rubik_semibold, FontWeight.SemiBold),
        Font(R.font.rubik_bold, FontWeight.Bold),
        Font(R.font.rubik_extrabold, FontWeight.ExtraBold),
        Font(R.font.rubik_black, FontWeight.Black),
    )
}

/** Синий радиальный фон «Игрового лобби». dim — затемнение (под листами и сообщением). */
fun Modifier.lobbyBackground(dim: Float = 0f): Modifier = drawBehind {
    drawRect(
        Brush.radialGradient(
            0f to Lobby.Bg1, 0.45f to Lobby.Bg2, 1f to Lobby.Bg3,
            center = Offset(size.width / 2f, size.height * 0.25f),
            radius = size.maxDimension * 0.85f,
        ),
    )
    if (dim > 0f) drawRect(Color(0xFF060E30).copy(alpha = dim))
}

/** Тёмно-синяя панель с обводкой, бликом сверху и тенью снизу. */
fun Modifier.lobbyPanel(bg: Color = Lobby.Panel, hi: Color = Lobby.PanelHi, radius: Dp = 22.dp): Modifier = this
    .drawBehind {
        val r = CornerRadius(radius.toPx())
        drawRoundRect(Lobby.Ink, topLeft = Offset(0f, 5.dp.toPx()), size = size, cornerRadius = r)
        drawRoundRect(bg, cornerRadius = r)
        val y = 4.5.dp.toPx()
        drawLine(hi, Offset(radius.toPx(), y), Offset(size.width - radius.toPx(), y), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
    }
    .border(3.dp, Lobby.Ink, RoundedCornerShape(radius))

/** Белый жирный текст с тёмной обводкой и тенью (заголовки и крупные цифры). */
@Composable
fun OutlinedText(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = 3,
    /** Одна строка, шрифт уменьшается, пока текст не поместится (крупные числа: «1 ч 30 мин», FB2-6). */
    shrinkToFit: Boolean = false,
) {
    var fs by remember(text, size) { mutableStateOf(size) }
    // Обводка — копии текста цветом чернил вокруг (обычные глифы, без обводки контуром: AB-53), сдвиг вниз — тень
    val radiusDp = (fs.value / 11f).coerceIn(2f, 3.5f)
    val dropDp = (fs.value / 16f).coerceIn(1.5f, 3f)
    val base = TextStyle(fontFamily = Lobby.Rubik, fontWeight = FontWeight.Black, fontSize = fs, lineHeight = fs * 1.1f, textAlign = align)
    // По центру — на всю ширину: иначе короткий однострочный заголовок прижимался влево
    val fill = if (align == TextAlign.Center) Modifier.fillMaxWidth() else Modifier
    val lines = if (shrinkToFit) 1 else maxLines
    Box(modifier) {
        Text(
            text,
            style = base.copy(color = color),
            maxLines = lines,
            softWrap = !shrinkToFit,
            onTextLayout = { if (shrinkToFit && it.hasVisualOverflow && fs.value > 14f) fs = fs * 0.9f },
            modifier = fill.inkOutline(text, base, lines, !shrinkToFit, radiusDp, dropDp),
        )
    }
}

/** Подпись в одну строку, которая уменьшается по ширине (шрифт телефона до 130 %, ТЗ 8.0). */
@Composable
fun FitText(text: String, size: TextUnit, color: Color, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Black, outlined: Boolean = false) {
    var fs by remember(text, size) { mutableStateOf(size) }
    val base = TextStyle(fontFamily = Lobby.Rubik, fontWeight = weight, fontSize = fs, textAlign = TextAlign.Center)
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(
            text,
            style = base.copy(color = color),
            maxLines = 1,
            softWrap = false,
            onTextLayout = { if (it.hasVisualOverflow && fs.value > 10f) fs = fs * 0.9f },
            modifier = if (outlined) Modifier.inkOutline(text, base, 1, false, 2.5f, 0f) else Modifier,
        )
    }
}

enum class LobbyButtonKind(val top: Color, val mid: Color, val shade: Color, val text: Color) {
    GOLD(Color(0xFFFFE066), Color(0xFFFFB800), Color(0xFFD98200), Lobby.Ink),
    GREEN(Color(0xFF7CF29B), Color(0xFF2FCB5C), Color(0xFF1C9440), Lobby.Ink),
    BLUE(Color(0xFF7FB6FF), Color(0xFF3D86FF), Color(0xFF225FD1), Color.White),
    CORAL(Color(0xFFFFA48A), Color(0xFFFF6A4A), Color(0xFFD9442A), Color.White),
    NAVY(Color(0xFF3552B8), Color(0xFF22388F), Color(0xFF152A70), Color.White),
}

/** Объёмная «нажимаемая» кнопка. Недоступная — бледная (почему — пишет экран рядом, ТЗ 8.0). */
@Composable
fun LobbyButton(
    text: String,
    kind: LobbyButtonKind,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    height: Dp = 60.dp,
    fontSize: TextUnit = 18.sp,
    leading: (@Composable () -> Unit)? = null,
) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .defaultMinSize(minHeight = 48.dp)
            .height(height)
            .alpha(if (enabled) 1f else 0.55f)
            .drawBehind {
                val r = CornerRadius(18.dp.toPx())
                drawRoundRect(Lobby.Ink, topLeft = Offset(0f, 4.dp.toPx()), size = size, cornerRadius = r)
                drawRoundRect(Brush.verticalGradient(0f to kind.top, 0.55f to kind.mid, 1f to kind.mid), cornerRadius = r)
                drawRoundRect(kind.shade, topLeft = Offset(0f, size.height - 6.dp.toPx()), size = Size(size.width, 6.dp.toPx()), cornerRadius = r)
                drawLine(Color.White.copy(alpha = 0.55f), Offset(14.dp.toPx(), 4.dp.toPx()), Offset(size.width - 14.dp.toPx(), 4.dp.toPx()), strokeWidth = 3.dp.toPx(), cap = StrokeCap.Round)
            }
            .border(3.dp, Lobby.Ink, shape)
            .clip(shape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
            if (leading != null) {
                leading()
                Spacer(Modifier.width(8.dp))
            }
            FitText(text, fontSize, kind.text, outlined = kind.text == Color.White)
        }
    }
}

/** Шкала остатка как шкала энергии; ticks — деления (по 15 минут). */
@Composable
fun EnergyBar(fraction: Float, a: Color, b: Color, modifier: Modifier = Modifier, height: Dp = 22.dp, ticks: Int = 0, label: String? = null) {
    // FB3-3: надпись поверх пустой полоски («Время вышло»); деления тогда не рисуются, чтобы не резать текст
    if (label != null) {
        Box(modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
            EnergyBar(fraction, a, b, Modifier, height, ticks = 0)
            LobbyText(label, (height.value * 0.5f).coerceIn(11f, 16f).sp, Color.White, FontWeight.ExtraBold)
        }
        return
    }
    Canvas(modifier.fillMaxWidth().height(height)) {
        val h = size.height
        val r = CornerRadius(h / 2f)
        drawRoundRect(Lobby.Track, cornerRadius = r)
        val pad = 4.dp.toPx()
        val f = fraction.coerceIn(0f, 1f)
        if (f > 0f) {
            val w = (size.width - 2 * pad) * f
            drawRoundRect(
                Brush.verticalGradient(0f to a, 0.6f to b, 1f to b),
                topLeft = Offset(pad, pad),
                size = Size(w.coerceAtLeast(h - 2 * pad), h - 2 * pad),
                cornerRadius = CornerRadius((h - 2 * pad) / 2f),
            )
        }
        if (ticks > 1) {
            for (i in 1 until ticks) {
                val x = pad + (size.width - 2 * pad) * i / ticks
                drawLine(Lobby.Ink.copy(alpha = 0.55f), Offset(x, pad), Offset(x, h - pad), strokeWidth = 3.dp.toPx())
            }
        }
        drawRoundRect(Lobby.Ink, cornerRadius = r, style = Stroke(3.dp.toPx()))
    }
}

/** Монета копилки с часами. */
@Composable
fun Coin(size: Dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension / 40f
        val ink = Lobby.Ink
        drawCircle(Color(0xFFC97B00), radius = 16f * s, center = Offset(20f * s, 21.5f * s))
        drawCircle(ink, radius = 16f * s, center = Offset(20f * s, 21.5f * s), style = Stroke(3f * s))
        drawCircle(Color(0xFFFFC53A), radius = 16f * s, center = Offset(20f * s, 19f * s))
        drawCircle(ink, radius = 16f * s, center = Offset(20f * s, 19f * s), style = Stroke(3f * s))
        drawCircle(Color(0xFFE79A00), radius = 10.5f * s, center = Offset(20f * s, 19f * s), style = Stroke(2.5f * s))
        drawLine(Color(0xFFA85E00), Offset(20f * s, 13f * s), Offset(20f * s, 19.2f * s), strokeWidth = 3f * s, cap = StrokeCap.Round)
        drawLine(Color(0xFFA85E00), Offset(20f * s, 19.2f * s), Offset(23.6f * s, 21.4f * s), strokeWidth = 3f * s, cap = StrokeCap.Round)
    }
}

/** Белые залитые значки в цветных плашках (пути — как в макете, kit.py G). */
object Glyphs {
    private fun v(name: String, d: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        .addPath(addPathNodes(d), fill = SolidColor(Color.White)).build()

    val Game = v("game", "M7 7h10a5 5 0 0 1 0 10c-1.6 0-2.4-1-3.2-2h-3.6c-.8 1-1.6 2-3.2 2A5 5 0 0 1 7 7zm-.5 3.2v1.3H5.2v1.6h1.3v1.3h1.6v-1.3h1.3v-1.6H8.1v-1.3zM16 10.5a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2zm2.2 2.3a1.1 1.1 0 1 0 0 2.2 1.1 1.1 0 0 0 0-2.2z")
    val Social = v("msg", "M4 4h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H9l-5 4v-4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z")
    val Book = v("book", "M5 3h11a3 3 0 0 1 3 3v15H8a3 3 0 0 1-3-3zm3 13a1 1 0 0 0 0 2h9v-2z")
    val Moon = v("moon", "M20.5 14.6A8.5 8.5 0 1 1 9.4 3.5a7 7 0 0 0 11.1 11.1z")
    val Pause = v("pause", "M6 4h4v16H6zm8 0h4v16h-4z")
    val Chart = v("chart", "M4 20V10h4v10zm6 0V4h4v16zm6 0v-7h4v7z")
    val Star = v("star", "M12 2l3 6.6 7.2.8-5.4 4.9 1.5 7.1L12 17.8 5.7 21.4l1.5-7.1L1.8 9.4 9 8.6z")
}

@Composable
fun GlyphBadge(icon: ImageVector, bg: Color, size: Dp = 38.dp, glyph: Dp = 22.dp) {
    val shape = RoundedCornerShape(size * 0.3f)
    Box(
        Modifier.size(size)
            .drawBehind { drawRoundRect(bg, cornerRadius = CornerRadius((size * 0.3f).toPx())) }
            .border(3.dp, Lobby.Ink, shape),
        contentAlignment = Alignment.Center,
    ) { Image(icon, contentDescription = null, modifier = Modifier.size(glyph)) }
}

/** Стикеры заказчицы (.tgs = Lottie в gzip из assets/stickers). animate=false — неподвижный первый кадр (талисман). */
object StickerCache {
    private val cache = HashMap<String, String>()

    @Synchronized
    fun json(context: Context, code: String): String? = cache[code] ?: runCatching {
        context.assets.open("stickers/$code.tgs").use { GZIPInputStream(it).bufferedReader().readText() }
    }.getOrNull()?.also { cache[code] = it }

    /** Все коды стикеров (для выбора родителем). */
    fun all(context: Context): List<String> =
        context.assets.list("stickers").orEmpty().filter { it.endsWith(".tgs") }.map { it.removeSuffix(".tgs") }.sorted()
}

@Composable
fun Sticker(code: String, size: Dp, modifier: Modifier = Modifier, animate: Boolean = false, loops: Int = 3) {
    val ctx = LocalContext.current
    val json = remember(code) { StickerCache.json(ctx, code) } ?: return
    val composition by rememberLottieComposition(LottieCompositionSpec.JsonString(json), cacheKey = "sticker-$code")
    var progress by remember(code) { androidx.compose.runtime.mutableFloatStateOf(0f) }
    // «Убрать анимацию» в настройках телефона (и CI, где анимации выключены) — стикер стоит на месте,
    // как было с animateLottieCompositionAsState; без этой проверки эмулятор Android 14 в CI падал (AB-54)
    if (animate && android.animation.ValueAnimator.areAnimatorsEnabled()) {
        // Экономная анимация (AB-33, CI 07.12): 15 кадров в секунду и несколько кругов, а не 60 к/с без конца —
        // стикер рисуется процессором, и полная частота задерживала касание кнопок окна до 1,3 с
        androidx.compose.runtime.LaunchedEffect(composition, loops) {
            val c = composition ?: return@LaunchedEffect
            val duration = c.duration.coerceAtLeast(500f)
            val start = android.os.SystemClock.uptimeMillis()
            while (true) {
                // ~15 к/с, и каждый шаг ждёт кадр экрана: погас экран — кадров нет, цикл стоит
                // (ревью: на одном delay стикер сообщения крутился и при погасшем экране)
                kotlinx.coroutines.delay(66)
                val now = androidx.compose.runtime.withFrameMillis { android.os.SystemClock.uptimeMillis() }
                val t = now - start
                if (loops > 0 && t >= duration * loops) {
                    progress = 0f
                    break
                }
                progress = (t % duration.toLong()) / duration
            }
        }
    } else {
        androidx.compose.runtime.LaunchedEffect(Unit) { progress = 0f }
    }
    // Свой слой: кадр стикера перерисовывает только стикер, а не крупный текст с обводкой рядом (AB-52)
    LottieAnimation(composition, progress = { progress }, modifier = modifier.size(size).graphicsLayer())
}

/** Плитка таймера (перерыв): светлая, тёмные цифры одинаковой ширины. */
@Composable
fun TimerTile(value: String, label: String) {
    androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.width(96.dp).height(86.dp)
                .drawBehind {
                    val r = CornerRadius(16.dp.toPx())
                    drawRoundRect(Lobby.Ink, topLeft = Offset(0f, 4.dp.toPx()), size = size, cornerRadius = r)
                    drawRoundRect(Brush.verticalGradient(listOf(Color(0xFFF4F7FF), Color(0xFFD6E1FF))), cornerRadius = r)
                }
                .border(3.dp, Lobby.Ink, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(value, maxLines = 1, softWrap = false, style = TextStyle(fontFamily = Lobby.Rubik, fontWeight = FontWeight.Black, fontSize = 48.sp, color = Lobby.Ink, fontFeatureSettings = "tnum"))
        }
        Spacer(Modifier.height(8.dp))
        Text(label, style = TextStyle(fontFamily = Lobby.Rubik, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Lobby.Sub))
    }
}

/** Мелкий текст «Игрового лобби». */
@Composable
fun LobbyText(text: String, size: TextUnit = 15.sp, color: Color = Lobby.Sub, weight: FontWeight = FontWeight.Bold, align: TextAlign = TextAlign.Start, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, style = TextStyle(fontFamily = Lobby.Rubik, fontWeight = weight, fontSize = size, color = color, textAlign = align))
}

/** Цвета группы: (плашка значка, светлый для цифр, верх шкалы, низ шкалы). */
data class GroupColors(val badge: Color, val light: Color, val barTop: Color, val barBottom: Color)

fun colorsOf(kind: ru.atlas404.androidblock.domain.GroupKind): GroupColors = when (kind) {
    ru.atlas404.androidblock.domain.GroupKind.GAMES -> GroupColors(Lobby.Games, Color(0xFFFFB199), Color(0xFFFFC2A8), Lobby.Games)
    ru.atlas404.androidblock.domain.GroupKind.SOCIAL -> GroupColors(Lobby.Social, Color(0xFFA9CCFF), Color(0xFFB8D6FF), Lobby.Social)
    ru.atlas404.androidblock.domain.GroupKind.STUDY -> GroupColors(Lobby.Study, Color(0xFF9FF0C4), Color(0xFF8DFFC4), Color(0xFF22C47E))
    ru.atlas404.androidblock.domain.GroupKind.CUSTOM -> GroupColors(Color(0xFFE8A200), Color(0xFFFFE08A), Color(0xFFFFE066), Color(0xFFFFB800))
}

fun glyphOf(kind: ru.atlas404.androidblock.domain.GroupKind): ImageVector = when (kind) {
    ru.atlas404.androidblock.domain.GroupKind.GAMES -> Glyphs.Game
    ru.atlas404.androidblock.domain.GroupKind.SOCIAL -> Glyphs.Social
    ru.atlas404.androidblock.domain.GroupKind.STUDY -> Glyphs.Book
    ru.atlas404.androidblock.domain.GroupKind.CUSTOM -> Glyphs.Star
}

/**
 * Тёмная обводка текста «Игрового лобби»: под текстом рисуются его копии цвета чернил, сдвинутые по кругу
 * на radiusDp (и ещё на dropDp вниз — объём). Обычные глифы из кэша — дёшево даже в окне со стикером;
 * обводка контуром (Stroke) рисовалась путём на каждом кадре (AB-53).
 */
@Composable
fun Modifier.inkOutline(text: String, style: TextStyle, maxLines: Int, softWrap: Boolean, radiusDp: Float, dropDp: Float): Modifier {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(cacheSize = 1)
    return this.then(
        Modifier.drawWithCache {
            val layout = measurer.measure(
                AnnotatedString(text),
                style.copy(color = Lobby.Ink, shadow = null),
                overflow = TextOverflow.Clip,
                softWrap = softWrap,
                maxLines = maxLines,
                // та же ширина, что у самого текста (fillMaxWidth задаёт её жёстко): иначе строка по центру уезжала влево и двоилась
                constraints = Constraints.fixedWidth(size.width.toInt().coerceAtLeast(1)),
            )
            val r = radiusDp.dp.toPx()
            val drop = dropDp.dp.toPx()
            val steps = 16
            val offsets = buildList {
                for (i in 0 until steps) {
                    val a = 2.0 * Math.PI * i / steps
                    add(Offset((r * kotlin.math.cos(a)).toFloat(), (r * kotlin.math.sin(a)).toFloat()))
                }
                if (drop > 0f) for (i in 0 until steps) {
                    val a = 2.0 * Math.PI * i / steps
                    add(Offset((r * kotlin.math.cos(a)).toFloat(), (r * kotlin.math.sin(a)).toFloat() + drop))
                }
            }
            onDrawBehind { offsets.forEach { drawText(layout, topLeft = it) } }
        },
    )
}
