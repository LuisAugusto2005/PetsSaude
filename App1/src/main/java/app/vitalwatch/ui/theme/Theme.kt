package app.vitalwatch.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

private val Brand = Color(0xFF0E7C86)
private val BrandDark = Color(0xFF0A5A61)
private val BrandLight = Color(0xFF7FD3DA)

private val Light = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD3F0F2),
    onPrimaryContainer = BrandDark,
    secondary = Color(0xFF4A6360),
    secondaryContainer = Color(0xFFE2ECEB),
    onSecondaryContainer = Color(0xFF1B2B29),
    background = Color(0xFFF6F8F8),
    onBackground = Color(0xFF16211F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF16211F),
    surfaceVariant = Color(0xFFE8EEEE),
    onSurfaceVariant = Color(0xFF5D6B69),
    outline = Color(0xFFBCC8C7),
    outlineVariant = Color(0xFFE1E7E7),
    error = Color(0xFFC62839),
)

private val Dark = darkColorScheme(
    primary = BrandLight,
    onPrimary = Color(0xFF00363B),
    primaryContainer = Color(0xFF0F4F55),
    onPrimaryContainer = Color(0xFFD3F0F2),
    secondary = Color(0xFFB1CCC9),
    secondaryContainer = Color(0xFF2C3D3B),
    onSecondaryContainer = Color(0xFFDDE8E6),
    background = Color(0xFF0F1516),
    onBackground = Color(0xFFE3EBEA),
    surface = Color(0xFF172022),
    onSurface = Color(0xFFE3EBEA),
    surfaceVariant = Color(0xFF222D2F),
    onSurfaceVariant = Color(0xFF9AA8A6),
    outline = Color(0xFF3E4B4D),
    outlineVariant = Color(0xFF2A3537),
    error = Color(0xFFFF8A93),
)

/** Vermelho e ambar aparecem SO para severidade de alerta. */
@Immutable
data class SeverityColors(
    val critical: Color,
    val onCritical: Color,
    val criticalSoft: Color,
    val warn: Color,
    val onWarn: Color,
    val warnSoft: Color,
    val ok: Color,
    val okSoft: Color,
    val muted: Color,
    val mutedSoft: Color,
)

private val LightSeverity = SeverityColors(
    critical = Color(0xFFC62839), onCritical = Color.White, criticalSoft = Color(0xFFFBE3E5),
    warn = Color(0xFFB87300), onWarn = Color.White, warnSoft = Color(0xFFFFF0D4),
    ok = Color(0xFF237A52), okSoft = Color(0xFFDDF2E6),
    muted = Color(0xFF6F7E7D), mutedSoft = Color(0xFFE8EEEE),
)

private val DarkSeverity = SeverityColors(
    critical = Color(0xFFFF6B78), onCritical = Color(0xFF3B0007), criticalSoft = Color(0xFF4A1A20),
    warn = Color(0xFFFFB84D), onWarn = Color(0xFF2A1C00), warnSoft = Color(0xFF3F2F10),
    ok = Color(0xFF6FD4A0), okSoft = Color(0xFF173A2A),
    muted = Color(0xFF9AA8A6), mutedSoft = Color(0xFF222D2F),
)

val LocalSeverity = staticCompositionLocalOf { LightSeverity }

private val Type = Typography().run {
    copy(
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
    )
}

@Composable
fun VitalWatchTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalSeverity provides if (dark) DarkSeverity else LightSeverity) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)
    }
}

object Severity {
    val colors: SeverityColors
        @Composable get() = LocalSeverity.current
}
