package tech.hookin.challengor.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Shared snow of the dashboard: a screen turns it on with [active], and cards that snow should
 * land on report their bounds (in root coordinates) as [obstacles].
 */
@Stable
class SnowState {
    var active by mutableStateOf(false)
    var color by mutableStateOf(Color.White)
    val obstacles = mutableStateMapOf<Any, Rect>()
}

val LocalSnow = staticCompositionLocalOf<SnowState?> { null }

/** Makes this element something snow lands on and bounces off, while it snows. */
@Composable
fun Modifier.snowObstacle(): Modifier {
    val snow = LocalSnow.current ?: return this
    if (!snow.active) return this
    val key = remember { Any() }
    DisposableEffect(snow, key) { onDispose { snow.obstacles.remove(key) } }
    return onGloballyPositioned { snow.obstacles[key] = it.boundsInRoot() }
}

private const val TAU = (2 * PI).toFloat()

/** Flakes in plain arrays (root pixels); the canvas redraws them every frame. */
private class Flakes(count: Int) {
    val rnd = Random(24)
    val x = FloatArray(count)
    val y = FloatArray(count)
    val vx = FloatArray(count)
    val vy = FloatArray(count)
    val depth = FloatArray(count) { rnd.nextFloat() } // 0 = far, 1 = near
    val phase = FloatArray(count) { rnd.nextFloat() * TAU }
    var placed = false
    var lastT = -1f
}

/**
 * Snow over the whole screen, from the very top. Flakes fall at their own pace, sway gently and
 * bounce softly off the top of [SnowState.obstacles], then slide off their edge. Draw-only: taps go through.
 */
@Composable
fun Snowfall(state: SnowState, modifier: Modifier = Modifier, flakeCount: Int = 70) {
    val flakes = remember(flakeCount) { Flakes(flakeCount) }
    var frame by remember { mutableLongStateOf(0L) }
    val time = remember { floatArrayOf(0f) }
    LaunchedEffect(flakes) {
        var last = withFrameNanos { it }
        while (true) withFrameNanos { now ->
            time[0] += ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            frame = now
        }
    }
    Canvas(modifier) {
        frame // redraw every frame
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        val f = flakes
        val n = f.x.size
        if (!f.placed) {
            for (i in 0 until n) {
                f.x[i] = f.rnd.nextFloat() * w
                f.y[i] = f.rnd.nextFloat() * h
                f.vy[i] = 0f
            }
            f.placed = true
        }
        val t = time[0]
        // Each draw advances the flakes by the time since the last draw.
        val dt = if (f.lastT < 0f) 0f else (t - f.lastT).coerceIn(0f, 0.05f)
        f.lastT = t
        val obstacles = state.obstacles.values.toList()
        val gravity = 140f * density
        for (i in 0 until n) {
            val d = f.depth[i]
            val r = (1.2f + d * 2.8f) * density
            val terminal = (28f + d * 48f) * density
            val prevY = f.y[i]
            // Fall towards the flake's own top speed, sway with a gentle breeze, damp sideways speed.
            f.vy[i] = (f.vy[i] + gravity * dt).coerceAtMost(terminal)
            val breeze = sin(t * (0.6f + d * 0.4f) + f.phase[i]) * (10f + d * 8f) * density
            f.vx[i] += (breeze - f.vx[i]) * (1.5f * dt)
            f.x[i] += f.vx[i] * dt
            f.y[i] += f.vy[i] * dt

            for (rect in obstacles) {
                if (f.x[i] < rect.left || f.x[i] > rect.right) continue
                val top = rect.top - r
                if (f.y[i] < top || f.y[i] > rect.bottom) continue
                // Landed from above: a soft bounce, nudged towards the nearer edge so it slides off.
                // Caught inside (e.g. while the list scrolls): put it back on top.
                f.y[i] = top
                if (prevY <= top + 1f && f.vy[i] > 0f) {
                    f.vy[i] = if (f.vy[i] > 18f * density) -f.vy[i] * 0.3f else 0f
                } else if (f.vy[i] > 0f) {
                    f.vy[i] = 0f
                }
                val toLeft = f.x[i] - rect.left < rect.right - f.x[i]
                val push = (24f + d * 16f) * density
                f.vx[i] += (if (toLeft) -push else push) * dt * 4f
                break
            }

            if (f.y[i] > h + 2 * r || f.x[i] < -20 * r || f.x[i] > w + 20 * r) {
                f.x[i] = f.rnd.nextFloat() * w
                f.y[i] = -2 * r
                f.vx[i] = 0f
                f.vy[i] = terminal * 0.5f
            }

            val alpha = 0.25f + d * 0.35f
            val center = Offset(f.x[i], f.y[i])
            val glow = r * 1.6f
            drawCircle(
                brush = Brush.radialGradient(
                    0f to state.color.copy(alpha = alpha),
                    0.55f to state.color.copy(alpha = alpha * 0.6f),
                    1f to state.color.copy(alpha = 0f),
                    center = center,
                    radius = glow,
                ),
                radius = glow,
                center = center,
            )
        }
    }
}
