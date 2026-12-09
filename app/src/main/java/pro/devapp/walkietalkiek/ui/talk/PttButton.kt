package pro.devapp.walkietalkiek.ui.talk

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import pro.devapp.walkietalkiek.core.theme.extra

enum class PttVisual { IDLE, REQUESTING, TALKING, LISTENING, DISABLED }

/**
 * The hold-to-talk control. Press = [onPress]; lift or cancel = [onRelease], which is
 * guaranteed to run even when the gesture is interrupted. [talkProgress] (0..1) drives the
 * remaining-time ring while talking. The button is circular and symmetric, so it needs no
 * RTL handling.
 */
@Composable
fun PttButton(
    visual: PttVisual,
    talkProgress: Float,
    description: String,
    size: Dp,
    onPress: () -> Unit,
    onRelease: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.extra
    val colorA by animateColorAsState(
        when (visual) {
            PttVisual.IDLE, PttVisual.REQUESTING -> extra.brandStart
            PttVisual.TALKING -> extra.talking
            PttVisual.LISTENING -> extra.listening
            PttVisual.DISABLED -> scheme.surfaceContainerHigh
        },
        label = "pttColorA"
    )
    val colorB by animateColorAsState(
        when (visual) {
            PttVisual.IDLE, PttVisual.REQUESTING -> extra.brandEnd
            PttVisual.TALKING -> extra.talking.copy(alpha = 0.8f)
            PttVisual.LISTENING -> extra.listening.copy(alpha = 0.8f)
            PttVisual.DISABLED -> scheme.surfaceContainer
        },
        label = "pttColorB"
    )
    val ring = if (visual == PttVisual.DISABLED) scheme.outlineVariant else colorA
    val pressedScale by animateFloatAsState(
        if (visual == PttVisual.TALKING || visual == PttVisual.REQUESTING) 0.94f else 1f,
        label = "pttScale"
    )
    val infinite = rememberInfiniteTransition(label = "ptt")
    val wave by infinite.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing)), label = "wave")
    val spin by infinite.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "spin")
    val breathe by infinite.animateFloat(0.9f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "breathe")

    val enabled = visual != PttVisual.DISABLED && visual != PttVisual.LISTENING
    val haptics = LocalHapticFeedback.current
    val currentOnPress by rememberUpdatedState(onPress)
    val currentOnRelease by rememberUpdatedState(onRelease)

    Box(
        modifier = modifier
            .size(size)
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
                PttVisual.IDLE -> drawCircle(ring.copy(alpha = 0.10f), radius)
                else -> Unit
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
                PttVisual.REQUESTING -> drawArc(extra.brandStart, spin, 70f, false, style = stroke)
                else -> Unit
            }
        }
        // The button face.
        Box(
            modifier = Modifier
                .size(size * 0.72f)
                .scale(pressedScale)
                .clip(CircleShape)
                .pointerInput(enabled) {
                    if (!enabled) return@pointerInput
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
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
                drawCircle(
                    Brush.linearGradient(
                        listOf(colorA, colorB),
                        start = Offset(0f, 0f),
                        end = Offset(this.size.width, this.size.height)
                    )
                )
                // Soft top-left highlight for depth.
                drawCircle(
                    Brush.radialGradient(
                        listOf(Color.White.copy(alpha = if (visual == PttVisual.DISABLED) 0f else 0.22f), Color.Transparent),
                        center = Offset(this.size.width * 0.32f, this.size.height * 0.26f),
                        radius = this.size.minDimension * 0.55f
                    )
                )
            }
            Icon(
                imageVector = when (visual) {
                    PttVisual.LISTENING -> Icons.Rounded.VolumeUp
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
