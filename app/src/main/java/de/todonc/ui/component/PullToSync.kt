package de.todonc.ui.component

import de.todonc.ui.t
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp

/**
 * Pull-down-to-sync gesture used by the main screens. The indicator only starts
 * below the header, so it appears to slide out from behind the list title.
 */
@Composable
fun PullToSync(
    onSync: () -> Unit,
    modifier: Modifier = Modifier,
    headerHeight: androidx.compose.ui.unit.Dp = 0.dp,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val maxPullPx = with(density) { (screenHeight * 0.2f).toPx() }
    val headerPx = with(density) { headerHeight.toPx() }
    val iconSizePx = with(density) { 48.dp.toPx() }
    var pull by remember { mutableFloatStateOf(0f) }
    val currentOnSync by rememberUpdatedState(onSync)
    LaunchedEffect(enabled) {
        if (!enabled) pull = 0f
    }
    val connection = remember(maxPullPx, headerPx, iconSizePx, enabled) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (!enabled) return Offset.Zero
                if (source == NestedScrollSource.UserInput && available.y < 0f && pull > 0f) {
                    val consumed = available.y.coerceAtLeast(-pull)
                    pull = (pull + consumed).coerceAtLeast(0f)
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (!enabled) return Offset.Zero
                if (source == NestedScrollSource.UserInput && available.y > 0f && pull < maxPullPx) {
                    val consumed = available.y.coerceAtMost(maxPullPx - pull)
                    pull += consumed
                    return Offset(0f, consumed)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (!enabled) {
                    pull = 0f
                    return Velocity.Zero
                }
                if (pull > 0f) {
                    if (pull >= maxPullPx * 0.92f) currentOnSync()
                    pull = 0f
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (!enabled) {
                    pull = 0f
                    return Velocity.Zero
                }
                if (pull > 0f) {
                    if (pull >= maxPullPx * 0.92f) currentOnSync()
                    pull = 0f
                }
                return Velocity.Zero
            }
        }
    }
    val visiblePull = if (enabled) pull else 0f
    Box(modifier.fillMaxSize().nestedScroll(connection)) {
        content()
        if (visiblePull > 0f) {
            Box(
                Modifier.fillMaxSize().padding(top = headerHeight).clipToBounds(),
            ) {
                val progress = (visiblePull / maxPullPx).coerceIn(0f, 1f)
                Surface(
                    modifier = Modifier.align(Alignment.TopCenter)
                        .size(48.dp)
                        .graphicsLayer {
                            translationY = visiblePull - iconSizePx
                            rotationZ = progress * 360f
                            alpha = progress.coerceIn(0.15f, 1f)
                        },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 4.dp,
                ) {
                    Icon(
                        Icons.Default.Refresh,
                        contentDescription = t("Zum Synchronisieren ziehen"),
                        modifier = Modifier.padding(12.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}
