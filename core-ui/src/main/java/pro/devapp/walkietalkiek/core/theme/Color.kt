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

/** "Cosmic violet": electric violet to neon orchid on near-black plum. */
val CosmicPalette = AccentPalette(
    light = Color(0xFF6D28D9),
    dark = Color(0xFF8B5CF6),
    lightAlt = Color(0xFFA855F7),
    darkAlt = Color(0xFFC084FC)
)

/** Neutral surfaces. Cards sit on [background] one step lighter (light) / lighter (dark). */
object Neutral {
    // Light: lavender-tinted whites
    val LightBackground = Color(0xFFF6F3FC)
    val LightSurface = Color(0xFFFFFFFF)
    val LightContainerLow = Color(0xFFFAF8FE)
    val LightContainer = Color(0xFFEFEAF9)
    val LightContainerHigh = Color(0xFFE6DFF4)
    val LightOutline = Color(0xFF8A7FA3)
    val LightOutlineVariant = Color(0xFFDDD4F0)
    val LightOnSurface = Color(0xFF16101F)
    val LightOnSurfaceVariant = Color(0xFF5E5575)

    // Dark: void black with obsidian-violet surfaces
    val DarkBackground = Color(0xFF07050A)
    val DarkSurface = Color(0xFF120D1D)
    val DarkContainerLow = Color(0xFF0E0A16)
    val DarkContainer = Color(0xFF171124)
    val DarkContainerHigh = Color(0xFF211833)
    val DarkOutline = Color(0xFF7A6E94)
    val DarkOutlineVariant = Color(0xFF2E2250)
    val DarkOnSurface = Color(0xFFFFFFFF)
    val DarkOnSurfaceVariant = Color(0xFFA79EB8)
    /** The faint plum glow behind the main content. */
    val DarkGlow = Color(0xFF140A24)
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
                success = Color(0xFF10B981),
                onSuccess = Color(0xFF04150D),
                warning = Color(0xFFFFB84D),
                talking = Color(0xFFFB4F7A),
                listening = Color(0xFF38BDF8),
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
