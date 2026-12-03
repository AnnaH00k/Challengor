package tech.hookin.challengor.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.ui.theme.logoPainter

/** Length of the whole splash in milliseconds. */
private const val SPLASH_MILLIS = 2000

/** The spinner part; the rest is the arc turning into the logo. */
private const val SPIN_MILLIS = 1200

/** Spinner speed while loading, in degrees per second. */
private const val SPIN_SPEED = 450f

/**
 * What the splash looks like at [millis] after it started.
 * Pure, so the curve can be checked without drawing.
 */
internal data class SplashFrame(
    /** Start of the arc, in degrees (0 = 3 o'clock, clockwise). */
    val startAngle: Float,
    val sweep: Float,
    val arcAlpha: Float,
    val logoAlpha: Float,
    val logoScale: Float,
)

internal fun splashFrame(millis: Float): SplashFrame {
    val t = millis.coerceIn(0f, SPLASH_MILLIS.toFloat())
    if (t <= SPIN_MILLIS) {
        // A plain loading spinner.
        return SplashFrame(startAngle = 30f + SPIN_SPEED * t / 1000f, sweep = 90f, arcAlpha = 1f, logoAlpha = 0f, logoScale = 0.85f)
    }
    val restSeconds = (SPLASH_MILLIS - SPIN_MILLIS) / 1000f
    val u = (t - SPIN_MILLIS) / (SPLASH_MILLIS - SPIN_MILLIS) // 0..1
    // Slows down to a stop with the same speed it had while spinning, so there is no jump.
    val spun = SPIN_SPEED * SPIN_MILLIS / 1000f
    val angle = spun + SPIN_SPEED * restSeconds * (u - u * u / 2f)
    val eased = 1f - (1f - u) * (1f - u)
    return SplashFrame(
        startAngle = 30f + angle,
        sweep = 90f + 210f * eased,
        arcAlpha = 1f - ((u - 0.6f) / 0.4f).coerceIn(0f, 1f),
        logoAlpha = ((u - 0.3f) / 0.7f).coerceIn(0f, 1f),
        logoScale = 0.85f + 0.15f * eased,
    )
}

/**
 * Welcome animation: an arc spins like a loading spinner, then opens up to a "C" and slows down
 * while the logo fades in over it. Takes about two seconds; a tap skips it. [onFinished] is called once.
 */
@Composable
fun LogoSplash(
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 160.dp,
) {
    val finish by rememberUpdatedState(onFinished)
    var done by remember { mutableStateOf(false) }
    fun end() {
        if (done) return
        done = true
        finish()
    }

    val clock = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        clock.animateTo(SPLASH_MILLIS.toFloat(), tween(SPLASH_MILLIS, easing = LinearEasing))
        end()
    }
    val color = MaterialTheme.colorScheme.primary
    val logo = logoPainter()

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { end() },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(size)) {
            val frame = splashFrame(clock.value)
            val stroke = this.size.minDimension * 0.08f
            val inset = stroke / 2f
            drawArc(
                color = color,
                startAngle = frame.startAngle,
                sweepAngle = frame.sweep,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(this.size.width - stroke, this.size.height - stroke),
                alpha = frame.arcAlpha,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Image(
            painter = logo,
            contentDescription = "Challengor",
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    val frame = splashFrame(clock.value)
                    alpha = frame.logoAlpha
                    scaleX = frame.logoScale
                    scaleY = frame.logoScale
                },
        )
    }
}
