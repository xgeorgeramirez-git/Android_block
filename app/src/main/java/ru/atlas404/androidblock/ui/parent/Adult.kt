package ru.atlas404.androidblock.ui.parent

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import ru.atlas404.androidblock.R

/**
 * Взрослый спокойный вид (ТЗ 8.0): экраны родителя и окно «Нужен PIN родителя».
 * Токены — plans/design-0.2.0/kit2.py (как в PC_block_soft 8.0 п. 9).
 */
object Adult {
    val Ink = Color(0xFF1A2238)
    val Muted = Color(0xFF5B6680)
    val Line = Color(0xFFDDE3EE)
    val Ground = Color(0xFFF3F5F9)
    val Blue = Color(0xFF2552D9)
    val BlueBg = Color(0xFFE6EDFF)
    val Green = Color(0xFF138A4F)
    val GreenBar = Color(0xFF1FA463)
    val Red = Color(0xFFC81E1E)
    val RedBar = Color(0xFFE5484D)
    val Orange = Color(0xFFC2410C)
    val PlusText = Color(0xFF0F7A45)
    val PlusBg = Color(0xFFE7F5EC)
    val GoldBg = Color(0xFFFFE7AD)
    val GoldText = Color(0xFF5A3B00)

    val Inter = FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal),
        Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold),
        Font(R.font.inter_bold, FontWeight.Bold),
        Font(R.font.inter_extrabold, FontWeight.ExtraBold),
    )

    private fun st(size: Int, w: FontWeight, c: Color = Ink) = TextStyle(fontFamily = Inter, fontWeight = w, fontSize = size.sp, color = c)

    val title = st(22, FontWeight.Bold)
    val h1 = st(24, FontWeight.Bold)
    val h2 = st(16, FontWeight.Bold)
    val body = st(15, FontWeight.Medium)
    val bodyStrong = st(15, FontWeight.SemiBold)
    val muted = st(14, FontWeight.Medium, Muted)
    val small = st(13, FontWeight.Medium, Muted)
    val error = st(14, FontWeight.SemiBold, Red)
    val link = st(15, FontWeight.SemiBold, Blue)
    val keypad = st(24, FontWeight.SemiBold)
    val button = st(15, FontWeight.SemiBold)
    val buttonPrimary = st(16, FontWeight.Bold, Color.White)
    val big = TextStyle(fontFamily = Inter, fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, color = Ink, fontFeatureSettings = "tnum")

    /** Остаток у родителя: > 1 ч — зелёный, > 15 мин — синий, иначе красный (ТЗ 8.0 п. 3). */
    fun remainColor(remainingMin: Long): Color = when {
        remainingMin > 60 -> Green
        remainingMin > 15 -> Blue
        else -> Red
    }

    fun remainBar(remainingMin: Long): Color = when {
        remainingMin > 60 -> GreenBar
        remainingMin > 15 -> Blue
        else -> RedBar
    }
}

/** Цвет значков строки состояния: тёмные на светлом экране родителя, светлые на синем экране ребёнка. */
@Composable
fun StatusBarIcons(dark: Boolean) {
    val view = androidx.compose.ui.platform.LocalView.current
    if (view.isInEditMode) return
    androidx.compose.runtime.SideEffect {
        val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        val c = androidx.core.view.WindowCompat.getInsetsController(window, view)
        if (c.isAppearanceLightStatusBars != dark) c.isAppearanceLightStatusBars = dark
    }
}

/** Material 3 в цветах и шрифте родителя — для полей ввода и переключателей. */
@Composable
fun AdultTheme(content: @Composable () -> Unit) {
    val base = Typography()
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Adult.Blue,
            onPrimary = Color.White,
            background = Adult.Ground,
            surface = Color.White,
            onSurface = Adult.Ink,
            onBackground = Adult.Ink,
            outline = Adult.Line,
            surfaceVariant = Adult.Ground,
            onSurfaceVariant = Adult.Muted,
            error = Adult.Red,
        ),
        typography = Typography(
            bodyLarge = base.bodyLarge.copy(fontFamily = Adult.Inter),
            bodyMedium = base.bodyMedium.copy(fontFamily = Adult.Inter),
            bodySmall = base.bodySmall.copy(fontFamily = Adult.Inter),
            titleLarge = base.titleLarge.copy(fontFamily = Adult.Inter),
            titleMedium = base.titleMedium.copy(fontFamily = Adult.Inter),
            titleSmall = base.titleSmall.copy(fontFamily = Adult.Inter),
            labelLarge = base.labelLarge.copy(fontFamily = Adult.Inter),
            labelMedium = base.labelMedium.copy(fontFamily = Adult.Inter),
            labelSmall = base.labelSmall.copy(fontFamily = Adult.Inter),
            headlineSmall = base.headlineSmall.copy(fontFamily = Adult.Inter),
        ),
        content = content,
    )
}
