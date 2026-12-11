package pro.devapp.walkietalkiek.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import pro.devapp.walkietalkiek.core.theme.extra
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** One slot of the bar. [center] is the raised main action. */
data class BarItem(
    val icon: ImageVector,
    val label: String,
    val selected: Boolean,
    /** > 0 shows a small count bubble on the icon (e.g. unread messages). */
    val badge: Int = 0,
    val onClick: () -> Unit
)

/**
 * A floating pill with the main action raised in the middle (like a notch). Layout is a plain
 * Row, so in right-to-left languages the two side items swap places and the center stays put.
 * Labels are for screen readers; sighted users get a color change and a dot.
 */
@Composable
fun FloatingBottomBar(
    start: List<BarItem>,
    center: BarItem,
    end: List<BarItem>,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
            .padding(bottom = 10.dp)
            .height(BAR_TOTAL_HEIGHT),
        contentAlignment = Alignment.BottomCenter
    ) {
        // The pill.
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(PILL_HEIGHT)
                .shadow(14.dp, CircleShape, ambientColor = scheme.primary, spotColor = scheme.primary),
            shape = CircleShape,
            color = scheme.surface.copy(alpha = 0.92f),
            border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.45f))
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                start.forEach { SideItem(it, Modifier.weight(1f)) }
                Spacer(Modifier.width(CENTER_SLOT))
                end.forEach { SideItem(it, Modifier.weight(1f)) }
            }
        }
        // The raised main action.
        CenterItem(center, Modifier.align(Alignment.TopCenter))
    }
}

@Composable
private fun SideItem(item: BarItem, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tint by animateColorAsState(if (item.selected) scheme.primary else scheme.onSurfaceVariant, label = "barTint")
    val lift by animateDpAsState(if (item.selected) (-2).dp else 0.dp, spring(Spring.DampingRatioMediumBouncy), label = "barLift")
    val dot by animateFloatAsState(if (item.selected) 1f else 0f, label = "barDot")
    Box(
        modifier
            .height(PILL_HEIGHT)
            .selectable(
                selected = item.selected,
                role = Role.Tab,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = item.onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.offset(y = lift)) {
            Box {
                Icon(item.icon, contentDescription = item.label, tint = tint, modifier = Modifier.size(26.dp))
                if (item.badge > 0) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .offset(x = 9.dp, y = (-6).dp)
                            .defaultMinSize(minWidth = 18.dp, minHeight = 18.dp)
                            .background(MaterialTheme.extra.talking, CircleShape)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        androidx.compose.material3.Text(
                            if (item.badge > 9) "9+" else item.badge.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            Box(
                Modifier
                    .size(width = 18.dp * dot + 4.dp, height = 4.dp)
                    .background(tint.copy(alpha = dot), CircleShape)
            )
        }
    }
}

@Composable
private fun CenterItem(item: BarItem, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val accent = pro.devapp.walkietalkiek.ui.talk.pttAccent()
    val scale by animateFloatAsState(
        if (item.selected) 1f else 0.9f,
        spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium),
        label = "centerScale"
    )
    val glow by animateFloatAsState(if (item.selected) 0.45f else 0f, label = "centerGlow")
    Box(
        modifier
            .size(CENTER_SIZE)
            .scale(scale)
            // The ring in the background color cuts the button out of the pill: the "notch".
            .shadow(16.dp, CircleShape, ambientColor = accent.copy(alpha = glow), spotColor = accent.copy(alpha = glow))
            .background(scheme.background, CircleShape)
            .padding(5.dp)
            .clip(CircleShape)
            .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(pro.devapp.walkietalkiek.ui.talk.pttHighlight(), accent)))
            .selectable(
                selected = item.selected,
                role = Role.Tab,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = item.onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(item.icon, contentDescription = item.label, tint = Color.White, modifier = Modifier.size(32.dp))
    }
}

private val PILL_HEIGHT = 66.dp
private val CENTER_SIZE = 76.dp
private val CENTER_SLOT = 84.dp
private val BAR_TOTAL_HEIGHT = 96.dp
