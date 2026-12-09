package pro.devapp.walkietalkiek.core.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * The system font covers Latin and Arabic with matching weights, so both languages
 * look native without bundling fonts.
 *
 * letterSpacing is 0 everywhere on purpose: any positive tracking pulls Arabic letters
 * apart and breaks the joins between them. Line heights are generous because Arabic
 * glyphs (diacritics, descenders) are taller than Latin ones.
 */
private fun style(size: Int, line: Int, weight: FontWeight) = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = 0.sp
)

val Typography = Typography(
    displayLarge = style(52, 64, FontWeight.Bold),
    displayMedium = style(44, 56, FontWeight.Bold),
    displaySmall = style(36, 46, FontWeight.Bold),
    headlineLarge = style(32, 42, FontWeight.Bold),
    headlineMedium = style(28, 38, FontWeight.Bold),
    headlineSmall = style(24, 34, FontWeight.SemiBold),
    titleLarge = style(21, 30, FontWeight.SemiBold),
    titleMedium = style(16, 24, FontWeight.SemiBold),
    titleSmall = style(14, 22, FontWeight.SemiBold),
    bodyLarge = style(16, 26, FontWeight.Normal),
    bodyMedium = style(14, 22, FontWeight.Normal),
    bodySmall = style(12, 18, FontWeight.Normal),
    labelLarge = style(14, 20, FontWeight.Medium),
    labelMedium = style(12, 18, FontWeight.Medium),
    labelSmall = style(11, 16, FontWeight.Medium)
)
