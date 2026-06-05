package pro.devapp.walkietalkiek.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import org.koin.compose.koinInject
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.model.MainScreenState
import pro.devapp.walkietalkiek.serivce.network.data.ClusterMembershipRepository
import pro.devapp.walkietalkiek.serivce.network.data.ClusterRole
import pro.devapp.walkietalkiek.service.voice.TalkingStateRepository

@Composable
fun MainTopBar(
    modifier: Modifier = Modifier,
    state: MainScreenState
) {
    val clusterMembershipRepository = koinInject<ClusterMembershipRepository>()
    val talkingStateRepository = koinInject<TalkingStateRepository>()
    val clusterStatus by clusterMembershipRepository.status.collectAsState()
    val isSomeoneTalking by talkingStateRepository.isAnyoneTalking.collectAsState()
    val isLeader = clusterStatus.role == ClusterRole.LEADER
    val roleLabel = if (isLeader) {
        stringResource(R.string.role_admin)
    } else {
        stringResource(R.string.role_user)
    }
    val currentTab = state.mainTabs.firstOrNull { it.screen == state.currentTab }
    val currentTabTitle = currentTab?.let { stringResource(it.titleRes) } ?: state.currentTab.name

    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val minScreen = cfg.screenWidthDp.dp.coerceAtMost(cfg.screenHeightDp.dp)
    val scale = (minScreen / 400.dp).coerceIn(0.84f, 1.18f)
    val topBarGifSize = (minScreen * 0.12f).coerceIn(42.dp, 64.dp)
    val view = LocalView.current
    val density = LocalDensity.current
    val safeTopInsetPx = ViewCompat.getRootWindowInsets(view)
        ?.getInsets(WindowInsetsCompat.Type.statusBars())
        ?.top
        ?: 0
    val statusTopInset = with(density) { safeTopInsetPx.toDp() }

    val topBarGradient = Brush.verticalGradient(
        colors = listOf(
            MaterialTheme.colorScheme.background.copy(alpha = 0.98f),
            MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
            MaterialTheme.colorScheme.background.copy(alpha = 0.94f)
        )
    )
    val titleColor = MaterialTheme.colorScheme.onBackground
    val metaColor = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(topBarGradient)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = (14 * scale).dp,
                    top = statusTopInset + (4 * scale).dp,
                    end = (14 * scale).dp,
                    bottom = (10 * scale).dp
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy((4 * scale).dp)
            ) {
                Text(
                    text = stringResource(id = R.string.app_name),
                    fontSize = (17 * scale).sp,
                    fontWeight = FontWeight.Bold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy((6 * scale).dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .background(
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                                shape = RoundedCornerShape(50)
                            )
                            .padding(horizontal = (10 * scale).dp, vertical = (3 * scale).dp)
                    ) {
                        Text(
                            text = currentTabTitle,
                            fontSize = (11 * scale).sp,
                            color = metaColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box(
                        modifier = Modifier
                            .background(
                                color = if (isLeader) {
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
                                } else {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                                },
                                shape = RoundedCornerShape(50)
                            )
                            .padding(horizontal = (10 * scale).dp, vertical = (3 * scale).dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy((4 * scale).dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DarkMode,
                                contentDescription = null,
                                tint = metaColor,
                                modifier = Modifier.height((12 * scale).dp)
                            )
                            Text(
                                text = roleLabel,
                                fontSize = (11 * scale).sp,
                                color = metaColor,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .background(
                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.44f),
                        shape = RoundedCornerShape(16.dp)
                    )
                    .padding(horizontal = (8 * scale).dp, vertical = (6 * scale).dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy((8 * scale).dp)
                ) {
                    WalkieConnectionGlyph(
                        iconSize = topBarGifSize,
                        isSomeoneTalking = isSomeoneTalking
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.30f))
        )
    }
}

@Composable
private fun WalkieConnectionGlyph(
    iconSize: androidx.compose.ui.unit.Dp,
    isSomeoneTalking: Boolean
) {
    val transition = rememberInfiniteTransition(label = "walkie-link")
    val beamShift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "walkie-link-shift"
    )
    val beamAlpha by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "walkie-link-alpha"
    )
    val lineColor = if (isSomeoneTalking) Color(0xFFFF1744) else Color(0xFF22D3EE)
    val gap = (iconSize * 0.26f).coerceIn(8.dp, 16.dp)
    val beamWidth = (iconSize * 1.14f).coerceIn(48.dp, 84.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap)
    ) {
        ModernWalkieLineIcon(iconSize = iconSize, tint = lineColor)

        Box(
            modifier = Modifier
                .width(beamWidth)
                .height((iconSize * 0.24f).coerceIn(9.dp, 16.dp)),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.foundation.Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
            ) {
                val strokePx = 3.dp.toPx()
                val glowStrokePx = 8.dp.toPx()
                val baseLine = Brush.horizontalGradient(
                    colors = listOf(
                        lineColor.copy(alpha = 0.18f),
                        lineColor.copy(alpha = 0.35f),
                        lineColor.copy(alpha = 0.18f)
                    )
                )
                drawLine(
                    brush = baseLine,
                    start = androidx.compose.ui.geometry.Offset(0f, size.height / 2f),
                    end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2f),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )

                val forwardHead = size.width * beamShift
                val backwardHead = size.width * (1f - beamShift)
                val segmentSize = size.width * 0.34f
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            lineColor.copy(alpha = 0f),
                            lineColor.copy(alpha = 0.9f * beamAlpha),
                            lineColor.copy(alpha = 0f)
                        ),
                        startX = (forwardHead - segmentSize).coerceAtLeast(0f),
                        endX = (forwardHead + segmentSize).coerceAtMost(size.width)
                    ),
                    start = androidx.compose.ui.geometry.Offset(0f, size.height / 2f),
                    end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2f),
                    strokeWidth = glowStrokePx,
                    cap = StrokeCap.Round
                )
                drawLine(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            lineColor.copy(alpha = 0f),
                            lineColor.copy(alpha = 0.72f * beamAlpha),
                            lineColor.copy(alpha = 0f)
                        ),
                        startX = (backwardHead - segmentSize).coerceAtLeast(0f),
                        endX = (backwardHead + segmentSize).coerceAtMost(size.width)
                    ),
                    start = androidx.compose.ui.geometry.Offset(0f, size.height / 2f),
                    end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2f),
                    strokeWidth = glowStrokePx * 0.88f,
                    cap = StrokeCap.Round
                )
                drawCircle(
                    color = lineColor.copy(alpha = beamAlpha),
                    radius = 2.4.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(
                        x = forwardHead,
                        y = size.height / 2f
                    )
                )
                drawCircle(
                    color = lineColor.copy(alpha = beamAlpha * 0.8f),
                    radius = 2.dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(
                        x = backwardHead,
                        y = size.height / 2f
                    )
                )
            }
        }

        ModernWalkieLineIcon(iconSize = iconSize, tint = lineColor)
    }
}

@Composable
private fun ModernWalkieLineIcon(
    iconSize: androidx.compose.ui.unit.Dp,
    tint: Color
) {
    Canvas(modifier = Modifier.size(iconSize)) {
        val stroke = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
        val glowStroke = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
        val bodyLeft = size.width * 0.30f
        val bodyTop = size.height * 0.28f
        val bodyRight = size.width * 0.72f
        val bodyBottom = size.height * 0.86f
        drawRoundRect(
            color = tint.copy(alpha = 0.14f),
            topLeft = Offset(bodyLeft, bodyTop),
            size = androidx.compose.ui.geometry.Size(bodyRight - bodyLeft, bodyBottom - bodyTop),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            style = glowStroke
        )
        drawRoundRect(
            color = tint.copy(alpha = 0.92f),
            topLeft = Offset(bodyLeft, bodyTop),
            size = androidx.compose.ui.geometry.Size(bodyRight - bodyLeft, bodyBottom - bodyTop),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            style = stroke
        )
        drawLine(
            color = tint.copy(alpha = 0.92f),
            start = Offset(size.width * 0.44f, bodyTop),
            end = Offset(size.width * 0.34f, size.height * 0.08f),
            strokeWidth = 2.2.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint.copy(alpha = 0.62f),
            start = Offset(size.width * 0.38f, size.height * 0.48f),
            end = Offset(size.width * 0.64f, size.height * 0.48f),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = tint.copy(alpha = 0.62f),
            start = Offset(size.width * 0.38f, size.height * 0.58f),
            end = Offset(size.width * 0.64f, size.height * 0.58f),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawCircle(
            color = tint.copy(alpha = 0.9f),
            radius = size.minDimension * 0.055f,
            center = Offset(size.width * 0.52f, size.height * 0.73f)
        )
    }
}
