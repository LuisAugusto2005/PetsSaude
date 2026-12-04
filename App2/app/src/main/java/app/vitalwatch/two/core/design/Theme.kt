@file:OptIn(ExperimentalTextApi::class)

package app.vitalwatch.two.core.design

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.vitalwatch.two.R
import app.vitalwatch.two.domain.Mood

/** Par de cores de um estado: a tinta forte e o fundo suave por tras dela. */
@Immutable
data class Tone(val ink: Color, val wash: Color, val onInk: Color = Color.White)

@Immutable
data class Palette(
    val canvas: Color,
    val surface: Color,
    val raised: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val sage: Color,
    val sageWash: Color,
    val sand: Color,
    val fine: Tone,
    val attention: Tone,
    val emergency: Tone,
    val quiet: Tone,
    val shadow: Color,
    val dark: Boolean,
) {
    fun mood(m: Mood): Tone = when (m) {
        Mood.Fine -> fine
        Mood.Attention -> attention
        Mood.Emergency -> emergency
        Mood.Quiet, Mood.NoBand -> quiet
    }
}

private val Light = Palette(
    canvas = Color(0xFFF6F2EC),
    surface = Color(0xFFFFFFFF),
    raised = Color(0xFFFBF8F4),
    text = Color(0xFF2A2724),
    muted = Color(0xFF7A736B),
    faint = Color(0xFFEDE7DF),
    sage = Color(0xFF4F7F6E),
    sageWash = Color(0xFFE3EEE8),
    sand = Color(0xFFEADFCF),
    fine = Tone(Color(0xFF4F7F6E), Color(0xFFE3EEE8)),
    attention = Tone(Color(0xFFC98A22), Color(0xFFFBEFD9)),
    emergency = Tone(Color(0xFFD6453D), Color(0xFFFBE4E1)),
    quiet = Tone(Color(0xFF9C9389), Color(0xFFEFEAE4)),
    shadow = Color(0xFF6B5A45),
    dark = false,
)

private val Dark = Palette(
    canvas = Color(0xFF1B1A18),
    surface = Color(0xFF262421),
    raised = Color(0xFF2E2B28),
    text = Color(0xFFF1ECE5),
    muted = Color(0xFFA9A097),
    faint = Color(0xFF34312D),
    sage = Color(0xFF8DBBA8),
    sageWash = Color(0xFF2C3A34),
    sand = Color(0xFF3A342C),
    fine = Tone(Color(0xFF8DBBA8), Color(0xFF2C3A34), Color(0xFF14211C)),
    attention = Tone(Color(0xFFF0B85A), Color(0xFF3D3222), Color(0xFF2A1E08)),
    emergency = Tone(Color(0xFFF0675E), Color(0xFF462824)),
    quiet = Tone(Color(0xFF8E867D), Color(0xFF302D2A)),
    shadow = Color(0xFF000000),
    dark = true,
)

val LocalPalette = staticCompositionLocalOf { Light }

object Soft {
    val colors: Palette
        @Composable @ReadOnlyComposable get() = LocalPalette.current
    val card = RoundedCornerShape(28.dp)
    val button = RoundedCornerShape(20.dp)
    val field = RoundedCornerShape(18.dp)
    val pill = RoundedCornerShape(50)
}

private fun nunito(w: Int) = Font(
    R.font.nunito,
    weight = FontWeight(w),
    variationSettings = FontVariation.Settings(FontVariation.weight(w)),
)

val Nunito = FontFamily(nunito(400), nunito(500), nunito(600), nunito(700), nunito(800))

private fun style(size: Int, weight: Int, line: Int = (size * 1.3).toInt()) =
    TextStyle(fontFamily = Nunito, fontSize = size.sp, fontWeight = FontWeight(weight), lineHeight = line.sp)

/** Escala grande: corpo 17, cartao 22, tela 32. */
private val Type = Typography(
    displayLarge = style(44, 800, 50),
    displayMedium = style(36, 800, 42),
    headlineLarge = style(32, 800, 38),
    headlineMedium = style(26, 700, 32),
    titleLarge = style(22, 700, 28),
    titleMedium = style(19, 700, 25),
    titleSmall = style(17, 700, 22),
    bodyLarge = style(17, 500, 25),
    bodyMedium = style(15, 500, 22),
    bodySmall = style(13, 500, 18),
    labelLarge = style(17, 700, 22),
    labelMedium = style(14, 700, 18),
    labelSmall = style(12, 700, 16),
)

@Composable
fun SoftTheme(content: @Composable () -> Unit) {
    val p = if (isSystemInDarkTheme()) Dark else Light
    val scheme = if (p.dark) {
        darkColorScheme(
            primary = p.sage, onPrimary = p.fine.onInk, primaryContainer = p.sageWash, onPrimaryContainer = p.text,
            background = p.canvas, onBackground = p.text, surface = p.surface, onSurface = p.text,
            surfaceVariant = p.faint, onSurfaceVariant = p.muted, outline = p.faint, error = p.emergency.ink,
            surfaceContainerLow = p.surface, surfaceContainer = p.surface, surfaceContainerHigh = p.raised,
        )
    } else {
        lightColorScheme(
            primary = p.sage, onPrimary = Color.White, primaryContainer = p.sageWash, onPrimaryContainer = p.text,
            background = p.canvas, onBackground = p.text, surface = p.surface, onSurface = p.text,
            surfaceVariant = p.faint, onSurfaceVariant = p.muted, outline = p.faint, error = p.emergency.ink,
            surfaceContainerLow = p.surface, surfaceContainer = p.surface, surfaceContainerHigh = p.raised,
        )
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Type,
            shapes = Shapes(
                extraSmall = RoundedCornerShape(12.dp),
                small = RoundedCornerShape(16.dp),
                medium = RoundedCornerShape(20.dp),
                large = RoundedCornerShape(28.dp),
                extraLarge = RoundedCornerShape(32.dp),
            ),
            content = content,
        )
    }
}
