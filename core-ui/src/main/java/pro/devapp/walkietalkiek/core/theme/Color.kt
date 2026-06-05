package pro.devapp.walkietalkiek.core.theme

import androidx.compose.ui.graphics.Color

data class AccentPalette(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color
)

val PurplePalette = AccentPalette(
    primary = Color(0xFFA970FF),
    secondary = Color(0xFFC49BFF),
    tertiary = Color(0xFF7E4EDC)
)

val RedPalette = AccentPalette(
    primary = Color(0xFFFF5252),
    secondary = Color(0xFFFF8A80),
    tertiary = Color(0xFFCC3A3A)
)

val BluePalette = AccentPalette(
    primary = Color(0xFF22D3EE),
    secondary = Color(0xFF67E8F9),
    tertiary = Color(0xFFFF1744)
)

val GreenPalette = AccentPalette(
    primary = Color(0xFF22C55E),
    secondary = Color(0xFF86EFAC),
    tertiary = Color(0xFF16A34A)
)

val YellowPalette = AccentPalette(
    primary = Color(0xFFFFD54F),
    secondary = Color(0xFFFFE082),
    tertiary = Color(0xFFFFB300)
)

val Black900 = Color(0xFF0B0E14)
val Black800 = Color(0xFF101722)
val Black700 = Color(0xFF162131)
val Black500 = Color(0xFF2E2E2E)

val TextLight = Color(0xFFFFFFFF)
val TextMuted = Color(0xFF94A3B8)
val TextDark = Color(0xFF121212)
val TextDarkMuted = Color(0xFF4A4A4A)

val LightBackground = Color(0xFFF6F8FB)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFE8EDF5)
