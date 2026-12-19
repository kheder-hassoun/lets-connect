package pro.devapp.walkietalkiek.ui.components

import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.theme.Spacing
import pro.devapp.walkietalkiek.core.theme.extra
import pro.devapp.walkietalkiek.engine.LinkState
import pro.devapp.walkietalkiek.protocol.FloorState

// ------------------------------------------------------------------------ surfaces

/** The one container used for grouped content: a raised surface with a hairline border. */
@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = MaterialTheme.shapes.large
    val border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f))
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = border
        ) { Column(content = content) }
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            border = border
        ) { Column(content = content) }
    }
}

/** Small caption above a group, e.g. "Appearance". */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier.padding(start = Spacing.sm, top = Spacing.sm),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** A card whose children are rows separated by inset dividers. */
@Composable
fun SettingsGroup(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        if (title != null) SectionTitle(title)
        AppCard(content = content)
    }
}

@Composable
fun RowDivider(start: Int = 68) {
    HorizontalDivider(
        modifier = Modifier.padding(start = start.dp),
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

/**
 * One row inside a [SettingsGroup]: tinted icon tile, title, optional subtitle,
 * optional trailing control. The whole row is clickable when [onClick] is set.
 */
@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    subtitle: String? = null,
    danger: Boolean = false,
    onClick: (() -> Unit)? = null,
    /** Replaces the icon chip, e.g. with an avatar. */
    leading: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    val tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .defaultMinSize(minHeight = 60.dp)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(Spacing.lg))
        } else if (icon != null) {
            Box(
                Modifier
                    .size(36.dp)
                    .clip(MaterialTheme.shapes.small)
                    .background(tint.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(Spacing.lg))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(Spacing.md))
            trailing()
        }
    }
}

// ------------------------------------------------------------------------ text helpers

@Composable
fun isRtl(): Boolean = LocalLayoutDirection.current == LayoutDirection.Rtl

/**
 * Text that is always left-to-right inside (IPs, fingerprints, ports) but still sits at the
 * start edge of an RTL screen. Without this, "100.64.0.7" is reordered in Arabic layouts.
 */
@Composable
fun LtrText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    color: Color = Color.Unspecified,
    mono: Boolean = true,
    maxLines: Int = 1
) {
    Text(
        text = text,
        modifier = modifier,
        style = style.copy(
            textDirection = TextDirection.Ltr,
            fontFamily = if (mono) FontFamily.Monospace else style.fontFamily
        ),
        color = color,
        textAlign = if (isRtl()) TextAlign.Right else TextAlign.Left,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

/** Label, a monospace value and a copy button. */
@Composable
fun CopyableValue(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    badge: String? = null
) {
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val copied = stringResource(R.string.copied)
    val copy = stringResource(R.string.copy)
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (badge != null) {
                    Spacer(Modifier.width(Spacing.sm))
                    Pill(badge)
                }
            }
            LtrText(value, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge)
        }
        IconButton(onClick = {
            clipboard.setText(AnnotatedString(value))
            Toast.makeText(context, copied, Toast.LENGTH_SHORT).show()
        }) {
            Icon(Icons.Outlined.ContentCopy, contentDescription = "$copy $label")
        }
    }
}

/** Tiny tinted tag, e.g. "NetBird". */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    Surface(modifier, shape = CircleShape, color = color.copy(alpha = 0.14f)) {
        Text(
            text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
fun ScreenHeader(title: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier.fillMaxWidth().padding(top = Spacing.sm), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        if (subtitle != null) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ------------------------------------------------------------------------ master switch

/**
 * The one switch that starts or stops everything (the link now, NetBird when embedded).
 * Turning it off keeps the paired device; only the connection is torn down.
 */
@Composable
fun ConnectionSwitch(
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Extra status line, e.g. the built-in NetBird state. */
    detail: String? = null
) {
    val tint = if (enabled) MaterialTheme.extra.success else MaterialTheme.colorScheme.onSurfaceVariant
    AppCard(modifier) {
        Row(
            Modifier
                .fillMaxWidth()
                .toggleable(value = enabled, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier.size(36.dp).clip(MaterialTheme.shapes.small).background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Outlined.PowerSettingsNew, null, tint = tint, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(Spacing.md))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.connection_title), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(if (enabled) R.string.connection_on_body else R.string.connection_off_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (detail != null) {
                    Text(detail, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
            Spacer(Modifier.width(Spacing.md))
            // The row handles the tap; the Switch is only the visual.
            Switch(checked = enabled, onCheckedChange = null)
        }
    }
}

// ------------------------------------------------------------------------ link status

enum class LinkTone { GOOD, BUSY, WAITING, BAD, OFF }

@Composable
fun LinkTone.color(): Color = when (this) {
    LinkTone.GOOD -> MaterialTheme.extra.success
    LinkTone.BUSY -> MaterialTheme.colorScheme.primary
    LinkTone.WAITING -> MaterialTheme.extra.warning
    LinkTone.BAD -> MaterialTheme.colorScheme.error
    LinkTone.OFF -> MaterialTheme.colorScheme.onSurfaceVariant
}

fun LinkState.tone(): LinkTone = when (this) {
    is LinkState.Connected -> if (floor is FloorState.Idle) LinkTone.GOOD else LinkTone.BUSY
    is LinkState.Connecting, is LinkState.Calling, is LinkState.Ringing -> LinkTone.WAITING
    is LinkState.Waiting -> LinkTone.OFF
    is LinkState.Reconnecting -> LinkTone.BAD
    LinkState.Stopped -> LinkTone.OFF
}

@Composable
fun linkStatusText(state: LinkState): String = when (state) {
    is LinkState.Connected -> stringResource(R.string.status_connected)
    is LinkState.Connecting -> stringResource(R.string.status_connecting)
    is LinkState.Calling -> stringResource(R.string.status_calling)
    is LinkState.Ringing -> stringResource(R.string.status_ringing)
    is LinkState.Reconnecting -> stringResource(R.string.status_reconnecting, ((state.retryInMs + 999) / 1000).toInt())
    is LinkState.Waiting -> stringResource(R.string.status_waiting_for_device)
    LinkState.Stopped -> stringResource(R.string.status_offline)
}

/** Colored dot and short status; the dot pulses while the link is not settled. */
@Composable
fun StatusPill(state: LinkState, modifier: Modifier = Modifier) {
    val tone = state.tone()
    val color by animateColorAsState(tone.color(), label = "statusColor")
    val pulsing = tone == LinkTone.WAITING || tone == LinkTone.BAD
    val transition = rememberInfiniteTransition(label = "statusPulse")
    val alpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = if (pulsing) 0.25f else 1f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "statusAlpha"
    )
    Surface(modifier, shape = CircleShape, color = color.copy(alpha = 0.14f)) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(8.dp).alpha(alpha).background(color, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(linkStatusText(state), style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
        }
    }
}

/** Four ascending bars; more bars = lower round-trip time. Not mirrored in RTL (like Android's own). */
@Composable
fun SignalBars(rttMs: Long?, modifier: Modifier = Modifier) {
    val active = when {
        rttMs == null -> 0
        rttMs < 200 -> 4
        rttMs < 500 -> 3 // same limits as the green/amber/red ping text on the Talk screen
        rttMs <= 1000 -> 2
        else -> 1
    }
    val on = if (active >= 3) MaterialTheme.extra.success else if (active == 2) MaterialTheme.extra.warning else MaterialTheme.colorScheme.error
    val off = MaterialTheme.colorScheme.outlineVariant
    val description = rttMs?.let { stringResource(R.string.status_rtt, it.toInt()) } ?: stringResource(R.string.status_rtt_unknown)
    Canvas(
        modifier
            .size(width = 22.dp, height = 16.dp)
            .semantics { contentDescription = description }
    ) {
        val barW = size.width / 7f
        for (i in 0 until 4) {
            val h = size.height * (0.35f + 0.65f * i / 3f)
            drawRoundRect(
                color = if (i < active) on else off,
                topLeft = Offset(i * barW * 2f, size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 2f)
            )
        }
    }
}

/** Which built-in avatar this phone uses and what each contact told us it uses. Provided by the app root. */
data class AvatarChoices(val me: Int = 0, val contacts: Map<String, Int> = emptyMap())

val LocalAvatars = androidx.compose.runtime.staticCompositionLocalOf { AvatarChoices() }

/** Owner key of this phone's own avatar. */
const val ME_KEY = "me"

/**
 * Round avatar. [keyHex] is [ME_KEY] for this phone or a contact's key; a contact that has not
 * announced one (or an older app) gets a stable avatar derived from its key. Without a key, the
 * name decides, so the same name always looks the same.
 */
@Composable
fun PeerAvatar(name: String, modifier: Modifier = Modifier, size: Int = 48, keyHex: String? = null) {
    val choices = LocalAvatars.current
    val id = when {
        keyHex == ME_KEY -> choices.me
        keyHex != null -> choices.contacts[keyHex]?.takeIf(pro.devapp.walkietalkiek.protocol.Avatars::isValid)
            ?: pro.devapp.walkietalkiek.protocol.Avatars.forKey(keyHex)
        else -> (name.hashCode() and Int.MAX_VALUE) % pro.devapp.walkietalkiek.protocol.Avatars.DEFAULT_POOL
    }
    AvatarArt(id, size.dp, modifier.clip(CircleShape))
}

@Composable
fun VerticalSpace(height: Int) = Spacer(Modifier.height(height.dp))


/**
 * A pill switch with a glowing violet track and a glossy thumb. Purely visual: put the
 * toggleable on the surrounding row so the whole row is the touch target.
 * The thumb travels with the layout direction, so it mirrors correctly in RTL.
 */
@Composable
fun GlowSwitch(checked: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val progress by androidx.compose.animation.core.animateFloatAsState(
        if (checked) 1f else 0f,
        androidx.compose.animation.core.spring(0.6f, 500f),
        label = "glowSwitch"
    )
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    val orchid = androidx.compose.ui.graphics.Color(0xFFC084FC)
    Canvas(modifier.size(width = 60.dp, height = 34.dp)) {
        val h = size.height
        val r = h / 2f
        val on = progress
        // Glow under the track.
        if (on > 0.01f) {
            drawRoundRect(
                scheme.primary.copy(alpha = 0.35f * on),
                topLeft = Offset(-4.dp.toPx(), -4.dp.toPx()),
                size = Size(size.width + 8.dp.toPx(), h + 8.dp.toPx()),
                cornerRadius = CornerRadius(r + 4.dp.toPx())
            )
        }
        drawRoundRect(
            androidx.compose.ui.graphics.Brush.horizontalGradient(
                listOf(
                    androidx.compose.ui.graphics.lerp(scheme.surfaceContainerHigh, scheme.primary, on),
                    androidx.compose.ui.graphics.lerp(scheme.surfaceContainerHigh, orchid, on)
                )
            ),
            cornerRadius = CornerRadius(r)
        )
        drawRoundRect(
            androidx.compose.ui.graphics.lerp(scheme.outlineVariant, orchid, on),
            cornerRadius = CornerRadius(r),
            style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx())
        )
        val travel = size.width - h
        val frac = if (rtl) 1f - on else on
        val cx = r + travel * frac
        val tr = r - 4.dp.toPx()
        drawCircle(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.25f), tr + 1.dp.toPx(), Offset(cx, r + 1.5.dp.toPx()))
        drawCircle(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                listOf(androidx.compose.ui.graphics.Color.White, androidx.compose.ui.graphics.lerp(androidx.compose.ui.graphics.Color(0xFFB8AFC9), androidx.compose.ui.graphics.Color(0xFFE9D5FF), on)),
                startY = r - tr, endY = r + tr
            ),
            tr, Offset(cx, r)
        )
    }
}
