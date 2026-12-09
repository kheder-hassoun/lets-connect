package pro.devapp.walkietalkiek.core.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import pro.devapp.walkietalkiek.core.theme.extra

/**
 * The app mark: a microphone with signal arcs on a gradient tile. Drawn from the theme's
 * brand colors, so it follows the accent and works on light and dark backgrounds.
 * It is symmetric, so it needs no mirroring for right-to-left layouts.
 */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier) {
    val start = MaterialTheme.extra.brandStart
    val end = MaterialTheme.extra.brandEnd
    Canvas(modifier.size(size)) {
        val s = this.size.minDimension
        drawRoundRect(
            brush = Brush.linearGradient(listOf(start, end), Offset.Zero, Offset(s, s)),
            cornerRadius = CornerRadius(s * 0.28f)
        )
        val white = Color.White
        val cx = s / 2f
        // Capsule
        val capW = s * 0.20f
        val capH = s * 0.36f
        drawRoundRect(
            color = white,
            topLeft = Offset(cx - capW / 2f, s * 0.20f),
            size = Size(capW, capH),
            cornerRadius = CornerRadius(capW / 2f)
        )
        // Cradle, stem and base
        val stroke = Stroke(width = s * 0.055f, cap = StrokeCap.Round)
        val cradle = s * 0.34f
        drawArc(
            color = white,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(cx - cradle / 2f, s * 0.36f),
            size = Size(cradle, cradle * 0.9f),
            style = stroke
        )
        drawLine(white, Offset(cx, s * 0.36f + cradle * 0.9f), Offset(cx, s * 0.80f), stroke.width, StrokeCap.Round)
        drawLine(white, Offset(cx - s * 0.1f, s * 0.80f), Offset(cx + s * 0.1f, s * 0.80f), stroke.width, StrokeCap.Round)
        // Signal arcs, left and right
        val arcStroke = Stroke(width = s * 0.04f, cap = StrokeCap.Round)
        listOf(0.30f, 0.42f).forEachIndexed { i, r ->
            val alpha = if (i == 0) 0.9f else 0.5f
            val d = s * r * 2f
            drawArc(white.copy(alpha = alpha), 150f, 60f, false, Offset(cx - d / 2f, s * 0.40f - d / 2f), Size(d, d), style = arcStroke)
            drawArc(white.copy(alpha = alpha), -30f, 60f, false, Offset(cx - d / 2f, s * 0.40f - d / 2f), Size(d, d), style = arcStroke)
        }
    }
}
