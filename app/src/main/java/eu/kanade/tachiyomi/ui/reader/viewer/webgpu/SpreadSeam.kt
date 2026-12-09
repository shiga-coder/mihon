package eu.kanade.tachiyomi.ui.reader.viewer.webgpu

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

private const val POLL_MILLIS = 50L

/** A turn can leave the seam unknown for a moment, so it only hides after this many polls say so. */
private const val HIDE_AFTER_POLLS = 3

private val DividerColor = Color.Black.copy(alpha = 0.6f)
private val ShadowColor = Color.Black.copy(alpha = 0.35f)
private val ShadowReach = 20.dp

/**
 * A line and a shadow over the middle of a dual page spread. The spread is drawn by the viewer's own
 * surface, so this sits over it and stays put while pages turn.
 *
 * @param isSeamShown whether the viewer is showing two pages, which it alone knows.
 */
@Composable
internal fun SpreadSeam(
    settings: WebGpuPagedSettings.Spread,
    isSeamShown: () -> Boolean,
    modifier: Modifier = Modifier,
) {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        var misses = 0
        while (true) {
            if (isSeamShown()) {
                misses = 0
                shown = true
            } else if (++misses >= HIDE_AFTER_POLLS) {
                shown = false
            }
            delay(POLL_MILLIS)
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (shown) 1f else 0f,
        animationSpec = tween(durationMillis = 100),
        label = "spreadSeamAlpha",
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha },
    ) {
        val centerX = size.width / 2f

        if (settings.shadow) {
            val reach = ShadowReach.toPx()
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to Color.Transparent,
                    1f to ShadowColor,
                    startX = centerX - reach,
                    endX = centerX,
                ),
                topLeft = Offset(centerX - reach, 0f),
                size = Size(reach, size.height),
            )
            drawRect(
                brush = Brush.horizontalGradient(
                    0f to ShadowColor,
                    1f to Color.Transparent,
                    startX = centerX,
                    endX = centerX + reach,
                ),
                topLeft = Offset(centerX, 0f),
                size = Size(reach, size.height),
            )
        }

        if (settings.divider) {
            drawLine(
                color = DividerColor,
                start = Offset(centerX, 0f),
                end = Offset(centerX, size.height),
                strokeWidth = 1.dp.toPx(),
            )
        }
    }
}
