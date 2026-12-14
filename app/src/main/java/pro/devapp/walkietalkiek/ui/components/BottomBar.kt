package pro.devapp.walkietalkiek.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pro.devapp.walkietalkiek.core.theme.extra

/** One tab of the bar. */
data class BarItem(
    val icon: ImageVector,
    val label: String,
    val selected: Boolean,
    /** > 0 shows a small count bubble on the icon (e.g. unread messages). */
    val badge: Int = 0,
    val onClick: () -> Unit
)

/**
 * The navigation bar: a floating pill of equal, labelled tabs. The tab in the middle (the main
 * screen) is deliberately not raised or filled, so nothing in the bar looks like an action
 * button; the only button for talking is the big one on the Talk screen.
 * Layout is a plain Row, so right-to-left languages mirror it automatically.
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
            .padding(horizontal = 16.dp)
            .padding(bottom = 10.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().height(BAR_HEIGHT),
            shape = RoundedCornerShape(28.dp),
            color = scheme.surface.copy(alpha = 0.96f),
            border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.30f))
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                (start + center + end).forEach { NavTab(it, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun NavTab(item: BarItem, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val tint by animateColorAsState(if (item.selected) scheme.primary else scheme.onSurfaceVariant, label = "tabTint")
    val indicator by animateFloatAsState(if (item.selected) 1f else 0f, label = "tabIndicator")
    Column(
        modifier
            .height(BAR_HEIGHT)
            .selectable(
                selected = item.selected,
                role = Role.Tab,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = item.onClick
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Icon on a soft rounded highlight that fades in when the tab is selected.
        Box(
            Modifier
                .size(width = 56.dp, height = 30.dp)
                .background(scheme.primary.copy(alpha = 0.18f * indicator), RoundedCornerShape(15.dp)),
            contentAlignment = Alignment.Center
        ) {
            Box {
                Icon(item.icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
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
                        Text(
                            if (item.badge > 9) "9+" else item.badge.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(3.dp))
        Text(
            item.label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            modifier = Modifier.alpha(if (item.selected) 1f else 0.85f)
        )
    }
}

private val BAR_HEIGHT = 68.dp
