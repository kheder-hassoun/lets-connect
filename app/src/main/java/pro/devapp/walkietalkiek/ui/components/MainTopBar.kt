package pro.devapp.walkietalkiek.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import pro.devapp.walkietalkiek.R
import pro.devapp.walkietalkiek.core.components.LetsConnectLogo
import pro.devapp.walkietalkiek.model.MainScreenState

@Composable
@Suppress("UNUSED_PARAMETER")
fun MainTopBar(
    modifier: Modifier = Modifier,
    state: MainScreenState
) {
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val minScreen = cfg.screenWidthDp.dp.coerceAtMost(cfg.screenHeightDp.dp)
    val scale = (minScreen / 400.dp).coerceIn(0.84f, 1.18f)
    val logoSize = (minScreen * 0.13f).coerceIn(48.dp, 66.dp)
    val cyan = Color(0xFF22D3EE)
    val cyanHot = Color(0xFF67E8F9)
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

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(topBarGradient)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = (16 * scale).dp,
                    top = statusTopInset + (7 * scale).dp,
                    end = (16 * scale).dp,
                    bottom = (14 * scale).dp
                ),
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(logoSize)
                    .background(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                cyan.copy(alpha = 0.24f),
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.38f),
                                MaterialTheme.colorScheme.background.copy(alpha = 0.10f)
                            )
                        ),
                        shape = CircleShape
                    )
                    .padding((6 * scale).dp),
                contentAlignment = Alignment.Center
            ) {
                LetsConnectLogo(
                    modifier = Modifier.size(logoSize * 0.84f),
                    animateSignals = true
                )
            }

            Text(
                text = stringResource(id = R.string.app_name),
                modifier = Modifier.padding(start = (12 * scale).dp),
                fontSize = (23 * scale).sp,
                fontWeight = FontWeight.ExtraBold,
                color = cyanHot,
                style = MaterialTheme.typography.titleLarge.copy(
                    shadow = Shadow(
                        color = cyan.copy(alpha = 0.58f),
                        offset = androidx.compose.ui.geometry.Offset.Zero,
                        blurRadius = 16f
                    )
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(MaterialTheme.colorScheme.background.copy(alpha = 0.30f))
        )
    }
}
