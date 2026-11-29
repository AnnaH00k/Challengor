package tech.hookin.challengor.ui.components.focus

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min

/** Colors of the flap cards, like an old airport departure board. */
data class SplitFlapColors(
    val card: Color = Color(0xFF1E1E1E),
    val text: Color = Color(0xFFF2F0E6),
    val hinge: Color = Color(0xFF000000),
)

/** How long one flip takes: the top half falls, then the bottom half lands. */
private const val FLIP_MILLIS = 420

/**
 * A row of split-flap cards showing [text], e.g. "01:24:07". Digits flip when they change;
 * other characters (the colons) are drawn as two dots between the cards. Fills the available width,
 * up to [maxCardWidth] per card.
 */
@Composable
fun SplitFlapDisplay(
    text: String,
    modifier: Modifier = Modifier,
    colors: SplitFlapColors = SplitFlapColors(),
    maxCardWidth: Dp = 84.dp,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val cards = text.count { it.isLetterOrDigit() }
        val layout = splitFlapLayout(maxWidth, cards, separators = text.length - cards, maxCardWidth)
        Row(horizontalArrangement = Arrangement.spacedBy(layout.gap), verticalAlignment = Alignment.CenterVertically) {
            text.forEachIndexed { index, char ->
                if (char.isLetterOrDigit()) {
                    // Keyed by position, so each card keeps its own flip state.
                    androidx.compose.runtime.key(index) {
                        SplitFlapCard(char, Modifier.size(layout.cardWidth, layout.cardHeight), colors)
                    }
                } else {
                    // Drawn as two dots sized to the slot, so the colon never spills under the cards.
                    val dotColor = colors.text
                    Canvas(Modifier.size(layout.separatorWidth, layout.cardHeight)) {
                        val radius = layout.dotSize.toPx() / 2
                        val x = size.width / 2
                        drawCircle(dotColor, radius, Offset(x, size.height * 0.36f))
                        drawCircle(dotColor, radius, Offset(x, size.height * 0.64f))
                    }
                }
            }
        }
    }
}

/** The sizes of one [SplitFlapDisplay]: cards, the separator (colon) slots, its dots and the gaps. */
data class SplitFlapLayout(
    val cardWidth: Dp,
    val cardHeight: Dp,
    val separatorWidth: Dp,
    val dotSize: Dp,
    val gap: Dp,
) {
    /** The width of a row with [cards] cards and [separators] separators. */
    fun totalWidth(cards: Int, separators: Int): Dp {
        val gaps = (cards + separators - 1).coerceAtLeast(0)
        return cardWidth * cards + separatorWidth * separators + gap * gaps
    }
}

private const val CARD_ASPECT = 1.45f
private const val SEPARATOR_RATIO = 0.4f
private const val DOT_RATIO = 0.15f
private const val GAP_RATIO = 0.08f
private val MinGap = 4.dp

/**
 * The largest cards (up to [maxCardWidth]) for which [cards] cards and [separators] separator
 * slots, with a gap between all of them, fit into [available]. Separators are 0.4 of a card wide
 * and the gap is 0.08 of a card, at least 4dp.
 */
fun splitFlapLayout(available: Dp, cards: Int, separators: Int, maxCardWidth: Dp): SplitFlapLayout {
    val units = cards + separators * SEPARATOR_RATIO
    val gaps = (cards + separators - 1).coerceAtLeast(0)
    // The gap is either the scaled gap or the 4dp floor; the card has to fit with both.
    val withScaledGap = available / (units + gaps * GAP_RATIO)
    val withMinGap = (available - MinGap * gaps) / units
    val cardWidth = min(maxCardWidth, min(withScaledGap, withMinGap)).coerceAtLeast(0.dp)
    return SplitFlapLayout(
        cardWidth = cardWidth,
        cardHeight = cardWidth * CARD_ASPECT,
        separatorWidth = cardWidth * SEPARATOR_RATIO,
        dotSize = cardWidth * DOT_RATIO,
        gap = max(MinGap, cardWidth * GAP_RATIO),
    )
}

/**
 * One card. When [char] changes, the upper half with the old character folds down around the
 * hinge, revealing the new character's upper half behind it; then the lower half with the new
 * character falls into place over the old lower half.
 */
@Composable
fun SplitFlapCard(char: Char, modifier: Modifier = Modifier, colors: SplitFlapColors = SplitFlapColors()) {
    var shown by remember { mutableStateOf(char) }
    var previous by remember { mutableStateOf(char) }
    val progress = remember { Animatable(1f) }

    LaunchedEffect(char) {
        if (char == shown) return@LaunchedEffect
        previous = shown
        shown = char
        progress.snapTo(0f)
        progress.animateTo(0.5f, tween(FLIP_MILLIS / 2, easing = FastOutLinearInEasing))
        progress.animateTo(1f, tween(FLIP_MILLIS / 2, easing = LinearOutSlowInEasing))
    }

    BoxWithConstraints(modifier) {
        val height = maxHeight
        val density = LocalDensity.current
        val style = flapTextStyle(height, colors.text)
        val p = progress.value
        val shape = RoundedCornerShape(height * 0.08f)

        Box(Modifier.fillMaxSize().clip(shape)) {
            // Behind the flap: the new top half and, until the flap has landed, the old bottom half.
            Half(shown, top = true, height, colors, style)
            Half(if (p < 1f) previous else shown, top = false, height, colors, style)

            if (p < 0.5f) {
                // The old top half folding down towards the viewer, darkening as it tilts.
                val angle = -180f * p
                Half(
                    previous, top = true, height, colors, style,
                    Modifier.graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 1f)
                        rotationX = angle
                        cameraDistance = 12f * density.density
                    },
                    shade = p * 1.2f,
                )
            } else if (p < 1f) {
                // The new bottom half landing, still a little in shadow.
                val angle = 180f * (1f - p)
                Half(
                    shown, top = false, height, colors, style,
                    Modifier.graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        rotationX = angle
                        cameraDistance = 12f * density.density
                    },
                    shade = (1f - p) * 0.8f,
                )
            }
            // The hinge line between the halves.
            Box(
                Modifier.fillMaxWidth().height(maxOf(1.dp, height * 0.015f))
                    .align(Alignment.Center)
                    .background(colors.hinge.copy(alpha = 0.7f)),
            )
        }
    }
}

/** The upper or lower half of a card showing [char]; the glyph is drawn full size and clipped. */
@Composable
private fun Half(
    char: Char,
    top: Boolean,
    cardHeight: Dp,
    colors: SplitFlapColors,
    style: TextStyle,
    modifier: Modifier = Modifier,
    shade: Float = 0f,
) {
    Box(
        modifier = Modifier.fillMaxSize().wrapContentHeight(if (top) Alignment.Top else Alignment.Bottom),
    ) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .height(cardHeight / 2)
                .clipToBounds()
                .background(if (top) colors.card else colors.card.darken(0.06f))
                .drawWithContent {
                    drawContent()
                    if (shade > 0f) drawRect(Color.Black.copy(alpha = shade.coerceIn(0f, 0.6f)))
                },
        ) {
            Text(
                text = char.toString(),
                style = style,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .wrapContentHeight(if (top) Alignment.Top else Alignment.Bottom, unbounded = true)
                    .height(cardHeight)
                    .wrapContentHeight(Alignment.CenterVertically),
            )
        }
    }
}

@Composable
private fun flapTextStyle(cardHeight: Dp, color: Color): TextStyle {
    val fontSize = with(LocalDensity.current) { (cardHeight * 0.72f).toSp() }
    return TextStyle(
        color = color,
        fontSize = fontSize,
        lineHeight = fontSize,
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Bold,
    )
}

private fun Color.darken(by: Float) = Color(red * (1 - by), green * (1 - by), blue * (1 - by), alpha)
