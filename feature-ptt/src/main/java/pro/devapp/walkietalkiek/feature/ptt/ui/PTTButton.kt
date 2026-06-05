package pro.devapp.walkietalkiek.feature.ptt.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun PTTButton(
    modifier: Modifier = Modifier,
    buttonSize: Dp = 228.dp,
    isOnline: Boolean = true,
    isEnabled: Boolean = true,
    isLockedByRemote: Boolean = false,
    isRemoteSpeaking: Boolean = false,
    isRecording: Boolean = false,
    remainingSeconds: Int = 0,
    remainingMillis: Long = 0L,
    totalSeconds: Int = 10,
    onPress: () -> Unit = {},
    onRelease: () -> Unit = {}
) {
    val transition = rememberInfiniteTransition(label = "ptt-command-button")
    val pulse by transition.animateFloat(
        initialValue = 0.84f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1250, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ptt-ring-pulse"
    )
    val sweepRotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ptt-sweep"
    )
    val pressProgress by animateFloatAsState(
        targetValue = if (isRecording) 1f else 0f,
        animationSpec = tween(durationMillis = 110, easing = LinearEasing),
        label = "ptt-recording-progress"
    )
    val totalMillis = totalSeconds.coerceAtLeast(1) * 1000L
    val remainingFractionTarget = when {
        remainingMillis > 0L -> (remainingMillis.toFloat() / totalMillis.toFloat()).coerceIn(0f, 1f)
        remainingSeconds > 0 -> (remainingSeconds.toFloat() / totalSeconds.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        isRecording -> 0f
        else -> 1f
    }
    val remainingFraction by animateFloatAsState(
        targetValue = remainingFractionTarget,
        animationSpec = tween(durationMillis = 120, easing = LinearEasing),
        label = "ptt-remaining-fraction"
    )

    val disabled = !isOnline || !isEnabled
    val busyRemote = isLockedByRemote || isRemoteSpeaking
    val cyan = Color(0xFF22D3EE)
    val crimson = Color(0xFFFF1744)
    val muted = Color(0xFF64748B)
    val activeColor = when {
        disabled -> muted
        isRecording -> crimson
        busyRemote -> crimson
        else -> cyan
    }
    val glassFillTop = if (isRecording) {
        Color(0xFF26070D).copy(alpha = 0.72f)
    } else {
        Color(0xFF0F2433).copy(alpha = 0.58f)
    }
    val glassFillBottom = if (isRecording) {
        Color(0xFF05070C).copy(alpha = 0.96f)
    } else {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.76f)
    }
    val touchSize = buttonSize * 0.76f

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(buttonSize)) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val outerRadius = size.minDimension * 0.46f
            val coreRadius = size.minDimension * 0.34f
            val pulseRadius = outerRadius * pulse

            drawCircle(
                color = activeColor.copy(alpha = if (disabled) 0.04f else 0.13f + pressProgress * 0.08f),
                radius = pulseRadius,
                center = center,
                style = Stroke(width = 10.dp.toPx())
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        activeColor.copy(alpha = if (disabled) 0.06f else 0.22f + pressProgress * 0.12f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = outerRadius * 1.35f
                ),
                radius = outerRadius * 1.26f,
                center = center
            )
            drawCircle(
                color = activeColor.copy(alpha = if (disabled) 0.34f else 0.88f),
                radius = outerRadius,
                center = center,
                style = Stroke(width = 2.4.dp.toPx())
            )
            drawCircle(
                color = activeColor.copy(alpha = if (disabled) 0.08f else 0.28f + pressProgress * 0.20f),
                radius = coreRadius * (1.18f + pressProgress * 0.04f),
                center = center,
                style = Stroke(width = (8f + pressProgress * 4f).dp.toPx())
            )
            if (isRecording) {
                drawArc(
                    color = Color.White.copy(alpha = 0.92f),
                    startAngle = -90f,
                    sweepAngle = 360f * remainingFraction,
                    useCenter = false,
                    topLeft = Offset(center.x - outerRadius, center.y - outerRadius),
                    size = Size(outerRadius * 2f, outerRadius * 2f),
                    style = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            rotate(degrees = sweepRotation, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            activeColor.copy(alpha = 0.0f),
                            activeColor.copy(alpha = if (disabled) 0.16f else 0.82f),
                            Color.Transparent
                        ),
                        center = center
                    ),
                    startAngle = -24f,
                    sweepAngle = 56f,
                    useCenter = false,
                    topLeft = Offset(center.x - outerRadius, center.y - outerRadius),
                    size = Size(outerRadius * 2f, outerRadius * 2f),
                    style = Stroke(width = 5.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        activeColor.copy(alpha = 0.16f + pressProgress * 0.18f),
                        Color.Transparent
                    ),
                    center = Offset(center.x - coreRadius * 0.20f, center.y - coreRadius * 0.28f),
                    radius = coreRadius * 1.15f
                ),
                radius = coreRadius * 1.08f,
                center = center
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isRecording) 0.08f else 0.13f),
                        glassFillTop,
                        glassFillBottom
                    ),
                    startY = center.y - coreRadius,
                    endY = center.y + coreRadius
                ),
                radius = coreRadius,
                center = center
            )
            if (pressProgress > 0f) {
                drawCircle(
                    color = crimson.copy(alpha = 0.20f + pressProgress * 0.22f),
                    radius = coreRadius,
                    center = center
                )
            }
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        activeColor.copy(alpha = if (disabled) 0.20f else 0.95f),
                        Color.White.copy(alpha = 0.24f),
                        Color(0xFF334155).copy(alpha = 0.0f)
                    ),
                    start = Offset(center.x - coreRadius * 0.72f, center.y - coreRadius * 0.78f),
                    end = Offset(center.x + coreRadius * 0.72f, center.y + coreRadius * 0.78f)
                ),
                radius = coreRadius,
                center = center,
                style = Stroke(width = (1.2f + pressProgress * 0.3f).dp.toPx())
            )
            drawCircle(
                color = activeColor.copy(alpha = if (disabled) 0.22f else 0.72f + pressProgress * 0.14f),
                radius = coreRadius * 0.78f,
                center = center,
                style = Stroke(width = 1.4.dp.toPx())
            )

            drawMicIcon(
                center = center,
                size = coreRadius * 1.05f,
                color = activeColor.copy(alpha = if (disabled) 0.42f else 0.98f),
                glowAlpha = if (disabled) 0.06f else 0.28f + pressProgress * 0.22f
            )
        }

        Box(
            modifier = Modifier
                .size(touchSize)
                .pointerInput(isEnabled, isOnline, isLockedByRemote) {
                    detectTapGestures(
                        onPress = {
                            if (!isEnabled || !isOnline) return@detectTapGestures
                            try {
                                onPress()
                                awaitRelease()
                            } finally {
                                onRelease()
                            }
                        }
                    )
                }
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawMicIcon(
    center: Offset,
    size: Float,
    color: Color,
    glowAlpha: Float
) {
    val stroke = Stroke(width = size * 0.08f, cap = StrokeCap.Round)
    val glowStroke = Stroke(width = size * 0.18f, cap = StrokeCap.Round)
    val micWidth = size * 0.34f
    val micHeight = size * 0.58f
    val micTopLeft = Offset(center.x - micWidth / 2f, center.y - micHeight * 0.62f)

    drawRoundRect(
        color = color.copy(alpha = glowAlpha),
        topLeft = micTopLeft,
        size = Size(micWidth, micHeight),
        cornerRadius = CornerRadius(micWidth / 2f, micWidth / 2f),
        style = glowStroke
    )
    drawRoundRect(
        color = color.copy(alpha = 0.16f),
        topLeft = micTopLeft,
        size = Size(micWidth, micHeight),
        cornerRadius = CornerRadius(micWidth / 2f, micWidth / 2f)
    )
    drawRoundRect(
        color = color,
        topLeft = micTopLeft,
        size = Size(micWidth, micHeight),
        cornerRadius = CornerRadius(micWidth / 2f, micWidth / 2f),
        style = stroke
    )
    drawArc(
        color = color.copy(alpha = glowAlpha),
        startAngle = 24f,
        sweepAngle = 132f,
        useCenter = false,
        topLeft = Offset(center.x - size * 0.34f, center.y - size * 0.18f),
        size = Size(size * 0.68f, size * 0.52f),
        style = glowStroke
    )
    drawArc(
        color = color,
        startAngle = 24f,
        sweepAngle = 132f,
        useCenter = false,
        topLeft = Offset(center.x - size * 0.34f, center.y - size * 0.18f),
        size = Size(size * 0.68f, size * 0.52f),
        style = stroke
    )
    drawLine(
        color = color.copy(alpha = glowAlpha),
        start = Offset(center.x, center.y + size * 0.24f),
        end = Offset(center.x, center.y + size * 0.46f),
        strokeWidth = size * 0.18f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = Offset(center.x, center.y + size * 0.24f),
        end = Offset(center.x, center.y + size * 0.46f),
        strokeWidth = size * 0.08f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color.copy(alpha = glowAlpha),
        start = Offset(center.x - size * 0.22f, center.y + size * 0.48f),
        end = Offset(center.x + size * 0.22f, center.y + size * 0.48f),
        strokeWidth = size * 0.18f,
        cap = StrokeCap.Round
    )
    drawLine(
        color = color,
        start = Offset(center.x - size * 0.22f, center.y + size * 0.48f),
        end = Offset(center.x + size * 0.22f, center.y + size * 0.48f),
        strokeWidth = size * 0.08f,
        cap = StrokeCap.Round
    )
    repeat(2) { index ->
        val radius = size * (0.52f + index * 0.16f)
        drawArc(
            color = color.copy(alpha = 0.26f - index * 0.08f),
            startAngle = -38f,
            sweepAngle = 76f,
            useCenter = false,
            topLeft = Offset(center.x - radius / 2f, center.y - radius / 2f),
            size = Size(radius, radius),
            style = Stroke(width = size * 0.045f, cap = StrokeCap.Round)
        )
    }
}
