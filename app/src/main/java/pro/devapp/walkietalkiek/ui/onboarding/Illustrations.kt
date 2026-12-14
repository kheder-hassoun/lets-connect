package pro.devapp.walkietalkiek.ui.onboarding

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import pro.devapp.walkietalkiek.core.theme.extra
import kotlin.math.PI
import kotlin.math.sin

/** What the link between the two phones is doing in a scene. */
enum class LinkScene {
    /** Signals flow between the phones (welcome). */
    OPEN,

    /** Nothing connected yet: a dashed, waiting line. */
    IDLE,

    /** Looking for each other. */
    CONNECTING,

    /** Connected and protected: a solid green line with a lock. */
    SECURE
}

/** A repeating 0..1 phase. [periodMs] is one full cycle. */
@Composable
private fun rememberPhase(periodMs: Int, label: String): Float {
    val transition = rememberInfiniteTransition(label = label)
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(periodMs, easing = LinearEasing), RepeatMode.Restart),
        label = label
    )
    return phase
}

private fun DrawScope.phone(topLeft: Offset, size: Size, body: Color, screen: Color, rim: Color) {
    val radius = CornerRadius(size.width * 0.18f)
    drawRoundRect(body, topLeft, size, radius)
    drawRoundRect(rim, topLeft, size, radius, style = Stroke(2.dp.toPx()))
    val inset = size.width * 0.08f
    drawRoundRect(
        screen,
        Offset(topLeft.x + inset, topLeft.y + inset * 2.2f),
        Size(size.width - inset * 2, size.height - inset * 3.6f),
        CornerRadius(size.width * 0.1f)
    )
    // Speaker slot.
    drawRoundRect(
        rim.copy(alpha = 0.6f),
        Offset(topLeft.x + size.width * 0.36f, topLeft.y + inset * 0.7f),
        Size(size.width * 0.28f, inset * 0.6f),
        CornerRadius(inset)
    )
}

/**
 * Two phones with a link between them. Dots travel along the link in both directions, the phones
 * send out small waves, and when [scene] is [LinkScene.SECURE] the line turns solid green and a lock
 * appears in the middle with a soft pulse.
 */
@Composable
fun PhonesScene(scene: LinkScene, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val success = MaterialTheme.extra.success
    val phase = rememberPhase(2600, "phones")
    val accent = if (scene == LinkScene.SECURE) success else scheme.primary
    val body = scheme.surfaceContainerHigh
    val screen = scheme.surface
    val rim = scheme.primary.copy(alpha = 0.7f)

    Canvas(modifier.fillMaxWidth().aspectRatio(1.7f)) {
        val phoneW = size.height * 0.46f
        val phoneH = size.height * 0.84f
        val top = (size.height - phoneH) / 2f
        val leftX = size.width * 0.06f
        val rightX = size.width - leftX - phoneW
        val midY = size.height / 2f
        val lineStart = Offset(leftX + phoneW + 6.dp.toPx(), midY)
        val lineEnd = Offset(rightX - 6.dp.toPx(), midY)
        val lineLen = lineEnd.x - lineStart.x

        // The link.
        when (scene) {
            LinkScene.IDLE -> drawLine(
                scheme.outline.copy(alpha = 0.6f), lineStart, lineEnd, 3.dp.toPx(), StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 10.dp.toPx()), 0f)
            )
            LinkScene.CONNECTING, LinkScene.OPEN -> drawLine(
                accent.copy(alpha = 0.5f), lineStart, lineEnd, 3.dp.toPx(), StrokeCap.Round,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 10.dp.toPx()), -phase * 20.dp.toPx())
            )
            LinkScene.SECURE -> {
                drawLine(accent.copy(alpha = 0.25f), lineStart, lineEnd, 12.dp.toPx(), StrokeCap.Round)
                drawLine(accent, lineStart, lineEnd, 4.dp.toPx(), StrokeCap.Round)
            }
        }

        // Dots travelling both ways (a little above and below the line).
        if (scene != LinkScene.IDLE) {
            val dots = 3
            for (i in 0 until dots) {
                val t = (phase + i / dots.toFloat()) % 1f
                val fade = sin(t * PI.toFloat())
                drawCircle(accent.copy(alpha = fade), 4.dp.toPx(), Offset(lineStart.x + lineLen * t, midY - 14.dp.toPx()))
                drawCircle(accent.copy(alpha = fade), 4.dp.toPx(), Offset(lineEnd.x - lineLen * t, midY + 14.dp.toPx()))
            }
        }

        // Phones, then the waves they send out.
        phone(Offset(leftX, top), Size(phoneW, phoneH), body, screen, rim)
        phone(Offset(rightX, top), Size(phoneW, phoneH), body, screen, rim)
        if (scene != LinkScene.IDLE) {
            for (i in 0 until 3) {
                val t = (phase + i / 3f) % 1f
                val r = phoneW * (0.35f + 0.55f * t)
                val a = (1f - t) * 0.7f
                for (side in 0..1) {
                    val cx = if (side == 0) leftX + phoneW * 0.5f else rightX + phoneW * 0.5f
                    drawCircle(accent.copy(alpha = a * 0.5f), r, Offset(cx, midY), style = Stroke(2.dp.toPx()))
                }
            }
        }
        // Small "voice" bars on each screen.
        for (side in 0..1) {
            val cx = (if (side == 0) leftX else rightX) + phoneW / 2f
            for (b in -2..2) {
                val h = phoneH * 0.07f * (1.5f + sin((phase * 2f * PI.toFloat()) + b * 0.9f + side * 1.5f))
                drawRoundRect(
                    accent.copy(alpha = if (scene == LinkScene.IDLE) 0.3f else 0.9f),
                    Offset(cx + b * phoneW * 0.14f - 2.dp.toPx(), midY - h / 2f),
                    Size(4.dp.toPx(), h.coerceAtLeast(4.dp.toPx())),
                    CornerRadius(2.dp.toPx())
                )
            }
        }

        // The lock.
        if (scene == LinkScene.SECURE) {
            val c = Offset(size.width / 2f, midY)
            val pulse = 1f + 0.12f * sin(phase * 2f * PI.toFloat())
            drawCircle(accent.copy(alpha = 0.18f), 30.dp.toPx() * pulse, c)
            drawCircle(scheme.background, 22.dp.toPx(), c)
            drawCircle(accent, 22.dp.toPx(), c, style = Stroke(2.dp.toPx()))
            val bodyW = 18.dp.toPx()
            val bodyH = 14.dp.toPx()
            val bodyTop = c.y - 2.dp.toPx()
            val shackle = Path().apply {
                moveTo(c.x - 5.dp.toPx(), bodyTop)
                lineTo(c.x - 5.dp.toPx(), bodyTop - 5.dp.toPx())
                arcTo(
                    androidx.compose.ui.geometry.Rect(c.x - 5.dp.toPx(), bodyTop - 10.dp.toPx(), c.x + 5.dp.toPx(), bodyTop),
                    180f, 180f, false
                )
                lineTo(c.x + 5.dp.toPx(), bodyTop)
            }
            drawPath(shackle, accent, style = Stroke(2.5f.dp.toPx(), cap = StrokeCap.Round))
            drawRoundRect(accent, Offset(c.x - bodyW / 2f, bodyTop), Size(bodyW, bodyH), CornerRadius(3.dp.toPx()))
            drawCircle(scheme.background, 2.dp.toPx(), Offset(c.x, bodyTop + bodyH / 2f))
        }
    }
}

/** A QR code on one phone, the other phone scanning it: a sweeping line, a beam and a tick. */
@Composable
fun ScanScene(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val success = MaterialTheme.extra.success
    val phase = rememberPhase(3200, "scan")
    val body = scheme.surfaceContainerHigh

    Canvas(modifier.fillMaxWidth().aspectRatio(1.7f)) {
        val phoneW = size.height * 0.46f
        val phoneH = size.height * 0.84f
        val top = (size.height - phoneH) / 2f
        val leftX = size.width * 0.06f
        val rightX = size.width - leftX - phoneW
        phone(Offset(leftX, top), Size(phoneW, phoneH), body, scheme.surface, scheme.primary.copy(alpha = 0.7f))
        phone(Offset(rightX, top), Size(phoneW, phoneH), body, scheme.surface, scheme.primary.copy(alpha = 0.7f))

        // The QR on the left phone.
        val cells = 11
        val qrSize = phoneW * 0.72f
        val qrLeft = leftX + (phoneW - qrSize) / 2f
        val qrTop = top + phoneH * 0.28f
        val cell = qrSize / cells
        fun finder(cx: Int, cy: Int) {
            drawRect(scheme.onSurface, Offset(qrLeft + cx * cell, qrTop + cy * cell), Size(cell * 3, cell * 3), style = Stroke(cell * 0.7f))
            drawRect(scheme.onSurface, Offset(qrLeft + (cx + 1) * cell, qrTop + (cy + 1) * cell), Size(cell, cell))
        }
        finder(0, 0); finder(cells - 3, 0); finder(0, cells - 3)
        for (i in 0 until cells) for (j in 0 until cells) {
            val inFinder = (i < 3 && j < 3) || (i >= cells - 3 && j < 3) || (i < 3 && j >= cells - 3)
            if (!inFinder && (i * 7 + j * 13 + i * j) % 3 == 0) {
                drawRect(scheme.onSurface, Offset(qrLeft + i * cell, qrTop + j * cell), Size(cell * 0.85f, cell * 0.85f))
            }
        }

        // The scanning phone: viewfinder corners and a beam to the QR.
        val scanning = phase < 0.75f
        val vfSize = phoneW * 0.62f
        val vfLeft = rightX + (phoneW - vfSize) / 2f
        val vfTop = top + phoneH * 0.32f
        val corner = vfSize * 0.28f
        val vfColor = if (scanning) scheme.primary else success
        val s = Stroke(3.dp.toPx(), cap = StrokeCap.Round)
        for ((x, y, dx, dy) in listOf(
            listOf(vfLeft, vfTop, 1f, 1f), listOf(vfLeft + vfSize, vfTop, -1f, 1f),
            listOf(vfLeft, vfTop + vfSize, 1f, -1f), listOf(vfLeft + vfSize, vfTop + vfSize, -1f, -1f)
        )) {
            drawLine(vfColor, Offset(x, y), Offset(x + dx * corner, y), s.width, StrokeCap.Round)
            drawLine(vfColor, Offset(x, y), Offset(x, y + dy * corner), s.width, StrokeCap.Round)
        }
        if (scanning) {
            val t = phase / 0.75f
            val sweep = (if (t < 0.5f) t * 2f else (1f - t) * 2f)
            val y = qrTop + qrSize * sweep
            // Beam from the camera to the QR.
            val beam = Path().apply {
                moveTo(rightX, top + phoneH * 0.5f)
                lineTo(qrLeft + qrSize, y - 3.dp.toPx())
                lineTo(qrLeft + qrSize, y + 3.dp.toPx())
                close()
            }
            drawPath(beam, scheme.primary.copy(alpha = 0.18f))
            drawLine(scheme.primary, Offset(qrLeft - 4.dp.toPx(), y), Offset(qrLeft + qrSize + 4.dp.toPx(), y), 3.dp.toPx(), StrokeCap.Round)
            // Matching sweep inside the viewfinder.
            val vy = vfTop + vfSize * sweep
            drawLine(scheme.primary, Offset(vfLeft, vy), Offset(vfLeft + vfSize, vy), 2.dp.toPx(), StrokeCap.Round)
        } else {
            // Success: a tick pops in between the phones.
            val t = ((phase - 0.75f) / 0.25f).coerceIn(0f, 1f)
            val pop = if (t < 0.3f) t / 0.3f else 1f
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(success.copy(alpha = 0.2f * pop), 34.dp.toPx() * pop, c)
            drawCircle(success, 24.dp.toPx() * pop, c)
            val tick = Path().apply {
                moveTo(c.x - 10.dp.toPx() * pop, c.y)
                lineTo(c.x - 2.dp.toPx() * pop, c.y + 8.dp.toPx() * pop)
                lineTo(c.x + 11.dp.toPx() * pop, c.y - 8.dp.toPx() * pop)
            }
            drawPath(tick, Color.White, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round))
        }
    }
}

/** A microphone and a bell inside pulsing rings: the two permissions. */
@Composable
fun PermissionScene(modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val phase = rememberPhase(2400, "permission")
    val bob = sin(phase * 2f * PI.toFloat())
    Box(modifier.fillMaxWidth().aspectRatio(1.7f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxWidth().aspectRatio(1.7f)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            for (i in 0 until 3) {
                val t = (phase + i / 3f) % 1f
                drawCircle(
                    scheme.primary.copy(alpha = (1f - t) * 0.5f),
                    radius = (34.dp.toPx() + t * 56.dp.toPx()),
                    center = c,
                    style = Stroke(2.dp.toPx())
                )
            }
            drawCircle(scheme.primary.copy(alpha = 0.18f), 46.dp.toPx(), c)
        }
        Icon(Icons.Rounded.Mic, null, tint = scheme.primary, modifier = Modifier.size(52.dp))
        Icon(
            Icons.Rounded.NotificationsActive,
            null,
            tint = scheme.primary,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = 92.dp, y = (-36).dp + (bob * 4).dp)
                .size(30.dp)
        )
    }
}
