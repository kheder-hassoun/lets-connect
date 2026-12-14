package pro.devapp.walkietalkiek.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.MaterialTheme
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp

private enum class Hair { NONE, SHORT, LONG, BUN, CAP, BEANIE, CURLY }
private enum class Extra { NONE, GLASSES, SHADES, HEADPHONES, CAT_EARS, MUSTACHE, BLUSH }

private class AvatarDef(
    val bgTop: Long,
    val bgBottom: Long,
    val skin: Long,
    val hair: Hair,
    val hairColor: Long,
    val extra: Extra,
    val shirt: Long
)

/**
 * The built-in avatars. Phones exchange only the index (see `Avatars` in the protocol module), so
 * this list can grow later: an index this build does not know falls back to one derived from the key.
 * Each avatar is drawn from simple shapes on a 1x1 canvas, so they stay sharp at any size.
 */
private val AVATARS = listOf(
    AvatarDef(0xFF8B5CF6, 0xFFC084FC, 0xFFF1C27D, Hair.SHORT, 0xFF3B2A20, Extra.NONE, 0xFF4C1D95),
    AvatarDef(0xFFEC4899, 0xFF8B5CF6, 0xFFE0AC69, Hair.LONG, 0xFF1F1410, Extra.BLUSH, 0xFFFFFFFF),
    AvatarDef(0xFF0EA5E9, 0xFF6366F1, 0xFFC68642, Hair.CAP, 0xFFEF4444, Extra.NONE, 0xFF0F172A),
    AvatarDef(0xFF10B981, 0xFF0EA5E9, 0xFFFFDBAC, Hair.CURLY, 0xFFB45309, Extra.GLASSES, 0xFFFFFFFF),
    AvatarDef(0xFFF59E0B, 0xFFF43F5E, 0xFF8D5524, Hair.BEANIE, 0xFF7C3AED, Extra.NONE, 0xFF1E293B),
    AvatarDef(0xFF6366F1, 0xFF22D3EE, 0xFFF1C27D, Hair.NONE, 0xFF000000, Extra.HEADPHONES, 0xFFF97316),
    AvatarDef(0xFFF43F5E, 0xFFFB923C, 0xFFFFDBAC, Hair.BUN, 0xFF6B3E26, Extra.BLUSH, 0xFF0F766E),
    AvatarDef(0xFF14B8A6, 0xFF3B82F6, 0xFFC68642, Hair.SHORT, 0xFF111827, Extra.SHADES, 0xFFFDE68A),
    AvatarDef(0xFFA855F7, 0xFFEC4899, 0xFFE0AC69, Hair.SHORT, 0xFFD1D5DB, Extra.MUSTACHE, 0xFF831843),
    AvatarDef(0xFF22C55E, 0xFFEAB308, 0xFFF1C27D, Hair.NONE, 0xFF000000, Extra.CAT_EARS, 0xFF1D4ED8),
    AvatarDef(0xFF3B82F6, 0xFF8B5CF6, 0xFF8D5524, Hair.CURLY, 0xFF111827, Extra.NONE, 0xFFE11D48),
    AvatarDef(0xFFEF4444, 0xFFA855F7, 0xFFFFDBAC, Hair.LONG, 0xFFF59E0B, Extra.GLASSES, 0xFF111827)
)

/** Number of avatars drawn here; must match `Avatars.COUNT` in the protocol module. */
val AVATAR_ART_COUNT: Int get() = AVATARS.size

/** One avatar as a square picture. Clip it to a circle at the call site. */
@Composable
fun AvatarArt(id: Int, size: Dp, modifier: Modifier = Modifier) {
    val def = AVATARS[id.mod(AVATARS.size)]
    Canvas(modifier.size(size)) { drawAvatar(def) }
}

private fun DrawScope.drawAvatar(d: AvatarDef) {
    val w = size.width
    fun px(v: Float) = v * w
    fun at(x: Float, y: Float) = Offset(px(x), px(y))
    fun sz(a: Float, b: Float) = Size(px(a), px(b))
    val skin = Color(d.skin)
    val skinShade = Color(d.skin).copy(alpha = 1f).let { Color(it.red * 0.88f, it.green * 0.85f, it.blue * 0.85f) }
    val hair = Color(d.hairColor)
    val dark = Color(0xFF1B1030)

    drawRect(Brush.linearGradient(listOf(Color(d.bgTop), Color(d.bgBottom)), start = Offset.Zero, end = Offset(w, w)))

    // Hair behind the head.
    if (d.hair == Hair.LONG) drawRoundRect(hair, at(0.25f, 0.2f), sz(0.5f, 0.55f), CornerRadius(px(0.22f)))
    if (d.hair == Hair.BUN) drawCircle(hair, px(0.085f), at(0.5f, 0.17f))
    if (d.extra == Extra.CAT_EARS) {
        for (side in listOf(-1f, 1f)) {
            val ear = Path().apply {
                moveTo(px(0.5f + side * 0.07f), px(0.27f))
                lineTo(px(0.5f + side * 0.20f), px(0.07f))
                lineTo(px(0.5f + side * 0.22f), px(0.31f))
                close()
            }
            drawPath(ear, skinShade)
        }
    }

    // Shoulders and neck.
    drawOval(Color(d.shirt), at(0.08f, 0.74f), sz(0.84f, 0.6f))
    drawRect(skinShade, at(0.44f, 0.62f), sz(0.12f, 0.13f))

    // Head.
    drawOval(skin, at(0.3f, 0.24f), sz(0.4f, 0.46f))

    // Hair in front of the head.
    when (d.hair) {
        Hair.SHORT, Hair.LONG, Hair.BUN -> drawArc(hair, 180f, 180f, true, at(0.28f, 0.17f), sz(0.44f, 0.38f))
        Hair.CAP -> {
            drawArc(hair, 180f, 180f, true, at(0.28f, 0.17f), sz(0.44f, 0.38f))
            drawRoundRect(hair, at(0.46f, 0.33f), sz(0.34f, 0.05f), CornerRadius(px(0.025f)))
        }
        Hair.BEANIE -> {
            drawArc(hair, 180f, 180f, true, at(0.28f, 0.14f), sz(0.44f, 0.4f))
            drawRoundRect(hair.copy(alpha = 0.75f), at(0.28f, 0.31f), sz(0.44f, 0.075f), CornerRadius(px(0.03f)))
            drawCircle(hair, px(0.05f), at(0.5f, 0.14f))
        }
        Hair.CURLY -> for (i in 0..4) {
            val t = i / 4f
            drawCircle(hair, px(0.085f), at(0.3f + 0.4f * t, 0.27f - 0.07f * (1f - kotlin.math.abs(2f * t - 1f))))
        }
        Hair.NONE -> Unit
    }

    // Face.
    if (d.extra == Extra.BLUSH) {
        drawCircle(Color(0xFFFB7185).copy(alpha = 0.45f), px(0.035f), at(0.38f, 0.53f))
        drawCircle(Color(0xFFFB7185).copy(alpha = 0.45f), px(0.035f), at(0.62f, 0.53f))
    }
    when (d.extra) {
        Extra.SHADES -> {
            drawRoundRect(dark, at(0.355f, 0.44f), sz(0.12f, 0.07f), CornerRadius(px(0.025f)))
            drawRoundRect(dark, at(0.525f, 0.44f), sz(0.12f, 0.07f), CornerRadius(px(0.025f)))
            drawLine(dark, at(0.47f, 0.465f), at(0.53f, 0.465f), px(0.014f))
        }
        else -> {
            drawCircle(dark, px(0.022f), at(0.42f, 0.47f))
            drawCircle(dark, px(0.022f), at(0.58f, 0.47f))
        }
    }
    if (d.extra == Extra.GLASSES) {
        val frame = Stroke(px(0.014f))
        drawCircle(dark, px(0.06f), at(0.42f, 0.47f), style = frame)
        drawCircle(dark, px(0.06f), at(0.58f, 0.47f), style = frame)
        drawLine(dark, at(0.48f, 0.47f), at(0.52f, 0.47f), px(0.014f))
    }
    if (d.extra == Extra.MUSTACHE) {
        drawRoundRect(hair, at(0.4f, 0.545f), sz(0.2f, 0.035f), CornerRadius(px(0.02f)))
    }
    // Smile.
    drawArc(
        dark, 20f, 140f, false, at(0.42f, 0.5f), sz(0.16f, 0.1f),
        style = Stroke(px(0.016f), cap = StrokeCap.Round)
    )

    if (d.extra == Extra.HEADPHONES) {
        drawArc(
            Color(0xFF111827), 180f, 180f, false, at(0.26f, 0.13f), sz(0.48f, 0.5f),
            style = Stroke(px(0.032f), cap = StrokeCap.Round)
        )
        drawRoundRect(Color(0xFF111827), at(0.225f, 0.4f), sz(0.07f, 0.14f), CornerRadius(px(0.03f)))
        drawRoundRect(Color(0xFF111827), at(0.705f, 0.4f), sz(0.07f, 0.14f), CornerRadius(px(0.03f)))
    }
}

/** All avatars in rows of four; the [selected] one is ringed. Tap one to choose it. */
@Composable
fun AvatarGrid(selected: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val ring = MaterialTheme.colorScheme.primary
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        (0 until AVATAR_ART_COUNT).chunked(4).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                row.forEach { id ->
                    val isSelected = id == selected
                    Box(
                        Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .then(if (isSelected) Modifier.border(3.dp, ring, CircleShape) else Modifier)
                            .padding(if (isSelected) 4.dp else 0.dp)
                            .clip(CircleShape)
                            .clickable(role = Role.RadioButton) { onPick(id) }
                    ) { AvatarArt(id, 64.dp) }
                }
            }
        }
    }
}
