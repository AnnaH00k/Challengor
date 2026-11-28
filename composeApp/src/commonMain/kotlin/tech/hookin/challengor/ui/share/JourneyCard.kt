package tech.hookin.challengor.ui.share

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import tech.hookin.challengor.domain.DayOutcome
import tech.hookin.challengor.ui.utils.long
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The share image of a whole challenge so far: a photo grid sampled over the run, "Day 1 → 12",
 * the progress and a dot per day showing how each day went.
 *
 * Laid out in image pixels like [ShareCard]: inside, 1.dp = 1.sp = 1 pixel of the [format]'s size.
 * [photos] are the decoded images of [JourneyCardData.photos]; without photos the dot grid
 * becomes the main picture.
 */
@Composable
fun JourneyCard(
    data: JourneyCardData,
    format: ShareFormat,
    modifier: Modifier = Modifier,
    style: ShareCardStyle = ShareCardStyle.FOREST,
    photos: List<ImageBitmap> = emptyList(),
) {
    val colors = style.colors
    CompositionLocalProvider(LocalDensity provides Density(1f, 1f)) {
        Box(
            modifier
                .size(format.widthPx.dp, format.heightPx.dp)
                .background(colors.background),
        ) {
            val shown = photos.take(MAX_JOURNEY_PHOTOS)
            when (format) {
                ShareFormat.STORY ->
                    if (shown.isEmpty()) JourneyStoryTypographic(data, style) else JourneyStoryWithPhotos(data, style, shown)
                ShareFormat.SQUARE ->
                    if (shown.isEmpty()) JourneySquareTypographic(data, style) else JourneySquareWithPhotos(data, style, shown)
            }
        }
    }
}

// ---- Layouts -------------------------------------------------------------------------------

/** 9:16 with photos: the journey at the bottom, the photo grid filling the space above it. */
@Composable
private fun JourneyStoryWithPhotos(data: JourneyCardData, style: ShareCardStyle, photos: List<ImageBitmap>) {
    val colors = style.colors
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            PhotoRows(photos, STORY_ROWS, gap = 8, Modifier.fillMaxSize())
            // Lets the photos melt into the page instead of ending in a hard line.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(160.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, colors.background))),
            )
        }
        Column(Modifier.fillMaxWidth().padding(start = 96.dp, end = 96.dp, top = 16.dp, bottom = 88.dp)) {
            Since(data, colors, size = 28.sp)
            Spacer(Modifier.height(16.dp))
            JourneyHeadline(data, colors, size = 128.sp)
            Spacer(Modifier.height(8.dp))
            Title(data.challengeTitle, colors, size = 52.sp, maxLines = 2)
            Spacer(Modifier.height(40.dp))
            Bar(data.fraction, colors)
            Spacer(Modifier.height(20.dp))
            JourneyStats(data, colors, size = 30.sp)
            Spacer(Modifier.height(44.dp))
            DotGrid(data.outcomes, colors, maxPitch = 56, Modifier.heightIn(max = 360.dp))
            data.note?.let {
                Spacer(Modifier.height(44.dp))
                Quote(it, colors, size = 38.sp, maxLines = 2)
            }
            Spacer(Modifier.height(80.dp))
            Footer(style, logoSize = 72)
        }
    }
}

/** 9:16 without photos: a poster around a large dot grid. */
@Composable
private fun JourneyStoryTypographic(data: JourneyCardData, style: ShareCardStyle) {
    val colors = style.colors
    Column(Modifier.fillMaxSize().padding(start = 96.dp, end = 96.dp, top = 140.dp, bottom = 88.dp)) {
        Since(data, colors, size = 30.sp)
        Spacer(Modifier.weight(1f))
        JourneyHeadline(data, colors, size = 160.sp)
        Spacer(Modifier.height(12.dp))
        Title(data.challengeTitle, colors, size = 68.sp, maxLines = 3)
        Spacer(Modifier.height(48.dp))
        Bar(data.fraction, colors)
        Spacer(Modifier.height(24.dp))
        JourneyStats(data, colors, size = 34.sp)
        Spacer(Modifier.height(80.dp))
        DotGrid(data.outcomes, colors, maxPitch = 80, Modifier.heightIn(max = if (data.note != null) 420.dp else 560.dp))
        data.note?.let {
            Spacer(Modifier.height(80.dp))
            Quote(it, colors, size = 44.sp, maxLines = 4)
        }
        Spacer(Modifier.weight(1f))
        Footer(style, logoSize = 72)
    }
}

/** 1:1 with photos: the photo grid on the left half, the journey on the right. */
@Composable
private fun JourneySquareWithPhotos(data: JourneyCardData, style: ShareCardStyle, photos: List<ImageBitmap>) {
    val colors = style.colors
    Row(Modifier.fillMaxSize()) {
        PhotoRows(photos, SQUARE_ROWS, gap = 6, Modifier.width(520.dp).fillMaxHeight())
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 64.dp, end = 64.dp, top = 80.dp, bottom = 64.dp)) {
            Column(Modifier.weight(1f)) {
                Since(data, colors, size = 22.sp)
                Spacer(Modifier.height(14.dp))
                JourneyHeadline(data, colors, size = 76.sp)
                Spacer(Modifier.height(6.dp))
                Title(data.challengeTitle, colors, size = 38.sp, maxLines = 2)
                Spacer(Modifier.height(32.dp))
                Bar(data.fraction, colors)
                Spacer(Modifier.height(16.dp))
                JourneyStats(data, colors, size = 22.sp, stacked = true)
                Spacer(Modifier.height(32.dp))
                DotGrid(data.outcomes, colors, maxPitch = 40, Modifier.weight(1f, fill = false))
                data.note?.let {
                    Spacer(Modifier.height(32.dp))
                    Quote(it, colors, size = 26.sp, maxLines = 3)
                }
            }
            Spacer(Modifier.height(32.dp))
            Footer(style, logoSize = 56)
        }
    }
}

/** 1:1 without photos: the journey on the left, a large dot grid beside it. */
@Composable
private fun JourneySquareTypographic(data: JourneyCardData, style: ShareCardStyle) {
    val colors = style.colors
    Column(Modifier.fillMaxSize().padding(start = 96.dp, end = 96.dp, top = 96.dp, bottom = 80.dp)) {
        Column(Modifier.weight(1f)) {
            Since(data, colors, size = 26.sp)
            Spacer(Modifier.height(20.dp))
            JourneyHeadline(data, colors, size = 120.sp)
            Spacer(Modifier.height(8.dp))
            Title(data.challengeTitle, colors, size = 52.sp, maxLines = 2)
            Spacer(Modifier.height(36.dp))
            Bar(data.fraction, colors)
            Spacer(Modifier.height(20.dp))
            JourneyStats(data, colors, size = 28.sp)
            Spacer(Modifier.height(48.dp))
            DotGrid(data.outcomes, colors, maxPitch = 64, Modifier.weight(1f, fill = false))
            data.note?.let {
                Spacer(Modifier.height(44.dp))
                Quote(it, colors, size = 32.sp, maxLines = 2)
            }
        }
        Spacer(Modifier.height(40.dp))
        Footer(style, logoSize = 64)
    }
}

// ---- Pieces --------------------------------------------------------------------------------

/** Small spaced capitals above the headline, e.g. `SINCE NOV 1, 2026`. */
@Composable
private fun Since(data: JourneyCardData, colors: CardColors, size: TextUnit) {
    Text(
        "SINCE ${data.startDate.long().uppercase()}",
        style = TextStyle(color = colors.muted, fontSize = size, fontWeight = FontWeight.Medium, letterSpacing = 0.22.em),
        maxLines = 1,
    )
}

/**
 * "Day 1 → 12 / 30", the run big and the total quiet; just "Day 1 / 30" on the first day.
 * Long numbers shrink the type a little so it stays on one line.
 */
@Composable
private fun JourneyHeadline(data: JourneyCardData, colors: CardColors, size: TextUnit) {
    val run = if (data.currentDay > 1) "1 → ${data.currentDay}" else "1"
    val digits = data.currentDay.toString().length + data.totalDays.toString().length
    val fitted = size * min(1f, 4f / max(4, digits))
    val text = buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.Light)) { append("Day ") }
        append(run)
        withStyle(SpanStyle(color = colors.muted, fontSize = fitted * 0.4f, fontWeight = FontWeight.Light)) {
            append("  / ${data.totalDays}")
        }
    }
    Text(
        text,
        style = TextStyle(
            color = colors.content,
            fontSize = fitted,
            lineHeight = fitted * 1.05f,
            fontWeight = FontWeight.Normal,
            letterSpacing = (-0.03).em,
        ),
        maxLines = 1,
        softWrap = false,
    )
}

/** A hairline bar of the share done. */
@Composable
private fun Bar(fraction: Float, colors: CardColors) {
    Box(Modifier.fillMaxWidth().height(4.dp).background(colors.track)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(colors.content))
    }
}

/**
 * "38% complete • 7-day streak • 9 days on time", leaving out what is zero. [stacked] puts the
 * percentage on a line of its own, for narrow columns.
 */
@Composable
private fun JourneyStats(data: JourneyCardData, colors: CardColors, size: TextUnit, stacked: Boolean = false) {
    val parts = listOfNotNull(
        "${data.percent}% complete",
        data.streak.takeIf { it > 0 }?.let { "$it-day streak" },
        data.onTimeDays.takeIf { it > 0 }?.let { if (it == 1) "1 day on time" else "$it days on time" },
    )
    val text = buildAnnotatedString {
        parts.forEachIndexed { i, part ->
            when {
                i == 0 -> Unit
                i == 1 && stacked -> append("\n")
                else -> withStyle(SpanStyle(color = colors.accent)) { append("   •   ") }
            }
            append(part)
        }
    }
    Text(
        text,
        style = TextStyle(color = colors.muted, fontSize = size, lineHeight = size * 1.5f, letterSpacing = 0.02.em),
        maxLines = if (stacked) 2 else 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * One dot per day of the window in rows of 10 to 15: filled = on time, half filled = spread or
 * partly done, ring = missed, rust ring = today still open, faint = upcoming, tiny = rest day.
 * The dots grow up to [maxPitch] pixels per day and shrink so the grid fits the space it is given.
 */
@Composable
private fun DotGrid(outcomes: List<DayOutcome>, colors: CardColors, maxPitch: Int, modifier: Modifier = Modifier) {
    if (outcomes.isEmpty()) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() else Float.MAX_VALUE
        val layout = dotLayout(outcomes.size, constraints.maxWidth.toFloat(), height, maxPitch.toFloat())
        val rows = ceil(outcomes.size / layout.columns.toFloat()).toInt()
        Canvas(Modifier.size((layout.columns * layout.pitch).dp, (rows * layout.pitch).dp)) {
            val radius = layout.pitch * DOT_SHARE / 2
            outcomes.forEachIndexed { i, outcome ->
                val center = Offset(
                    (i % layout.columns + 0.5f) * layout.pitch,
                    (i / layout.columns + 0.5f) * layout.pitch,
                )
                drawDay(outcome, center, radius, colors)
            }
        }
    }
}

private const val DOT_SHARE = 0.66f

private class DotLayout(val columns: Int, val pitch: Float)

/**
 * Picks the column count (10–15, more for very long challenges, all in one row up to 15 days)
 * that gives the largest dots within [width] × [height], preferring full rows.
 */
private fun dotLayout(count: Int, width: Float, height: Float, maxPitch: Float): DotLayout {
    if (count <= 15) return DotLayout(count, min(maxPitch, min(width / count, height)))
    val widest = if (count > 150) 25 else 15
    return (10..widest)
        .map { columns ->
            val rows = ceil(count / columns.toFloat()).toInt()
            DotLayout(columns, min(maxPitch, min(width / columns, height / rows)))
        }
        // Largest dots first; among equals the fewest empty places at the end, then the fewest columns.
        .sortedWith(
            compareByDescending<DotLayout> { it.pitch }
                .thenBy { (it.columns - count % it.columns) % it.columns }
                .thenBy { it.columns },
        )
        .first()
}

private fun DrawScope.drawDay(outcome: DayOutcome, center: Offset, radius: Float, colors: CardColors) {
    val stroke = max(1.5f, radius * 0.22f)
    val ring = radius - stroke / 2
    fun halfFilled(fill: Color) {
        drawCircle(colors.content, ring, center, style = Stroke(stroke))
        drawArc(
            fill,
            startAngle = 90f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(center.x - radius, center.y - radius),
            size = Size(radius * 2, radius * 2),
        )
    }
    when (outcome) {
        DayOutcome.ON_TIME -> drawCircle(colors.content, radius, center)
        DayOutcome.SPREAD -> halfFilled(colors.content)
        DayOutcome.PARTLY_DONE -> halfFilled(colors.muted)
        DayOutcome.MISSED -> drawCircle(colors.muted, ring, center, style = Stroke(stroke))
        DayOutcome.OPEN -> drawCircle(colors.accent, ring, center, style = Stroke(stroke))
        DayOutcome.UPCOMING -> drawCircle(colors.track, radius, center)
        DayOutcome.REST -> drawCircle(colors.muted, radius * 0.28f, center)
    }
}

/** Photos per row of the story grid: one big and two, 2×2, 2 + 3, 3×2, up to 3×3. */
private val STORY_ROWS = mapOf(
    1 to listOf(1), 2 to listOf(2), 3 to listOf(1, 2), 4 to listOf(2, 2), 5 to listOf(2, 3),
    6 to listOf(3, 3), 7 to listOf(2, 2, 3), 8 to listOf(2, 3, 3), 9 to listOf(3, 3, 3),
)

/** Photos per row of the tall square-image panel: stacked, 2×2, 2×3, up to 3×3. */
private val SQUARE_ROWS = mapOf(
    1 to listOf(1), 2 to listOf(1, 1), 3 to listOf(1, 2), 4 to listOf(2, 2), 5 to listOf(1, 2, 2),
    6 to listOf(2, 2, 2), 7 to listOf(2, 2, 3), 8 to listOf(2, 3, 3), 9 to listOf(3, 3, 3),
)

/** [photos] in equal-height rows, each row split evenly, with [gap] pixels between the tiles. */
@Composable
private fun PhotoRows(photos: List<ImageBitmap>, rows: Map<Int, List<Int>>, gap: Int, modifier: Modifier) {
    val sizes = rows[photos.size] ?: return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap.dp)) {
        var next = 0
        sizes.forEach { count ->
            val row = photos.subList(next, next + count)
            next += count
            Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
                row.forEach { Photo(it, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}
