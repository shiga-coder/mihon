package eu.kanade.tachiyomi.ui.reader.viewer.webgpu

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.Window
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.roundToInt

private const val ZOOM = 2.5f
private const val REFRESH_MILLIS = 30L

private val Diameter = 130.dp

/** Keeps the loupe clear of what it copies, which lies under the finger. */
private val GapAboveFinger = 40.dp

/**
 * Whether a finger is held on the viewer, and where, in the viewer's own pixels.
 */
@Stable
internal class LoupeState {
    var active by mutableStateOf(false)
    var position by mutableStateOf(Offset.Zero)
}

/**
 * Shows the loupe once a finger has rested in place for a long press, until it lifts. The pointers are
 * watched ahead of the viewer and only consumed while the loupe is up, so the page doesn't move under it.
 */
internal fun Modifier.trackLoupe(state: LoupeState, enabled: Boolean): Modifier {
    if (!enabled) return this
    return pointerInput(state) {
        val slop = viewConfiguration.touchSlop
        val timeout = viewConfiguration.longPressTimeoutMillis
        awaitPointerEventScope {
            while (true) {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                var pressed = true

                val held = withTimeoutOrNull(timeout) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        pressed = event.changes.any { it.pressed }
                        val stillHeld = change != null &&
                            change.pressed &&
                            event.changes.size == 1 &&
                            (change.position - down.position).getDistance() <= slop
                        if (!stillHeld) break
                    }
                } == null

                if (held) {
                    state.position = down.position
                    state.active = true
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) break
                        state.position = change.position
                        change.consume()
                    }
                    state.active = false
                } else {
                    while (pressed) {
                        pressed = awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }
                    }
                }
            }
        }
    }
}

/**
 * A round loupe above the held finger, filled with a few frames a second of what the window shows there.
 * The viewer draws on its own surface, so the pixels come from the window rather than from Compose.
 */
@Composable
internal fun Loupe(state: LoupeState, window: Window, modifier: Modifier = Modifier) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var picture by remember { mutableStateOf<ImageBitmap?>(null) }
    val diameter = with(LocalDensity.current) { Diameter.roundToPx() }

    LaunchedEffect(state.active, diameter) {
        if (!state.active) {
            picture = null
            return@LaunchedEffect
        }
        val side = (diameter / ZOOM).roundToInt()
        while (true) {
            val center = origin + state.position
            val maxLeft = (window.decorView.width - side).coerceAtLeast(0)
            val maxTop = (window.decorView.height - side).coerceAtLeast(0)
            val left = (center.x - side / 2f).roundToInt().coerceIn(0, maxLeft)
            val top = (center.y - side / 2f).roundToInt().coerceIn(0, maxTop)
            val copy = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            if (window.copyTo(copy, android.graphics.Rect(left, top, left + side, top + side))) {
                picture = copy.asImageBitmap()
            }
            delay(REFRESH_MILLIS)
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInWindow() },
    ) {
        if (!state.active) return@Canvas

        val radius = diameter / 2f
        val gap = GapAboveFinger.toPx()
        val above = state.position.y - gap - radius >= 0f
        val centerY = if (above) state.position.y - gap - radius else state.position.y + gap + radius
        val centerX = state.position.x.coerceIn(radius, (size.width - radius).coerceAtLeast(radius))
        val center = Offset(centerX, centerY)

        val circle = Path().apply { addOval(Rect(center, radius)) }
        clipPath(circle) {
            drawCircle(color = Color.White, radius = radius, center = center)
            picture?.let {
                drawImage(
                    image = it,
                    dstOffset = IntOffset((center.x - radius).roundToInt(), (center.y - radius).roundToInt()),
                    dstSize = IntSize(diameter, diameter),
                )
            }
        }
        drawCircle(
            color = Color.Black.copy(alpha = 0.35f),
            radius = radius,
            center = center,
            style = Stroke(width = 3.dp.toPx()),
        )
        drawCircle(
            color = Color.White,
            radius = radius - 1.5.dp.toPx(),
            center = center,
            style = Stroke(width = 1.5.dp.toPx()),
        )
    }
}

private suspend fun Window.copyTo(target: Bitmap, source: android.graphics.Rect): Boolean = suspendCancellableCoroutine { continuation ->
    try {
        PixelCopy.request(
            this,
            source,
            target,
            { result -> if (continuation.isActive) continuation.resume(result == PixelCopy.SUCCESS) },
            Handler(Looper.getMainLooper()),
        )
    } catch (_: IllegalArgumentException) {
        // The window has no surface yet, or is gone.
        continuation.resume(false)
    }
}
