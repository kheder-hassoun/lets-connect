package pro.devapp.walkietalkiek.core.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * One accent, tuned separately for each brightness: a saturated mid-tone reads on white,
 * a lighter tone reads on near-black. Contrast of the main text/button pairs is >= 4.5:1.
 */
@Immutable
data class AccentPalette(
    val light: Color,
    val dark: Color,
    /** Second hue for gradients (brand mark, hero areas). */
    val lightAlt: Color,
    val darkAlt: Color
)

val BluePalette = AccentPalette(
    light = Color(0xFF1558D6),
    dark = Color(0xFF7DB2FF),
    lightAlt = Color(0xFF0AA5C2),
    darkAlt = Color(0xFF4CD6EE)
)

val GreenPalette = AccentPalette(
    light = Color(0xFF0B7A55),
    dark = Color(0xFF4ADE9A),
    lightAlt = Color(0xFF3F9D2E),
    darkAlt = Color(0xFF9BE56C)
)

val PurplePalette = AccentPalette(
    light = Color(0xFF6A3FD8),
    dark = Color(0xFFB79CFF),
    lightAlt = Color(0xFFC2308F),
    darkAlt = Color(0xFFFF8BCB)
)

/** Neutral surfaces. Cards sit on [background] one step lighter (light) / lighter (dark). */
object Neutral {
    // Light
    val LightBackground = Color(0xFFF4F6FA)
    val LightSurface = Color(0xFFFFFFFF)
    val LightContainerLow = Color(0xFFF8F9FC)
    val LightContainer = Color(0xFFEDF0F6)
    val LightContainerHigh = Color(0xFFE5E9F1)
    val LightOutline = Color(0xFF8590A3)
    val LightOutlineVariant = Color(0xFFDCE1EA)
    val LightOnSurface = Color(0xFF0E1420)
    val LightOnSurfaceVariant = Color(0xFF566176)

    // Dark
    val DarkBackground = Color(0xFF090C12)
    val DarkSurface = Color(0xFF121722)
    val DarkContainerLow = Color(0xFF0F131C)
    val DarkContainer = Color(0xFF1A2130)
    val DarkContainerHigh = Color(0xFF232C3E)
    val DarkOutline = Color(0xFF6C7890)
    val DarkOutlineVariant = Color(0xFF262F40)
    val DarkOnSurface = Color(0xFFEAEFF7)
    val DarkOnSurfaceVariant = Color(0xFF9DA9BD)
}

/** Meaning-carrying colors that Material's scheme has no slot for. */
@Immutable
data class ExtraColors(
    val success: Color,
    val onSuccess: Color,
    val warning: Color,
    /** You are transmitting. */
    val talking: Color,
    /** The other device is transmitting. */
    val listening: Color,
    /** Gradient pair behind the brand mark and hero areas. */
    val brandStart: Color,
    val brandEnd: Color
) {
    companion object {
        fun forMode(dark: Boolean, accent: AccentPalette) = if (dark) {
            ExtraColors(
                success = Color(0xFF4ADE9A),
                onSuccess = Color(0xFF04150D),
                warning = Color(0xFFFFB84D),
                talking = Color(0xFFFF6B6B),
                listening = Color(0xFF5EC8FF),
                brandStart = accent.dark,
                brandEnd = accent.darkAlt
            )
        } else {
            ExtraColors(
                success = Color(0xFF0E8A4F),
                onSuccess = Color.White,
                warning = Color(0xFFB45309),
                talking = Color(0xFFD92D3A),
                listening = Color(0xFF0A7CB8),
                brandStart = accent.light,
                brandEnd = accent.lightAlt
            )
        }
    }
}
