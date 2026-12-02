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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource
import tech.hookin.challengor.resources.Res
import tech.hookin.challengor.resources.theme_library
import tech.hookin.challengor.resources.theme_paper
import tech.hookin.challengor.resources.theme_whisky
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Backdrops drawn in code or animated; [PlainBackdrop] hides these. */
private val DrawnBackdrops = setOf(Backdrop.RAINBOW, Backdrop.OCEAN, Backdrop.WINTER, Backdrop.FLOWER, Backdrop.WOOD, Backdrop.JUNGLE)

/** Lets a screen ask for a calm page while it is shown, see [PlainBackdrop]. */
@Stable
class BackdropState {
    var plain by mutableStateOf(false)
}

val LocalBackdropState = staticCompositionLocalOf { BackdropState() }

/**
 * Put on a busy screen (e.g. the calendar): while it is shown, drawn and animated backdrops
 * (rainbow, waves, snow, flowers, wood, leaves) give way to the plain page colour. Photos stay.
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
            Backdrop.OCEAN -> Canvas(Modifier.fillMaxSize()) { drawOcean(page) }
            Backdrop.WINTER -> {
                val flakes = remember { scatter(seed = 11, count = 90) }
                Canvas(Modifier.fillMaxSize()) { drawSnow(page, flakes) }
            }
            Backdrop.FLOWER -> {
                val flowers = remember { scatter(seed = 5, count = 34) }
                Canvas(Modifier.fillMaxSize()) { drawFlowers(flowers) }
            }
            Backdrop.WOOD -> Canvas(Modifier.fillMaxSize()) { drawWood(page) }
            Backdrop.JUNGLE -> Canvas(Modifier.fillMaxSize()) { drawJungle(page) }
            Backdrop.LIBRARY_PHOTO -> Photo(Res.drawable.theme_library, page, veil = 0.72f)
            Backdrop.WHISKY_PHOTO -> Photo(Res.drawable.theme_whisky, page, veil = 0.7f)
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

/** Fixed random spots, as fractions of the screen, with a size and an angle each. */
private class Spot(val x: Float, val y: Float, val scale: Float, val angle: Float, val kind: Int)

private fun scatter(seed: Int, count: Int): List<Spot> {
    val random = Random(seed)
    return List(count) {
        Spot(random.nextFloat(), random.nextFloat(), 0.5f + random.nextFloat() * 0.5f, random.nextFloat() * 360f, random.nextInt(3))
    }
}

private fun DrawScope.drawOcean(page: Color) {
    val turquoise = Color(0xFF0F7C86)
    drawRect(Brush.verticalGradient(listOf(lerp(page, Color.Black, 0.25f), page, lerp(page, turquoise, 0.55f))))
    val waveColor = Color(0xFFBFF3F0)
    for (i in 0 until 6) {
        val baseY = size.height * (0.55f + i * 0.08f)
        val amplitude = 10.dp.toPx() + i * 3.dp.toPx()
        val length = size.width / (1.2f + i * 0.3f)
        val path = Path().apply {
            moveTo(0f, baseY)
            var x = 0f
            while (x <= size.width + 8f) {
                lineTo(x, baseY + amplitude * sin((x / length) * 2f * PI.toFloat() + i).toFloat())
                x += 8f
            }
        }
        drawPath(path, waveColor.copy(alpha = 0.05f + i * 0.012f), style = Stroke(width = 2.dp.toPx()))
    }
}

private fun DrawScope.drawSnow(page: Color, flakes: List<Spot>) {
    drawRect(Brush.verticalGradient(listOf(Color.White, page, lerp(page, Color(0xFF9CC3E0), 0.35f))))
    val flakeColor = Color(0xFF9DBEDC)
    flakes.forEach { flake ->
        val center = Offset(flake.x * size.width, flake.y * size.height)
        if (flake.kind == 0) {
            // A six-armed snowflake.
            val arm = 7.dp.toPx() * flake.scale
            rotate(flake.angle, center) {
                for (k in 0 until 6) {
                    val a = k * PI / 3
                    drawLine(
                        flakeColor.copy(alpha = 0.55f),
                        center,
                        Offset(center.x + (arm * cos(a)).toFloat(), center.y + (arm * sin(a)).toFloat()),
                        strokeWidth = 1.2.dp.toPx(),
                    )
                }
            }
        } else {
            drawCircle(flakeColor.copy(alpha = 0.35f), radius = 2.5.dp.toPx() * flake.scale, center = center)
        }
    }
}

private fun DrawScope.drawFlowers(flowers: List<Spot>) {
    val petals = listOf(Color(0xFFF4B6C2), Color(0xFFF9D2BE), Color(0xFFE4B5D9))
    val middle = Color(0xFFF2CF7E)
    flowers.forEach { flower ->
        val center = Offset(flower.x * size.width, flower.y * size.height)
        val radius = 15.dp.toPx() * flower.scale
        rotate(flower.angle, center) {
            for (k in 0 until 5) {
                val a = k * 2 * PI / 5
                drawCircle(
                    petals[flower.kind].copy(alpha = 0.6f),
                    radius = radius * 0.55f,
                    center = Offset(center.x + (radius * 0.6f * cos(a)).toFloat(), center.y + (radius * 0.6f * sin(a)).toFloat()),
                )
            }
        }
        drawCircle(middle.copy(alpha = 0.8f), radius = radius * 0.3f, center = center)
    }
}

private fun DrawScope.drawWood(page: Color) {
    val plank = 78.dp.toPx()
    val random = Random(3)
    var x = 0f
    while (x < size.width) {
        val tone = if (random.nextBoolean()) lerp(page, Color.Black, random.nextFloat() * 0.12f)
        else lerp(page, Color(0xFFB07A4A), random.nextFloat() * 0.2f)
        drawRect(tone, topLeft = Offset(x, 0f), size = Size(plank, size.height))
        // Grain: long wavy lines along the plank.
        repeat(9) { line ->
            val lineX = x + plank * (line + 0.5f) / 9f
            val wave = 2.dp.toPx() + random.nextFloat() * 4.dp.toPx()
            val length = 120.dp.toPx() + random.nextFloat() * 160.dp.toPx()
            val shift = random.nextFloat() * 6f
            val path = Path().apply {
                moveTo(lineX, 0f)
                var y = 0f
                while (y <= size.height + 10f) {
                    lineTo(lineX + wave * sin(y / length * 2f * PI.toFloat() + shift), y)
                    y += 10f
                }
            }
            drawPath(path, Color.Black.copy(alpha = 0.07f + random.nextFloat() * 0.06f), style = Stroke(width = 1.dp.toPx()))
        }
        // A knot now and then.
        if (random.nextInt(3) == 0) {
            val knot = Offset(x + plank * (0.3f + random.nextFloat() * 0.4f), random.nextFloat() * size.height)
            for (ring in 1..4) {
                drawOval(
                    Color.Black.copy(alpha = 0.08f),
                    topLeft = Offset(knot.x - ring * 3.dp.toPx(), knot.y - ring * 7.dp.toPx()),
                    size = Size(ring * 6.dp.toPx(), ring * 14.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
        }
        drawLine(Color.Black.copy(alpha = 0.35f), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.5.dp.toPx())
        x += plank
    }
}

/** Big tropical leaves reaching in from the edges, with the middle of the page left calm. */
private fun DrawScope.drawJungle(page: Color) {
    drawRect(Brush.radialGradient(listOf(lerp(page, Color(0xFF2E6B3A), 0.35f), page), radius = size.maxDimension * 0.7f))
    val greens = listOf(Color(0xFF1E5631), Color(0xFF2E7D45), Color(0xFF3F9152), Color(0xFF256B3A))
    val unit = minOf(size.width, size.height)
    // (x, y as fractions of the screen, angle pointing into the screen, size, monstera or palm)
    val leaves = listOf(
        Triple(Offset(-0.05f, -0.03f), 35f, 0.55f) to true,
        Triple(Offset(1.05f, 0.02f), 145f, 0.5f) to false,
        Triple(Offset(-0.08f, 0.45f), 5f, 0.45f) to false,
        Triple(Offset(1.06f, 0.55f), 190f, 0.55f) to true,
        Triple(Offset(0.0f, 1.04f), -40f, 0.6f) to true,
        Triple(Offset(1.02f, 1.05f), 220f, 0.5f) to false,
        Triple(Offset(0.55f, 1.08f), -95f, 0.4f) to false,
        Triple(Offset(0.45f, -0.06f), 95f, 0.35f) to true,
    )
    leaves.forEachIndexed { index, (place, monstera) ->
        val (at, angle, scale) = place
        val base = Offset(at.x * size.width, at.y * size.height)
        val length = unit * scale
        val green = greens[index % greens.size]
        rotate(angle, base) {
            translate(base.x, base.y) {
                if (monstera) drawMonstera(length, green, page) else drawPalm(length, green)
            }
        }
    }
    // Keep the leaves in the background.
    drawRect(page.copy(alpha = 0.3f))
}

/** A monstera leaf pointing along +x from the origin, with its typical slits and holes. */
private fun DrawScope.drawMonstera(length: Float, color: Color, page: Color) {
    val half = length * 0.42f
    val leaf = Path().apply {
        moveTo(0f, 0f)
        cubicTo(length * 0.2f, -half * 1.3f, length * 0.85f, -half, length, 0f)
        cubicTo(length * 0.85f, half, length * 0.2f, half * 1.3f, 0f, 0f)
        close()
    }
    drawPath(leaf, color)
    val cut = page.copy(alpha = 0.85f)
    for (i in 1..4) {
        val x = length * (0.18f + i * 0.16f)
        for (side in listOf(-1f, 1f)) {
            // Slits from the edge towards the middle.
            drawLine(cut, Offset(x, side * half * 0.25f), Offset(x + length * 0.08f, side * half * 0.95f), strokeWidth = length * 0.022f)
            // Small holes between them.
            drawOval(cut, topLeft = Offset(x - length * 0.07f, side * half * 0.4f - length * 0.018f), size = Size(length * 0.05f, length * 0.036f))
        }
    }
    drawLine(lerp(color, Color.Black, 0.35f), Offset.Zero, Offset(length * 0.95f, 0f), strokeWidth = length * 0.012f)
}

/** A palm frond along +x from the origin: a curved stem with narrow leaflets on both sides. */
private fun DrawScope.drawPalm(length: Float, color: Color) {
    val stemColor = lerp(color, Color.Black, 0.3f)
    fun stemAt(t: Float) = Offset(length * t, -length * 0.12f * sin(t * PI.toFloat()))
    val stem = Path().apply {
        moveTo(0f, 0f)
        var t = 0f
        while (t <= 1f) {
            val p = stemAt(t); lineTo(p.x, p.y); t += 0.05f
        }
    }
    drawPath(stem, stemColor, style = Stroke(width = length * 0.015f))
    val count = 16
    for (i in 1..count) {
        val t = i / (count + 1f)
        val start = stemAt(t)
        val leaflet = length * 0.38f * sin(t * PI.toFloat()).coerceAtLeast(0.35f)
        for (side in listOf(-1f, 1f)) {
            val tip = Offset(start.x + leaflet * 0.55f, start.y + side * leaflet)
            val path = Path().apply {
                moveTo(start.x, start.y)
                quadraticTo(start.x + leaflet * 0.45f, start.y + side * leaflet * 0.4f, tip.x, tip.y)
                quadraticTo(start.x + leaflet * 0.2f, start.y + side * leaflet * 0.5f, start.x + length * 0.03f, start.y)
                close()
            }
            drawPath(path, color)
        }
    }
}
