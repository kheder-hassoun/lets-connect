package pro.devapp.walkietalkiek.feature.ptt.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.koin.compose.koinInject
import pro.devapp.walkietalkiek.feature.ptt.R
import pro.devapp.walkietalkiek.feature.ptt.data.TransmissionHistoryItem
import pro.devapp.walkietalkiek.feature.ptt.data.TransmissionHistoryRepository
import pro.devapp.walkietalkiek.feature.ptt.data.TransmissionSessionType
import pro.devapp.walkietalkiek.feature.ptt.model.PttScreenState

@Composable
internal fun PttStatusBar(
    state: PttScreenState,
    canTalk: Boolean,
    modifier: Modifier = Modifier
) {
    val repository = koinInject<TransmissionHistoryRepository>()
    val transmissions by repository.recentTransmissions.collectAsState()
    val cfg = LocalConfiguration.current
    val screenWidth = cfg.screenWidthDp.dp
    val screenHeight = cfg.screenHeightDp.dp
    val scale = (screenWidth.coerceAtMost(screenHeight) / 400.dp).coerceIn(0.8f, 1.2f)
    val panelShape = RoundedCornerShape((18 * scale).dp)
    val chartHeight = (screenHeight * 0.12f).coerceIn(76.dp, 126.dp)
    val activeAccent = when {
        state.isRecording -> Color(0xFFFF1744)
        state.isRemoteSpeaking -> Color(0xFF22D3EE)
        canTalk -> MaterialTheme.colorScheme.primary
        else -> Color(0xFF64748B)
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = (14 * scale).dp),
        shape = panelShape,
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.40f),
        tonalElevation = 4.dp,
        shadowElevation = 4.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            activeAccent.copy(alpha = 0.055f),
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.12f),
                            Color.Transparent
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    color = activeAccent.copy(alpha = 0.28f),
                    shape = panelShape
                )
                .padding(horizontal = (12 * scale).dp, vertical = (10 * scale).dp)
        ) {
            Text(
                text = stringResource(R.string.ptt_status_panel_title),
                fontSize = (12 * scale).sp,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(chartHeight + 18.dp)
                    .padding(top = (8 * scale).dp),
                contentAlignment = Alignment.Center
            ) {
                TransmissionHistoryTimeline(
                    transmissions = transmissions,
                    modifier = Modifier.fillMaxSize()
                )
                if (transmissions.isEmpty()) {
                    Text(
                        text = stringResource(R.string.ptt_no_recent_transmissions),
                        fontSize = (11 * scale).sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
private fun TransmissionHistoryTimeline(
    transmissions: List<TransmissionHistoryItem>,
    modifier: Modifier = Modifier
) {
    val latestId = transmissions.lastOrNull()?.id
    val slideProgress = remember { Animatable(0f) }
    var previousLatestId by remember { mutableStateOf<Long?>(null) }

    LaunchedEffect(latestId) {
        if (latestId != null && previousLatestId != null && latestId != previousLatestId) {
            slideProgress.snapTo(1f)
            slideProgress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
            )
        } else {
            slideProgress.snapTo(0f)
        }
        previousLatestId = latestId
    }

    Canvas(modifier = modifier) {
        val axisTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0xFF94A3B8).copy(alpha = 0.78f).toArgb()
            textAlign = Paint.Align.CENTER
            textSize = 9.sp.toPx()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val leftLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color(0xFF94A3B8).copy(alpha = 0.56f).toArgb()
            textAlign = Paint.Align.RIGHT
            textSize = 8.sp.toPx()
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
        }
        val axisLeft = 30.dp.toPx()
        val axisRight = size.width - 8.dp.toPx()
        val plotTop = 8.dp.toPx()
        val labelArea = 18.dp.toPx()
        val baselineY = size.height - labelArea
        val plotHeight = (baselineY - plotTop).coerceAtLeast(1f)
        val plotWidth = (axisRight - axisLeft).coerceAtLeast(1f)
        val gridColor = Color.White.copy(alpha = 0.05f)
        val axisColor = Color(0xFF94A3B8).copy(alpha = 0.22f)

        repeat(3) { index ->
            val fraction = (index + 1) / 4f
            val y = baselineY - plotHeight * fraction
            drawLine(
                color = gridColor,
                start = Offset(axisLeft, y),
                end = Offset(axisRight, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 7.dp.toPx()))
            )
            drawContext.canvas.nativeCanvas.drawText(
                "${(fraction * 100).toInt()}%",
                axisLeft - 7.dp.toPx(),
                y + 3.dp.toPx(),
                leftLabelPaint
            )
        }

        drawLine(
            color = axisColor.copy(alpha = 0.48f),
            start = Offset(axisLeft, plotTop),
            end = Offset(axisLeft, baselineY),
            strokeWidth = 1.dp.toPx()
        )
        drawLine(
            color = axisColor,
            start = Offset(axisLeft, baselineY),
            end = Offset(axisRight, baselineY),
            strokeWidth = 1.2.dp.toPx(),
            cap = StrokeCap.Round
        )

        listOf("-15m", "-10m", "-5m", "Now").forEachIndexed { index, label ->
            val x = axisLeft + (plotWidth * index / 3f)
            drawContext.canvas.nativeCanvas.drawText(
                label,
                x,
                size.height - 4.dp.toPx(),
                axisTextPaint
            )
        }

        if (transmissions.isEmpty()) {
            drawLine(
                color = Color(0xFF94A3B8).copy(alpha = 0.32f),
                start = Offset(axisLeft, baselineY - plotHeight * 0.48f),
                end = Offset(axisRight, baselineY - plotHeight * 0.48f),
                strokeWidth = 1.4.dp.toPx(),
                cap = StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(
                    intervals = floatArrayOf(10.dp.toPx(), 8.dp.toPx()),
                    phase = 0f
                )
            )
            return@Canvas
        }

        val visibleItems = transmissions.takeLast(MAX_TIMELINE_ITEMS)
        val maxDuration = visibleItems.maxOf { it.durationSeconds }.coerceAtLeast(1)
        val slotWidth = plotWidth / MAX_TIMELINE_ITEMS
        val barGap = 5.dp.toPx()
        val barWidth = (slotWidth - barGap).coerceIn(5.dp.toPx(), 10.dp.toPx())
        val firstSlot = MAX_TIMELINE_ITEMS - visibleItems.size
        val slideOffset = slideProgress.value * slotWidth

        clipRect(left = axisLeft, top = plotTop, right = axisRight, bottom = baselineY) {
            visibleItems.forEachIndexed { index, item ->
                val slot = firstSlot + index
                val x = axisLeft + slotWidth * slot + (slotWidth - barWidth) / 2f + slideOffset
                val normalized = item.durationSeconds.toFloat() / maxDuration.toFloat()
                val targetHeight = (plotHeight * normalized).coerceIn(8.dp.toPx(), plotHeight)
                val introScale = if (item.id == latestId) {
                    (1f - slideProgress.value).coerceIn(0f, 1f)
                } else {
                    1f
                }
                val barHeight = targetHeight * introScale
                val top = baselineY - barHeight
                val color = item.sessionType.chartColor()
                val radius = barWidth / 2f

                drawRoundRect(
                    color = color.copy(alpha = 0.20f),
                    topLeft = Offset(x - 2.dp.toPx(), top - 1.dp.toPx()),
                    size = Size(barWidth + 4.dp.toPx(), barHeight + 2.dp.toPx()),
                    cornerRadius = CornerRadius(radius + 2.dp.toPx(), radius + 2.dp.toPx())
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            color.copy(alpha = 0.96f),
                            color.copy(alpha = 0.62f)
                        ),
                        startY = top,
                        endY = baselineY
                    ),
                    topLeft = Offset(x, top),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(radius, radius)
                )
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.16f),
                    topLeft = Offset(x + barWidth * 0.28f, top + 3.dp.toPx()),
                    size = Size(barWidth * 0.18f, (barHeight * 0.42f).coerceAtLeast(1.dp.toPx())),
                    cornerRadius = CornerRadius(radius, radius)
                )
            }
        }
    }
}

private fun TransmissionSessionType.chartColor(): Color {
    return when (this) {
        TransmissionSessionType.Outgoing -> Color(0xFF22D3EE)
        TransmissionSessionType.Incoming -> Color(0xFF60A5FA)
        TransmissionSessionType.Failed -> Color(0xFFFF1744)
    }
}

private const val MAX_TIMELINE_ITEMS = 18
