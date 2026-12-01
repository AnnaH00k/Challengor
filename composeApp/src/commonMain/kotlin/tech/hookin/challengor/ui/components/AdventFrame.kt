package tech.hookin.challengor.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.model.Challenge
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Wire = Color(0xFF8A6A2E)
// Warm golden fairy lights, not a colourful string.
private val BulbColors = listOf(Color(0xFFFFD98A), Color(0xFFFFE7B0), Color(0xFFF5C451))
private val Leaf = Color(0xFF4E8A3A)
private val LeafVein = Color(0xFF2F5E22)
private val Berry = Color(0xFFFBFAF5)
private val BerryEdge = Color(0xFFB8BCA8)
private const val ALPHA = 0.85f
private const val TAU = (2 * PI).toFloat()

/**
 * Festive overlay for advent challenge cards: a golden fairy-light string along the rounded border
 * and a sprig of mistletoe in the top-start corner.
 * Draw-only, so it never takes clicks.
 */
/** Whether [this] is an advent challenge: one with the #advent topic. */
val Challenge.isAdvent: Boolean get() = topics.any { it.equals("advent", ignoreCase = true) }

/** [adventFrame] for advent challenges, nothing for the rest. */
@Composable
fun Modifier.adventFrameIf(challenge: Challenge, shape: Shape = CardDefaults.shape): Modifier =
    if (challenge.isAdvent) adventFrame(shape) else this

@Composable
fun Modifier.adventFrame(shape: Shape): Modifier {
    val twinkle by rememberInfiniteTransition(label = "advent").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(6000, easing = LinearEasing)),
        label = "twinkle",
    )
    return drawWithContent {
        drawContent()
        // The mistletoe follows the layout direction: top-start.
        val mirror = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
        scale(mirror, 1f) {
            drawLights(shape, twinkle)
            drawMistletoe(Offset(7.dp.toPx(), 7.dp.toPx()))
        }
    }
}

private fun DrawScope.drawLights(shape: Shape, twinkle: Float) {
    val inset = 3.5.dp.toPx()
    val outline = shape.createOutline(size, layoutDirection, this)
    val radius = ((outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 12.dp.toPx()) - inset
    val wire = Path().apply {
        addRoundRect(
            RoundRect(
                inset, inset, size.width - inset, size.height - inset,
                CornerRadius(radius.coerceAtLeast(0f)),
            ),
        )
    }
    drawPath(wire, Wire.copy(alpha = 0.4f), style = Stroke(width = 0.8.dp.toPx()))

    val measure = PathMeasure().apply { setPath(wire, false) }
    val spacing = 24.dp.toPx()
    val count = (measure.length / spacing).toInt().coerceAtLeast(1)
    val step = measure.length / count
    val keepClear = 26.dp.toPx() // around the mistletoe corner
    val bulb = 2.dp.toPx()
    val glow = 6.dp.toPx()
    for (i in 0 until count) {
        val p = measure.getPosition(i * step + step / 2)
        val nearStart = p.x < keepClear && p.y < keepClear
        if (nearStart) continue
        val color = BulbColors[i % BulbColors.size]
        // Each bulb breathes on its own phase: slow, soft, never fully off.
        val light = 0.55f + 0.45f * (0.5f + 0.5f * sin(TAU * (twinkle + i * 0.37f)))
        drawCircle(
            Brush.radialGradient(
                listOf(color.copy(alpha = 0.4f * light), color.copy(alpha = 0f)),
                center = p,
                radius = glow,
            ),
            radius = glow,
            center = p,
        )
        drawCircle(color.copy(alpha = ALPHA * (0.7f + 0.3f * light)), radius = bulb, center = p)
        drawCircle(Color.White.copy(alpha = 0.5f * light), radius = bulb * 0.4f, center = p - Offset(bulb * 0.3f, bulb * 0.3f))
    }
}

/** A pointed leaf from [base] towards [angle] (radians). */
private fun leafPath(base: Offset, angle: Float, length: Float, width: Float): Path {
    val dir = Offset(cos(angle), sin(angle))
    val normal = Offset(-dir.y, dir.x)
    val tip = base + dir * length
    val mid = base + dir * (length * 0.5f)
    return Path().apply {
        moveTo(base.x, base.y)
        val c1 = mid + normal * width
        val c2 = mid - normal * width
        quadraticTo(c1.x, c1.y, tip.x, tip.y)
        quadraticTo(c2.x, c2.y, base.x, base.y)
        close()
    }
}

private fun DrawScope.drawMistletoe(at: Offset) {
    val length = 13.dp.toPx()
    val width = 4.dp.toPx()
    // Two leaves tucked along the top and start edges, berries at the corner.
    listOf(0.18f, PI.toFloat() / 2f - 0.18f).forEach { angle ->
        val path = leafPath(at, angle, length, width)
        drawPath(path, Leaf.copy(alpha = ALPHA))
        val tip = at + Offset(cos(angle), sin(angle)) * (length * 0.8f)
        drawLine(LeafVein.copy(alpha = 0.6f), at, tip, strokeWidth = 0.6.dp.toPx())
    }
    val r = 2.dp.toPx()
    listOf(Offset(1.5f, 1.5f), Offset(4.5f, 0.5f), Offset(0.5f, 4.5f)).forEach { (x, y) ->
        val c = at + Offset(x.dp.toPx(), y.dp.toPx())
        drawCircle(Berry.copy(alpha = 0.95f), radius = r, center = c)
        drawCircle(BerryEdge.copy(alpha = 0.8f), radius = r, center = c, style = Stroke(0.6.dp.toPx()))
        drawCircle(BerryEdge.copy(alpha = 0.9f), radius = r * 0.22f, center = c + Offset(r * 0.35f, r * 0.35f))
    }
}
