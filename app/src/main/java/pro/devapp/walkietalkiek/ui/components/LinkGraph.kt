package pro.devapp.walkietalkiek.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pro.devapp.walkietalkiek.core.theme.extra
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** What the graph is currently telling the user, without words. */
enum class GraphMode { OFF, CONNECTING, RECONNECTING, CONNECTED, TALKING, LISTENING, FAILED }

/**
 * One animated picture instead of status text:
 *
 *  - connected      a live latency curve; its color is the connection quality (green/amber/red)
 *  - you talk       red voice bars moving outward
 *  - they talk      blue voice bars moving inward
 *  - connecting     an amber pulse travelling along the line
 *  - reconnecting   a broken red line that blinks
 *  - failed         a flat red line
 *  - off            a flat dotted grey line
 *
 * Symmetric by design, so it needs no mirroring for right-to-left layouts.
 */
@Composable
fun LinkGraph(
    mode: GraphMode,
    latencyMs: List<Long?>,
    description: String,
    modifier: Modifier = Modifier
) {
    val extra = MaterialTheme.extra
    val scheme = MaterialTheme.colorScheme
    val target = when (mode) {
        GraphMode.OFF -> scheme.outline
        GraphMode.CONNECTING -> extra.warning
        GraphMode.RECONNECTING, GraphMode.FAILED -> scheme.error
        GraphMode.TALKING -> extra.talking
        GraphMode.LISTENING -> extra.listening
        // Calm brand violet while idle; link quality is the signal bars' job, not this line's.
        GraphMode.CONNECTED -> scheme.primary
    }
    val color by animateColorAsState(target, tween(450), label = "graphColor")
    val transition = rememberInfiniteTransition(label = "graph")
    val phase by transition.animateFloat(0f, 1f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "graphPhase")
    val blink by transition.animateFloat(0.25f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing), androidx.compose.animation.core.RepeatMode.Reverse), label = "graphBlink")

    Surface(
        modifier = modifier.semantics { contentDescription = description },
        shape = MaterialTheme.shapes.large,
        color = scheme.surfaceContainerLow,
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f))
    ) {
        Canvas(Modifier.fillMaxSize()) {
            // Faint glow so the color reads even when the line is thin.
            drawRect(Brush.verticalGradient(listOf(color.copy(alpha = 0.10f), Color.Transparent)))
            when (mode) {
                GraphMode.OFF -> flatLine(scheme.outline.copy(alpha = 0.7f), dotted = true)
                GraphMode.FAILED -> flatLine(color, dotted = false)
                GraphMode.RECONNECTING -> brokenLine(color.copy(alpha = blink))
                GraphMode.CONNECTING -> travellingPulse(color, phase)
                GraphMode.TALKING -> voiceBars(color, phase, outward = true)
                GraphMode.LISTENING -> voiceBars(color, phase, outward = false)
                GraphMode.CONNECTED -> idleWaves(color, phase)
            }
        }
    }
}

private fun DrawScope.flatLine(color: Color, dotted: Boolean) {
    val y = size.height / 2f
    drawLine(
        color = color,
        start = Offset(size.width * 0.06f, y),
        end = Offset(size.width * 0.94f, y),
        strokeWidth = 3.dp.toPx(),
        cap = StrokeCap.Round,
        pathEffect = if (dotted) PathEffect.dashPathEffect(floatArrayOf(1f, 14.dp.toPx())) else null
    )
}

private fun DrawScope.brokenLine(color: Color) {
    val y = size.height / 2f
    drawLine(
        color = color,
        start = Offset(size.width * 0.06f, y),
        end = Offset(size.width * 0.94f, y),
        strokeWidth = 3.dp.toPx(),
        cap = StrokeCap.Round,
        pathEffect = PathEffect.dashPathEffect(floatArrayOf(14.dp.toPx(), 12.dp.toPx()))
    )
}

private fun DrawScope.travellingPulse(color: Color, phase: Float) {
    val mid = size.height / 2f
    val w = size.width
    val center = w * (0.05f + 0.9f * phase)
    val sigma = w * 0.07f
    val amp = size.height * 0.34f
    val path = Path()
    var x = w * 0.05f
    var first = true
    while (x <= w * 0.95f) {
        val bump = exp(-((x - center) * (x - center)) / (2f * sigma * sigma))
        val y = mid - amp * bump * sin((x - center) / sigma * 1.6f)
        if (first) path.moveTo(x, y) else path.lineTo(x, y)
        first = false
        x += 3f
    }
    drawPath(path, color.copy(alpha = 0.35f), style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(
        path,
        Brush.horizontalGradient(listOf(Color.Transparent, color, Color.Transparent), startX = center - sigma * 3, endX = center + sigma * 3),
        style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

private fun DrawScope.voiceBars(color: Color, phase: Float, outward: Boolean) {
    val bars = 29
    val gap = size.width / (bars + 1)
    val barWidth = gap * 0.52f
    val mid = size.height / 2f
    val maxHalf = size.height * 0.40f
    val t = if (outward) phase else -phase
    for (i in 0 until bars) {
        val norm = (i - (bars - 1) / 2f) / ((bars - 1) / 2f) // -1..1 from the centre
        val envelope = exp(-norm * norm * 1.6f)
        // Two travelling sines give an irregular, speech-like rhythm.
        val wave = 0.55f * sin(2f * PI.toFloat() * (t * 2f + abs(norm) * 0.9f)) +
            0.45f * sin(2f * PI.toFloat() * (t * 3f + i * 0.21f))
        val half = (0.14f + 0.86f * abs(wave)) * envelope * maxHalf + 2.dp.toPx()
        val x = gap * (i + 1)
        drawRoundRect(
            color = color.copy(alpha = 0.55f + 0.45f * envelope),
            topLeft = Offset(x - barWidth / 2f, mid - half),
            size = Size(barWidth, half * 2f),
            cornerRadius = CornerRadius(barWidth / 2f)
        )
    }
}

private fun DrawScope.latencyCurve(color: Color, samples: List<Long?>, phase: Float) {
    val padX = size.width * 0.05f
    val padY = size.height * 0.2f
    val w = size.width - padX * 2f
    val h = size.height - padY * 2f
    // Guide lines.
    repeat(3) { i ->
        val y = padY + h * i / 2f
        drawLine(color.copy(alpha = 0.10f), Offset(padX, y), Offset(size.width - padX, y), 1.dp.toPx())
    }
    if (samples.size < 2) {
        flatLine(color, dotted = false)
        return
    }
    val maxMs = 300f
    fun xAt(i: Int) = padX + w * i / (MAX_SAMPLES - 1).toFloat() + w * (MAX_SAMPLES - samples.size) / (MAX_SAMPLES - 1).toFloat()
    // Lower latency draws higher: a healthy link is a line near the top, a bad one sinks.
    fun yAt(ms: Long?) = padY + h * (((ms ?: maxMs.toLong()).toFloat().coerceIn(0f, maxMs)) / maxMs) * 0.9f

    val points = samples.mapIndexed { i, v -> Offset(xAt(i), yAt(v)) }
    val line = Path().apply {
        moveTo(points.first().x, points.first().y)
        for (i in 1 until points.size) {
            val prev = points[i - 1]
            val cur = points[i]
            val midX = (prev.x + cur.x) / 2f
            cubicTo(midX, prev.y, midX, cur.y, cur.x, cur.y)
        }
    }
    val fill = Path().apply {
        addPath(line)
        lineTo(points.last().x, size.height - padY * 0.4f)
        lineTo(points.first().x, size.height - padY * 0.4f)
        close()
    }
    drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.28f), Color.Transparent)))
    drawPath(
        line,
        Brush.horizontalGradient(listOf(color.copy(alpha = 0.25f), color), startX = points.first().x, endX = points.last().x),
        style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    // The "now" dot, breathing.
    val head = points.last()
    val pulse = 0.5f + 0.5f * sin(2f * PI.toFloat() * phase)
    drawCircle(color.copy(alpha = 0.18f + 0.12f * pulse), (9f + 5f * pulse).dp.toPx(), head)
    drawCircle(color, 4.5.dp.toPx(), head)
    drawCircle(Color.White.copy(alpha = 0.9f), 1.8.dp.toPx(), head)
}

/** How many one-second samples the latency curve shows. */
const val MAX_SAMPLES = 36


/** Idle but connected: three soft violet waves drifting at different speeds, fading out at the edges. */
private fun DrawScope.idleWaves(color: Color, phase: Float) {
    val w = size.width
    val mid = size.height / 2f
    val twoPi = 2f * PI.toFloat()
    // (cycles across the width, drift speed in whole cycles per loop, amplitude, alpha, stroke)
    data class Layer(val cycles: Float, val drift: Int, val amp: Float, val alpha: Float, val stroke: Float)
    val layers = listOf(
        Layer(1.5f, 1, 0.26f, 0.35f, 2.dp.toPx()),
        Layer(2.2f, -1, 0.20f, 0.55f, 2.5.dp.toPx()),
        Layer(1.0f, 2, 0.32f, 1.00f, 3.5.dp.toPx())
    )
    val fade = Brush.horizontalGradient(
        0f to Color.Transparent, 0.18f to color, 0.82f to color, 1f to Color.Transparent
    )
    layers.forEachIndexed { index, layer ->
        val path = Path()
        var x = 0f
        var first = true
        while (x <= w) {
            val t = x / w
            // The envelope keeps both ends calm, so the waves seem to come from nowhere and go nowhere.
            val envelope = sin(PI.toFloat() * t)
            val y = mid + size.height * layer.amp * envelope * sin(twoPi * (t * layer.cycles - phase * layer.drift))
            if (first) path.moveTo(x, y) else path.lineTo(x, y)
            first = false
            x += 3f
        }
        if (index == layers.lastIndex) {
            // Soft glow under the main wave.
            drawPath(path, color.copy(alpha = 0.16f), style = Stroke(10.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
        drawPath(path, fade, alpha = layer.alpha, style = Stroke(layer.stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
