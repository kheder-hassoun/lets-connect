package pro.devapp.walkietalkiek.ui.talk

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pro.devapp.walkietalkiek.core.theme.extra

enum class PttVisual { IDLE, REQUESTING, TALKING, LISTENING, DISABLED }

/**
 * The hold-to-talk control.
 *
 * Press = [onPress]; lift or cancel = [onRelease], which is guaranteed to run even when the
 * gesture is interrupted. While the other device is talking, or when there is no link, a press
 * cannot start a transmission: [onBlockedPress] runs instead.
 *
 * Whenever [rejectTick] increases, the button shakes sideways and flashes red: "no, someone
 * else has the floor". [talkProgress] (0..1) drives the remaining-time ring while talking.
 * The button is circular and symmetric, so it needs no RTL handling.
 */
@Composable
fun PttButton(
    visual: PttVisual,
    talkProgress: Float,
    description: String,
    size: Dp,
    rejectTick: Int,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    onBlockedPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extra
    val idle = pttAccent()
    val highlight = pttHighlight()
    val face by animateColorAsState(
        when (visual) {
            PttVisual.IDLE, PttVisual.REQUESTING -> idle
            PttVisual.TALKING -> extra.talking
            PttVisual.LISTENING -> extra.listening
            PttVisual.DISABLED -> scheme.surfaceContainerHigh
        },
        tween(280),
        label = "pttFace"
    )
    val pressedScale by animateFloatAsState(
        if (visual == PttVisual.TALKING || visual == PttVisual.REQUESTING) 0.95f else 1f,
        androidx.compose.animation.core.spring(0.55f, 380f),
        label = "pttScale"
    )

    // Rejection: shake + red flash.
    val shake = remember { Animatable(0f) }
    val flash = remember { Animatable(0f) }
    LaunchedEffect(rejectTick) {
        if (rejectTick == 0) return@LaunchedEffect
        flash.snapTo(1f)
        flash.animateTo(0f, tween(650))
    }
    LaunchedEffect(rejectTick) {
        if (rejectTick == 0) return@LaunchedEffect
        for (target in listOf(-1f, 0.9f, -0.7f, 0.5f, -0.3f, 0.15f, 0f)) {
            shake.animateTo(target, tween(48, easing = LinearEasing))
        }
    }

    val infinite = rememberInfiniteTransition(label = "ptt")
    val wave by infinite.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "wave")
    val spin by infinite.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "spin")
    val breathe by infinite.animateFloat(0.9f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "breathe")

    val currentVisual by rememberUpdatedState(visual)
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnRelease by rememberUpdatedState(onRelease)
    val currentOnBlocked by rememberUpdatedState(onBlockedPress)

    val rejectColor = scheme.error
    val faceColor = lerp(face, rejectColor, flash.value * 0.8f)

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { translationX = shake.value * size.toPx() * 0.045f }
            .semantics {
                role = Role.Button
                contentDescription = description
            },
        contentAlignment = Alignment.Center
    ) {
        // Halo: expanding rings while listening, a steady glow when talking or ready.
        Canvas(Modifier.fillMaxSize()) {
            val radius = this.size.minDimension / 2f
            when (visual) {
                PttVisual.LISTENING -> repeat(3) { i ->
                    val t = (wave + i / 3f) % 1f
                    drawCircle(extra.listening.copy(alpha = (1f - t) * 0.28f), radius * (0.74f + 0.26f * t))
                }
                PttVisual.TALKING -> drawCircle(extra.talking.copy(alpha = 0.16f), radius * breathe)
                PttVisual.IDLE -> drawCircle(
                    Brush.radialGradient(listOf(idle.copy(alpha = 0.34f), idle.copy(alpha = 0.10f), Color.Transparent), radius = radius),
                    radius
                )
                else -> Unit
            }
            if (flash.value > 0f) {
                drawCircle(rejectColor.copy(alpha = 0.30f * flash.value), radius * (0.82f + 0.18f * (1f - flash.value)))
            }
        }
        // Remaining talk time, or a spinner while waiting for the grant.
        Canvas(Modifier.fillMaxSize().padding(size * 0.07f)) {
            val stroke = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round)
            when (visual) {
                PttVisual.TALKING -> {
                    drawArc(extra.talking.copy(alpha = 0.22f), 0f, 360f, false, style = stroke)
                    drawArc(extra.talking, -90f, 360f * (1f - talkProgress), false, style = stroke)
                }
                PttVisual.REQUESTING -> drawArc(idle, spin, 70f, false, style = stroke)
                else -> Unit
            }
        }
        // The button face.
        Box(
            modifier = Modifier
                .size(size * 0.72f)
                .scale(pressedScale)
                .clip(CircleShape)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        val v = currentVisual
                        if (v == PttVisual.LISTENING || v == PttVisual.DISABLED) {
                            // The other device has the floor, or there is no link: refuse, loudly.
                            currentOnBlocked()
                            waitForUpOrCancellation()
                            return@awaitEachGesture
                        }
                        currentOnPress()
                        try {
                            waitForUpOrCancellation()
                        } finally {
                            currentOnRelease()
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val r = this.size.minDimension / 2f
                // Glossy orb: lighter at the top-left, deeper at the bottom-right.
                drawCircle(
                    Brush.linearGradient(
                        listOf(lerp(faceColor, Color.White, 0.30f), faceColor, lerp(faceColor, Color.Black, 0.25f)),
                        start = Offset(this.size.width * 0.2f, 0f),
                        end = Offset(this.size.width * 0.8f, this.size.height)
                    )
                )
                // Lavender rim light on the upper edge.
                drawCircle(
                    Brush.verticalGradient(
                        listOf(highlight.copy(alpha = if (visual == PttVisual.DISABLED) 0.15f else 0.85f), Color.Transparent),
                        endY = this.size.height * 0.6f
                    ),
                    radius = r - 1.5.dp.toPx(),
                    style = Stroke(3.dp.toPx())
                )
                // Soft reflection.
                drawOval(
                    Brush.verticalGradient(listOf(Color.White.copy(alpha = if (visual == PttVisual.DISABLED) 0f else 0.22f), Color.Transparent), endY = this.size.height * 0.4f),
                    topLeft = Offset(this.size.width * 0.18f, this.size.height * 0.06f),
                    size = androidx.compose.ui.geometry.Size(this.size.width * 0.64f, this.size.height * 0.36f)
                )
            }
            Icon(
                imageVector = when (visual) {
                    PttVisual.LISTENING -> Icons.AutoMirrored.Rounded.VolumeUp
                    PttVisual.DISABLED -> Icons.Rounded.MicOff
                    PttVisual.REQUESTING -> Icons.Rounded.HourglassTop
                    else -> Icons.Rounded.Mic
                },
                contentDescription = null,
                tint = if (visual == PttVisual.DISABLED) scheme.onSurfaceVariant else Color.White,
                modifier = Modifier.size(size * 0.22f)
            )
        }
    }
}

/** Electric violet, the main accent; shared with the bottom bar so they read as one control. */
@Composable
fun pttAccent(): Color = MaterialTheme.colorScheme.primary

/** Pale lavender used for rim lights and the lighter end of gradients. */
@Composable
fun pttHighlight(): Color = Color(0xFFC084FC)
