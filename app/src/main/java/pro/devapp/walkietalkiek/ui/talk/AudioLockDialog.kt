package pro.devapp.walkietalkiek.ui.talk

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.NoEncryption
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.core.theme.extra
import pro.devapp.walkietalkiek.engine.AudioSecurity

/**
 * What the lock on the Talk screen means, with a small animation and a way to the settings.
 * Red states shake a broken lock inside radiating rings; the green state pulses a closed one.
 */
@Composable
fun AudioLockDialog(security: AudioSecurity, usingDefaultKey: Boolean = false, onOpenSettings: () -> Unit, onDismiss: () -> Unit) {
    val good = security == AudioSecurity.ON
    val tone = if (good) MaterialTheme.extra.success else MaterialTheme.colorScheme.error
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { LockAnimation(security, tone) },
        title = {
            Text(
                stringResource(
                    when (security) {
                        AudioSecurity.ON -> R.string.lock_on_title
                        AudioSecurity.OFF -> R.string.lock_off_title
                        AudioSecurity.MISMATCH -> R.string.lock_mismatch_title
                    }
                ),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                Text(
                    stringResource(
                        when (security) {
                            AudioSecurity.ON -> R.string.lock_on_body
                            AudioSecurity.OFF -> R.string.lock_off_body
                            AudioSecurity.MISMATCH -> R.string.lock_mismatch_body
                        }
                    ),
                    style = MaterialTheme.typography.bodyMedium
                )
                if (good && usingDefaultKey) {
                    Text(
                        stringResource(R.string.lock_default_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
                if (!good) {
                    Text(
                        stringResource(R.string.lock_share_tip),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        },
        confirmButton = {
            Button(onClick = onOpenSettings) {
                Text(stringResource(if (good) R.string.lock_open_settings_ok else R.string.lock_open_settings))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.lock_close)) } }
    )
}

@Composable
private fun LockAnimation(security: AudioSecurity, tone: androidx.compose.ui.graphics.Color) {
    val good = security == AudioSecurity.ON
    val transition = rememberInfiniteTransition(label = "lock")
    // Three rings, one third of a cycle apart, growing and fading.
    val phase by transition.animateFloat(
        0f, 1f,
        infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart),
        label = "rings"
    )
    // The broken lock rattles in short bursts; the closed one breathes.
    val shake by transition.animateFloat(
        0f, 1f,
        infiniteRepeatable(
            keyframes {
                durationMillis = 1600
                0f at 0
                -9f at 100
                9f at 200
                -7f at 300
                7f at 400
                0f at 500
                0f at 1600
            }
        ),
        label = "shake"
    )
    val breathe by transition.animateFloat(
        0.92f, 1.08f,
        infiniteRepeatable(tween(1200), RepeatMode.Reverse),
        label = "breathe"
    )
    Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(112.dp)) {
            val maxR = size.minDimension / 2
            for (i in 0 until 3) {
                val p = (phase + i / 3f) % 1f
                drawCircle(
                    color = tone.copy(alpha = (1f - p) * 0.35f),
                    radius = maxR * (0.4f + 0.6f * p),
                    center = Offset(size.width / 2, size.height / 2),
                    style = Stroke(width = 3.dp.toPx())
                )
            }
        }
        Icon(
            when (security) {
                AudioSecurity.ON -> Icons.Rounded.Lock
                AudioSecurity.OFF -> Icons.Rounded.NoEncryption
                AudioSecurity.MISMATCH -> Icons.Rounded.LockOpen
            },
            contentDescription = null,
            tint = tone,
            modifier = Modifier
                .size(48.dp)
                .rotate(if (good) 0f else shake)
                .scale(if (good) breathe else 1f)
        )
    }
}
