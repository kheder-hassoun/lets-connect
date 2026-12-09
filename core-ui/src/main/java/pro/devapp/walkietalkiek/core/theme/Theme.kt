package pro.devapp.walkietalkiek.core.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import pro.devapp.walkietalkiek.core.settings.ThemeColor

private fun paletteFor(themeColor: ThemeColor): AccentPalette = when (themeColor) {
    ThemeColor.BLUE -> BluePalette
    ThemeColor.GREEN -> GreenPalette
    ThemeColor.PURPLE -> PurplePalette
}

/** A faint wash of [tint] over [base], used for "container" fills. */
private fun wash(base: Color, tint: Color, amount: Float) = lerp(base, tint, amount)

private fun lightScheme(accent: Color): ColorScheme = lightColorScheme(
    primary = accent,
    onPrimary = Color.White,
    primaryContainer = wash(Neutral.LightSurface, accent, 0.12f),
    onPrimaryContainer = accent,
    secondary = accent,
    onSecondary = Color.White,
    secondaryContainer = wash(Neutral.LightSurface, accent, 0.14f),
    onSecondaryContainer = Neutral.LightOnSurface,
    tertiary = Color(0xFF0A7CB8),
    onTertiary = Color.White,
    tertiaryContainer = wash(Neutral.LightSurface, Color(0xFF0A7CB8), 0.12f),
    onTertiaryContainer = Neutral.LightOnSurface,
    background = Neutral.LightBackground,
    onBackground = Neutral.LightOnSurface,
    surface = Neutral.LightSurface,
    onSurface = Neutral.LightOnSurface,
    surfaceVariant = Neutral.LightContainer,
    onSurfaceVariant = Neutral.LightOnSurfaceVariant,
    surfaceTint = accent,
    surfaceContainerLowest = Neutral.LightSurface,
    surfaceContainerLow = Neutral.LightContainerLow,
    surfaceContainer = Neutral.LightContainer,
    surfaceContainerHigh = Neutral.LightContainerHigh,
    surfaceContainerHighest = Neutral.LightContainerHigh,
    outline = Neutral.LightOutline,
    outlineVariant = Neutral.LightOutlineVariant,
    error = Color(0xFFD92D3A),
    onError = Color.White,
    errorContainer = wash(Neutral.LightSurface, Color(0xFFD92D3A), 0.12f),
    onErrorContainer = Color(0xFF8C1620)
)

private fun darkScheme(accent: Color): ColorScheme = darkColorScheme(
    primary = accent,
    onPrimary = Color(0xFF07101F),
    primaryContainer = wash(Neutral.DarkSurface, accent, 0.20f),
    onPrimaryContainer = accent,
    secondary = accent,
    onSecondary = Color(0xFF07101F),
    secondaryContainer = wash(Neutral.DarkSurface, accent, 0.22f),
    onSecondaryContainer = Neutral.DarkOnSurface,
    tertiary = Color(0xFF5EC8FF),
    onTertiary = Color(0xFF04141F),
    tertiaryContainer = wash(Neutral.DarkSurface, Color(0xFF5EC8FF), 0.18f),
    onTertiaryContainer = Neutral.DarkOnSurface,
    background = Neutral.DarkBackground,
    onBackground = Neutral.DarkOnSurface,
    surface = Neutral.DarkSurface,
    onSurface = Neutral.DarkOnSurface,
    surfaceVariant = Neutral.DarkContainer,
    onSurfaceVariant = Neutral.DarkOnSurfaceVariant,
    surfaceTint = accent,
    surfaceContainerLowest = Neutral.DarkBackground,
    surfaceContainerLow = Neutral.DarkContainerLow,
    surfaceContainer = Neutral.DarkContainer,
    surfaceContainerHigh = Neutral.DarkContainerHigh,
    surfaceContainerHighest = Neutral.DarkContainerHigh,
    outline = Neutral.DarkOutline,
    outlineVariant = Neutral.DarkOutlineVariant,
    error = Color(0xFFFF7A7A),
    onError = Color(0xFF2A0508),
    errorContainer = wash(Neutral.DarkSurface, Color(0xFFFF7A7A), 0.2f),
    onErrorContainer = Color(0xFFFFB4B4)
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

/** Spacing scale. Use these instead of ad-hoc dp values. */
object Spacing {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 24.dp
    val xxl = 32.dp
    /** Horizontal margin of every screen. */
    val screen = 20.dp
}

private val LocalExtraColors = staticCompositionLocalOf {
    ExtraColors.forMode(dark = true, accent = BluePalette)
}

val MaterialTheme.extra: ExtraColors
    @Composable @ReadOnlyComposable get() = LocalExtraColors.current

@Composable
fun DroidPTTTheme(
    darkTheme: Boolean,
    themeColor: ThemeColor = ThemeColor.BLUE,
    typography: Typography = Typography,
    content: @Composable () -> Unit
) {
    val palette = paletteFor(themeColor)
    val colorScheme = remember(darkTheme, themeColor) {
        if (darkTheme) darkScheme(palette.dark) else lightScheme(palette.light)
    }
    val extra = remember(darkTheme, themeColor) { ExtraColors.forMode(darkTheme, palette) }
    CompositionLocalProvider(LocalExtraColors provides extra) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = typography,
            shapes = AppShapes,
            content = content
        )
    }
}
