package pro.devapp.walkietalkiek.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.model.MainScreenAction
import pro.devapp.walkietalkiek.model.MainScreenState
import pro.devapp.walkietalkiek.model.MainTab

@Composable
fun BottomTabs(
    modifier: Modifier = Modifier,
    screenState: MainScreenState,
    onAction: (MainScreenAction) -> Unit = {}
) {
    val accent = MaterialTheme.colorScheme.primary
    val indicatorColor = Color.Transparent

    val view = LocalView.current
    val density = LocalDensity.current
    val bottomInsetPx = ViewCompat.getRootWindowInsets(view)
        ?.getInsets(WindowInsetsCompat.Type.navigationBars())
        ?.bottom
        ?: 0
    val bottomInset = with(density) { bottomInsetPx.toDp() }

    val pttTab = screenState.mainTabs.firstOrNull { it.screen == MainTab.PTT }
    val pttIndex = screenState.mainTabs.indexOfFirst { it.screen == MainTab.PTT }
    val nonPttTabs = screenState.mainTabs.filterNot { it.screen == MainTab.PTT }
    val leftTabs = if (pttIndex >= 0) {
        screenState.mainTabs.take(pttIndex).filterNot { it.screen == MainTab.PTT }
    } else {
        nonPttTabs
    }
    val rightTabs = if (pttIndex >= 0) {
        screenState.mainTabs.drop(pttIndex + 1).filterNot { it.screen == MainTab.PTT }
    } else {
        emptyList()
    }
    val isPttSelected = screenState.currentTab == MainTab.PTT
    val pttFabSize = 54.dp
    val pttBarGap = 64.dp

    val pulseTransition = rememberInfiniteTransition(label = "ptt-fab")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(760),
            repeatMode = RepeatMode.Reverse
        ),
        label = "ptt-fab-scale"
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 18.dp, top = 8.dp, end = 18.dp, bottom = bottomInset + 14.dp)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 18.dp),
            shape = RoundedCornerShape(32.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.30f),
            tonalElevation = 12.dp,
            shadowElevation = 18.dp
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.045f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.46f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.24f)
                            )
                        )
                    )
                    .border(
                        width = 1.dp,
                        color = accent.copy(alpha = 0.22f),
                        shape = RoundedCornerShape(32.dp)
                    )
            ) {
                NavigationBar(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = Color.Transparent,
                    tonalElevation = 0.dp
                ) {
                    leftTabs.forEach { tab ->
                        BottomTabItem(
                            tab = tab,
                            isSelected = tab.screen == screenState.currentTab,
                            accent = accent,
                            indicatorColor = indicatorColor,
                            onAction = onAction
                        )
                    }

                    if (pttTab != null) {
                        Spacer(modifier = Modifier.width(pttBarGap))
                    }

                    rightTabs.forEach { tab ->
                        BottomTabItem(
                            tab = tab,
                            isSelected = tab.screen == screenState.currentTab,
                            accent = accent,
                            indicatorColor = indicatorColor,
                            onAction = onAction
                        )
                    }
                }
            }
        }

        if (pttTab != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .size(pttFabSize)
                    .zIndex(2f)
                    .background(
                        brush = Brush.radialGradient(
                            colors = if (isPttSelected) {
                                listOf(
                                    accent.copy(alpha = 0.38f),
                                    accent.copy(alpha = 0.12f),
                                    Color.Transparent
                                )
                            } else {
                                listOf(
                                    Color.White.copy(alpha = 0.08f),
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.24f),
                                    Color.Transparent
                                )
                            }
                        ),
                        shape = CircleShape
                    )
                    .padding(13.dp)
            ) {
                Icon(
                    painter = painterResource(pttTab.icon),
                    contentDescription = stringResource(pttTab.titleRes),
                    tint = if (isPttSelected) {
                        Color.White
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier
                        .matchParentSize()
                        .scale(if (isPttSelected) pulseScale else 1f)
                )
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = pttFabSize + 3.dp)
                    .zIndex(3f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(R.string.tab_talk),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isPttSelected) FontWeight.SemiBold else FontWeight.Medium,
                    color = if (isPttSelected) {
                        Color.White
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    }
                )
                Box(
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .size(if (isPttSelected) 4.5.dp else 0.dp)
                        .background(accent, CircleShape)
                )
            }

            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .size(pttFabSize)
                    .zIndex(3f)
                    .background(Color.Transparent)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) {
                        onAction(MainScreenAction.ChangeScreen(MainTab.PTT))
                    }
            )
        }
    }
}

@Composable
private fun RowScope.BottomTabItem(
    tab: pro.devapp.walkietalkiek.model.MainTabItem,
    isSelected: Boolean,
    accent: Color,
    indicatorColor: Color,
    onAction: (MainScreenAction) -> Unit
) {
    NavigationBarItem(
        selected = isSelected,
        alwaysShowLabel = true,
        onClick = {
            onAction(MainScreenAction.ChangeScreen(tab.screen))
        },
        icon = {
            Icon(
                painter = painterResource(tab.icon),
                contentDescription = stringResource(tab.titleRes),
                modifier = Modifier.size(20.dp)
            )
        },
        label = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = stringResource(tab.titleRes),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
                Box(
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .width(if (isSelected) 12.dp else 0.dp)
                        .height(3.dp)
                        .background(accent, CircleShape)
                )
            }
        },
        colors = NavigationBarItemDefaults.colors(
            selectedIconColor = accent,
            selectedTextColor = Color.White,
            indicatorColor = indicatorColor,
            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.74f),
            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.74f)
        )
    )
}
