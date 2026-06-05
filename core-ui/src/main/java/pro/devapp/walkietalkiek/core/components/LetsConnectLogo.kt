package pro.devapp.walkietalkiek.core.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.abs
import kotlin.math.min

@Composable
fun LetsConnectLogo(
    modifier: Modifier = Modifier,
    animateSignals: Boolean = false
) {
    val signalTransition = rememberInfiniteTransition(label = "lets-connect-logo-wave")
    val signalProgress by signalTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "lets-connect-logo-signal-progress"
    )

    Canvas(modifier = modifier) {
        val side = size.minDimension
        val center = Offset(size.width / 2f, size.height / 2f)
        val left = center.x - side / 2f
        val top = center.y - side / 2f
        val cyan = Color(0xFF22D3EE)
        val cyanHot = Color(0xFF67E8F9)
        val crimson = Color(0xFFFF1744)
        val crimsonHot = Color(0xFFFF5B73)
        val white = Color(0xFFF8FAFC)
        val silver = Color(0xFFCBD5E1)
        val coreWidth = side * 0.18f
        val coreHeight = side * 0.38f
        val antennaWidth = side * 0.072f
        val antennaHeight = side * 0.28f
        val arcStroke = side * 0.082f
        val innerSignal = signalVisibility(signalProgress, 0, animateSignals)
        val outerSignal = signalVisibility(signalProgress, 1, animateSignals)

        drawArc(
            color = cyan.copy(alpha = 0.02f + 0.24f * outerSignal),
            startAngle = 124f,
            sweepAngle = 112f,
            useCenter = false,
            topLeft = Offset(left + side * 0.05f, top + side * 0.16f),
            size = Size(side * 0.42f, side * 0.68f),
            style = Stroke(width = arcStroke * 1.9f, cap = StrokeCap.Round)
        )
        drawArc(
            color = cyan.copy(alpha = 0.02f + 0.28f * innerSignal),
            startAngle = 126f,
            sweepAngle = 108f,
            useCenter = false,
            topLeft = Offset(left + side * 0.23f, top + side * 0.27f),
            size = Size(side * 0.25f, side * 0.46f),
            style = Stroke(width = arcStroke * 1.65f, cap = StrokeCap.Round)
        )
        drawArc(
            brush = Brush.linearGradient(
                colors = listOf(cyanHot, cyan),
                start = Offset(left + side * 0.10f, center.y),
                end = Offset(left + side * 0.39f, center.y)
            ),
            startAngle = 124f,
            sweepAngle = 112f,
            useCenter = false,
            topLeft = Offset(left + side * 0.05f, top + side * 0.16f),
            size = Size(side * 0.42f, side * 0.68f),
            style = Stroke(width = arcStroke, cap = StrokeCap.Round),
            alpha = 0.04f + 0.96f * outerSignal
        )
        drawArc(
            brush = Brush.linearGradient(
                colors = listOf(cyanHot, cyan),
                start = Offset(left + side * 0.27f, center.y),
                end = Offset(left + side * 0.46f, center.y)
            ),
            startAngle = 126f,
            sweepAngle = 108f,
            useCenter = false,
            topLeft = Offset(left + side * 0.23f, top + side * 0.27f),
            size = Size(side * 0.25f, side * 0.46f),
            style = Stroke(width = arcStroke, cap = StrokeCap.Round),
            alpha = 0.04f + 0.96f * innerSignal
        )

        drawArc(
            color = crimson.copy(alpha = 0.02f + 0.24f * outerSignal),
            startAngle = -56f,
            sweepAngle = 112f,
            useCenter = false,
            topLeft = Offset(left + side * 0.53f, top + side * 0.16f),
            size = Size(side * 0.42f, side * 0.68f),
            style = Stroke(width = arcStroke * 1.9f, cap = StrokeCap.Round)
        )
        drawArc(
            color = crimson.copy(alpha = 0.02f + 0.28f * innerSignal),
            startAngle = -54f,
            sweepAngle = 108f,
            useCenter = false,
            topLeft = Offset(left + side * 0.52f, top + side * 0.27f),
            size = Size(side * 0.25f, side * 0.46f),
            style = Stroke(width = arcStroke * 1.65f, cap = StrokeCap.Round)
        )
        drawArc(
            brush = Brush.linearGradient(
                colors = listOf(crimson, crimsonHot),
                start = Offset(left + side * 0.61f, center.y),
                end = Offset(left + side * 0.90f, center.y)
            ),
            startAngle = -56f,
            sweepAngle = 112f,
            useCenter = false,
            topLeft = Offset(left + side * 0.53f, top + side * 0.16f),
            size = Size(side * 0.42f, side * 0.68f),
            style = Stroke(width = arcStroke, cap = StrokeCap.Round),
            alpha = 0.04f + 0.96f * outerSignal
        )
        drawArc(
            brush = Brush.linearGradient(
                colors = listOf(crimson, crimsonHot),
                start = Offset(left + side * 0.54f, center.y),
                end = Offset(left + side * 0.73f, center.y)
            ),
            startAngle = -54f,
            sweepAngle = 108f,
            useCenter = false,
            topLeft = Offset(left + side * 0.52f, top + side * 0.27f),
            size = Size(side * 0.25f, side * 0.46f),
            style = Stroke(width = arcStroke, cap = StrokeCap.Round),
            alpha = 0.04f + 0.96f * innerSignal
        )

        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(white, silver, white),
                startY = top + side * 0.10f,
                endY = top + side * 0.82f
            ),
            topLeft = Offset(center.x - antennaWidth / 2f, top + side * 0.08f),
            size = Size(antennaWidth, antennaHeight),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(antennaWidth / 2f)
        )
        drawRoundRect(
            brush = Brush.verticalGradient(
                colors = listOf(white, Color(0xFFE2E8F0), silver),
                startY = center.y - coreHeight * 0.48f,
                endY = center.y + coreHeight * 0.52f
            ),
            topLeft = Offset(center.x - coreWidth / 2f, center.y - coreHeight * 0.35f),
            size = Size(coreWidth, coreHeight),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(coreWidth / 2f)
        )
        drawRoundRect(
            color = Color.White.copy(alpha = 0.34f),
            topLeft = Offset(center.x - coreWidth * 0.24f, center.y - coreHeight * 0.20f),
            size = Size(coreWidth * 0.12f, coreHeight * 0.54f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(coreWidth * 0.06f)
        )
    }
}

private fun signalVisibility(
    progress: Float,
    index: Int,
    animateSignals: Boolean
): Float {
    if (!animateSignals) {
        return 1f
    }
    val signalCount = 2f
    val position = progress * signalCount
    val distance = abs(position - index)
    val wrappedDistance = min(distance, signalCount - distance)
    return (1f - wrappedDistance).coerceIn(0f, 1f)
}
