package eu.kanade.tachiyomi.ui.reader.viewer.webgpu

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.max

private const val POLL_MILLIS = 50L

/** Long enough for a page turn to finish, since the viewer says nothing about its animations. */
private const val SETTLE_MILLIS = 300L

private val DividerColor = Color.Black.copy(alpha = 0.6f)
private val ShadowColor = Color.Black.copy(alpha = 0.35f)
private val ShadowReach = 20.dp

/**
 * Whether a finger is dragging or pinching the viewer, and when it last let go.
 */
@Stable
internal class SpreadSeamTouch {
    var moving by mutableStateOf(false)
    var releasedAt = 0L
}

/**
 * Watches the pointers without consuming them, so the viewer still gets every gesture.
 */
internal fun Modifier.trackSeamTouch(touch: SpreadSeamTouch): Modifier = pointerInput(touch) {
    val slop = viewConfiguration.touchSlop
    awaitPointerEventScope {
        var origin: Offset? = null
        while (true) {
            val pressed = awaitPointerEvent(PointerEventPass.Initial).changes.filter { it.pressed }
            when {
                pressed.isEmpty() -> {
                    if (touch.moving) {
                        touch.moving = false
                        touch.releasedAt = SystemClock.uptimeMillis()
                    }
                    origin = null
                }
                pressed.size > 1 -> touch.moving = true
                else -> {
                    val position = pressed.first().position
                    val start = origin ?: position.also { origin = it }
                    if ((position - start).getDistance() > slop) touch.moving = true
                }
            }
        }
    }
}

/**
 * A line and a shadow over the middle of a dual page spread. The spread is drawn by the viewer's own
 * surface, so this sits over it and steps aside while the pages move.
 *
 * @param isSeamShown whether the viewer is showing two pages at rest, which it alone knows.
 * @param pageToken changes whenever the viewer turns to another page.
 */
@Composable
internal fun SpreadSeam(
    settings: WebGpuPagedSettings.Spread,
    touch: SpreadSeamTouch,
    isSeamShown: () -> Boolean,
    pageToken: () -> Any?,
    modifier: Modifier = Modifier,
) {
    var atRest by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        var lastToken: Any? = null
        var turnedAt = 0L
        while (true) {
            val now = SystemClock.uptimeMillis()
            val token = pageToken()
            if (token !== lastToken) {
                lastToken = token
                turnedAt = now
            }
            val movedAt = max(turnedAt, touch.releasedAt)
            atRest = isSeamShown() && now - movedAt >= SETTLE_MILLIS
            delay(POLL_MILLIS)
        }
    }

    val alpha by animateFloatAsState(
        targetValue = if (atRest && !touch.moving) 1f else 0f,
        animationSpec = tween(durationMillis = 150),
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
