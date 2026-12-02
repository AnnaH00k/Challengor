package tech.hookin.challengor.ui.theme

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import tech.hookin.challengor.resources.Res
import tech.hookin.challengor.resources.theme_ocean
import tech.hookin.challengor.resources.theme_paper

/** Busy backdrops (the animated rainbow, the ocean); [PlainBackdrop] hides these. */
private val DrawnBackdrops = setOf(Backdrop.RAINBOW, Backdrop.OCEAN)

/** Lets a screen ask for a calm page while it is shown, see [PlainBackdrop]. */
@Stable
class BackdropState {
    var plain by mutableStateOf(false)
}

val LocalBackdropState = staticCompositionLocalOf { BackdropState() }

/**
 * Put on a busy screen (e.g. the calendar): while it is shown, the rainbow and the ocean
 * give way to the plain page colour. The paper of the White theme stays.
 */
@Composable
fun PlainBackdrop() {
    val state = LocalBackdropState.current
    DisposableEffect(state) {
        state.plain = true
        onDispose { state.plain = false }
    }
}

/**
 * The page behind every screen: the theme's solid page colour, plus its pattern or photo if it has one.
 * Photos get a see-through layer of the page colour on top, so text on the page stays readable.
 */
@Composable
fun ThemeBackdrop(modifier: Modifier = Modifier) {
    val spec = LocalThemeSpec.current
    val page = spec.pageColor
    val plain = LocalBackdropState.current.plain
    val backdrop = if (plain && spec.backdrop in DrawnBackdrops) Backdrop.NONE else spec.backdrop
    Box(modifier.background(page)) {
        when (backdrop) {
            Backdrop.NONE -> Unit
            Backdrop.RAINBOW -> RainbowFade(page)
            Backdrop.OCEAN -> Photo(Res.drawable.theme_ocean, page, veil = 0.5f)
            Backdrop.PAPER_PHOTO -> Photo(Res.drawable.theme_paper, page, veil = 0.35f)
        }
    }
}

@Composable
private fun Photo(image: DrawableResource, page: Color, veil: Float) {
    Image(
        painter = painterResource(image),
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
    Box(Modifier.fillMaxSize().background(page.copy(alpha = veil)))
}

/** Soft rainbow that slowly turns, under a dark layer so white text stays readable. */
@Composable
private fun RainbowFade(page: Color) {
    val phase by rememberInfiniteTransition().animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 40_000, easing = LinearEasing), RepeatMode.Restart),
    )
    Canvas(Modifier.fillMaxSize()) {
        val colors = List(6) { Color.hsv((phase + it * 60f) % 360f, 0.65f, 0.9f) }
        drawRect(Brush.linearGradient(colors, start = Offset.Zero, end = Offset(size.width, size.height)))
        drawRect(page.copy(alpha = 0.6f))
    }
}
