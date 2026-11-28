package tech.hookin.challengor.ui.share

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import org.jetbrains.compose.resources.painterResource
import tech.hookin.challengor.resources.Res
import tech.hookin.challengor.resources.logo_challengor
import tech.hookin.challengor.resources.logo_challengor_light
import tech.hookin.challengor.ui.theme.ChallengorColors
import tech.hookin.challengor.ui.utils.long

/**
 * The share image of one challenge day: calm, typographic, in the brand colours.
 *
 * Laid out in image pixels, independent of the screen: inside, 1.dp = 1.sp = 1 pixel of the
 * [format]'s size, so the card looks the same on every device and exports at full resolution.
 * [photos] are the decoded images of [ShareCardData.photos]; without photos the card is purely
 * typographic with a progress ring.
 */
@Composable
fun ShareCard(
    data: ShareCardData,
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
            val shown = photos.take(MAX_COLLAGE_PHOTOS)
            when (format) {
                ShareFormat.STORY ->
                    if (shown.isEmpty()) StoryTypographic(data, style) else StoryWithPhotos(data, style, shown)
                ShareFormat.SQUARE ->
                    if (shown.isEmpty()) SquareTypographic(data, style) else SquareWithPhotos(data, style, shown)
            }
        }
    }
}

private const val MAX_COLLAGE_PHOTOS = 4

/** Colours of one [ShareCardStyle]. */
private class CardColors(val background: Color, val content: Color) {
    val muted = content.copy(alpha = 0.62f)
    val track = content.copy(alpha = 0.16f)
    val accent = ChallengorColors.Rust
}

private val ShareCardStyle.colors: CardColors
    get() = when (this) {
        ShareCardStyle.FOREST -> CardColors(ChallengorColors.ForestGreen, ChallengorColors.Sage)
        ShareCardStyle.SAGE -> CardColors(ChallengorColors.Sage, ChallengorColors.ForestGreen)
    }

// ---- Layouts -------------------------------------------------------------------------------

/** 9:16 with photos: collage across the top, text below. */
@Composable
private fun StoryWithPhotos(data: ShareCardData, style: ShareCardStyle, photos: List<ImageBitmap>) {
    val colors = style.colors
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(920.dp)) {
            PhotoCollage(photos, wide = true, gap = 8, background = colors.background, Modifier.fillMaxSize())
            // Lets the photos melt into the page instead of ending in a hard line.
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(220.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, colors.background))),
            )
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(start = 96.dp, end = 96.dp, top = 24.dp, bottom = 88.dp)) {
            Eyebrow(data, colors, size = 30.sp)
            Spacer(Modifier.height(20.dp))
            DayHeadline(data, colors, size = if (data.dayNumber >= 100) 136.sp else 160.sp)
            Spacer(Modifier.height(12.dp))
            Title(data.challengeTitle, colors, size = 56.sp, maxLines = 2)
            Spacer(Modifier.height(48.dp))
            ProgressLine(data, colors, size = 32.sp)
            data.note?.let {
                Spacer(Modifier.height(56.dp))
                Quote(it, colors, size = 40.sp, maxLines = 3)
            }
            Spacer(Modifier.weight(1f))
            Footer(data, style, logoSize = 72)
        }
    }
}

/** 9:16 without photos: a centred poster around the progress ring. */
@Composable
private fun StoryTypographic(data: ShareCardData, style: ShareCardStyle) {
    val colors = style.colors
    Column(
        Modifier.fillMaxSize().padding(start = 96.dp, end = 96.dp, top = 140.dp, bottom = 88.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Eyebrow(data, colors, size = 30.sp)
        Spacer(Modifier.weight(1f))
        RingWithDay(data, colors, diameter = 600, numberSize = if (data.dayNumber >= 100) 200.sp else 240.sp)
        Spacer(Modifier.height(96.dp))
        Title(data.challengeTitle, colors, size = 72.sp, maxLines = 3, align = TextAlign.Center)
        Spacer(Modifier.height(36.dp))
        Stats(data, colors, size = 34.sp, align = TextAlign.Center)
        data.note?.let {
            Spacer(Modifier.height(88.dp))
            Quote(it, colors, size = 46.sp, maxLines = 5, align = TextAlign.Center)
        }
        Spacer(Modifier.weight(1f))
        Footer(data, style, logoSize = 72)
    }
}

/** 1:1 with photos: collage on the left half, text on the right. */
@Composable
private fun SquareWithPhotos(data: ShareCardData, style: ShareCardStyle, photos: List<ImageBitmap>) {
    val colors = style.colors
    Row(Modifier.fillMaxSize()) {
        PhotoCollage(photos, wide = false, gap = 6, background = colors.background, Modifier.width(520.dp).fillMaxHeight())
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 64.dp, end = 64.dp, top = 80.dp, bottom = 64.dp)) {
            Eyebrow(data, colors, size = 24.sp)
            Spacer(Modifier.height(16.dp))
            DayHeadline(data, colors, size = if (data.dayNumber >= 100) 84.sp else 104.sp)
            Spacer(Modifier.height(8.dp))
            Title(data.challengeTitle, colors, size = 42.sp, maxLines = 3)
            Spacer(Modifier.height(40.dp))
            ProgressLine(data, colors, size = 24.sp)
            data.note?.let {
                Spacer(Modifier.height(40.dp))
                Quote(it, colors, size = 30.sp, maxLines = 4)
            }
            Spacer(Modifier.weight(1f))
            Footer(data, style, logoSize = 56, stacked = true)
        }
    }
}

/** 1:1 without photos: ring and title side by side. */
@Composable
private fun SquareTypographic(data: ShareCardData, style: ShareCardStyle) {
    val colors = style.colors
    Column(Modifier.fillMaxSize().padding(start = 96.dp, end = 96.dp, top = 96.dp, bottom = 80.dp)) {
        Eyebrow(data, colors, size = 26.sp)
        Spacer(Modifier.weight(1f))
        Row(verticalAlignment = Alignment.CenterVertically) {
            RingWithDay(data, colors, diameter = 340, numberSize = if (data.dayNumber >= 100) 112.sp else 136.sp)
            Spacer(Modifier.width(64.dp))
            Column(Modifier.weight(1f)) {
                Title(data.challengeTitle, colors, size = 54.sp, maxLines = 3)
                Spacer(Modifier.height(24.dp))
                Stats(data, colors, size = 28.sp)
            }
        }
        data.note?.let {
            Spacer(Modifier.height(64.dp))
            Quote(it, colors, size = 36.sp, maxLines = 3)
        }
        Spacer(Modifier.weight(1f))
        Footer(data, style, logoSize = 64)
    }
}

// ---- Pieces --------------------------------------------------------------------------------

/** Small spaced capitals above the headline, e.g. `NOV 28, 2026`. */
@Composable
private fun Eyebrow(data: ShareCardData, colors: CardColors, size: TextUnit) {
    Text(
        data.date.long().uppercase(),
        style = TextStyle(color = colors.muted, fontSize = size, fontWeight = FontWeight.Medium, letterSpacing = 0.22.em),
        maxLines = 1,
    )
}

/** "Day 12 / 30", the number big and the total quiet. */
@Composable
private fun DayHeadline(data: ShareCardData, colors: CardColors, size: TextUnit) {
    val text = buildAnnotatedString {
        withStyle(SpanStyle(fontWeight = FontWeight.Light)) { append("Day ") }
        append(data.dayNumber.toString())
        withStyle(SpanStyle(color = colors.muted, fontSize = size * 0.4f, fontWeight = FontWeight.Light)) {
            append("  / ${data.totalDays}")
        }
    }
    Text(
        text,
        style = TextStyle(
            color = colors.content,
            fontSize = size,
            lineHeight = size * 1.05f,
            fontWeight = FontWeight.Normal,
            letterSpacing = (-0.03).em,
        ),
        maxLines = 1,
        softWrap = false,
    )
}

@Composable
private fun Title(text: String, colors: CardColors, size: TextUnit, maxLines: Int, align: TextAlign = TextAlign.Start) {
    Text(
        text,
        style = TextStyle(
            color = colors.content,
            fontSize = size,
            lineHeight = size * 1.15f,
            fontWeight = FontWeight.Medium,
            letterSpacing = (-0.01).em,
            textAlign = align,
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/** "48% complete · 7-day streak" plus a hairline progress bar. */
@Composable
private fun ProgressLine(data: ShareCardData, colors: CardColors, size: TextUnit) {
    Column(Modifier.fillMaxWidth()) {
        Stats(data, colors, size)
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth().height(4.dp).background(colors.track)) {
            Box(Modifier.fillMaxWidth(data.fraction.coerceIn(0f, 1f)).fillMaxHeight().background(colors.content))
        }
    }
}

/** Percent done and the streak, with a small rust dot when there is a streak to be proud of. */
@Composable
private fun Stats(data: ShareCardData, colors: CardColors, size: TextUnit, align: TextAlign = TextAlign.Start) {
    val text = buildAnnotatedString {
        append("${data.percent}% complete")
        val extra = when {
            data.streak > 0 -> "${data.streak}-day streak"
            data.dayComplete -> "Day complete"
            else -> null
        }
        if (extra != null) {
            withStyle(SpanStyle(color = colors.accent)) { append("   •   ") }
            append(extra)
        }
    }
    Text(
        text,
        style = TextStyle(color = colors.muted, fontSize = size, letterSpacing = 0.02.em, textAlign = align),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = if (align == TextAlign.Center) Modifier.fillMaxWidth() else Modifier,
    )
}

/** The diary line as a quote, in an italic serif. */
@Composable
private fun Quote(text: String, colors: CardColors, size: TextUnit, maxLines: Int, align: TextAlign = TextAlign.Start) {
    Text(
        "“$text”",
        style = TextStyle(
            color = colors.content,
            fontSize = size,
            lineHeight = size * 1.35f,
            fontFamily = FontFamily.Serif,
            fontStyle = FontStyle.Italic,
            textAlign = align,
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth(),
    )
}

/** A thin ring (echoing the "C" logo) with the day number in its middle. */
@Composable
private fun RingWithDay(data: ShareCardData, colors: CardColors, diameter: Int, numberSize: TextUnit) {
    Box(Modifier.size(diameter.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.012f
            val inset = stroke / 2
            val arcSize = Size(size.width - stroke, size.height - stroke)
            drawArc(colors.track, 0f, 360f, useCenter = false, topLeft = Offset(inset, inset), size = arcSize, style = Stroke(stroke))
            drawArc(
                colors.content,
                startAngle = -90f,
                sweepAngle = 360f * data.fraction.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            val label = TextStyle(color = colors.muted, fontSize = numberSize * 0.2f, letterSpacing = 0.22.em)
            Text("DAY", style = label)
            Text(
                data.dayNumber.toString(),
                style = TextStyle(
                    color = colors.content,
                    fontSize = numberSize,
                    lineHeight = numberSize * 1.05f,
                    fontWeight = FontWeight.Light,
                    letterSpacing = (-0.04).em,
                ),
            )
            Text("OF ${data.totalDays}", style = label)
        }
    }
}

/** Logo, word mark and the app's address. [stacked] puts the address below, for narrow columns. */
@Composable
private fun Footer(data: ShareCardData, style: ShareCardStyle, logoSize: Int, stacked: Boolean = false) {
    val colors = style.colors
    val logo = painterResource(
        if (style == ShareCardStyle.FOREST) Res.drawable.logo_challengor else Res.drawable.logo_challengor_light,
    )
    val wordSize = (logoSize * 0.5f).sp
    val linkSize = (logoSize * 0.36f).sp
    val wordMark = @Composable {
        Row(verticalAlignment = Alignment.CenterVertically) {
            // The logo's own background is the card colour, so it needs no clipping.
            Image(logo, contentDescription = null, modifier = Modifier.size(logoSize.dp))
            Spacer(Modifier.width((logoSize * 0.2f).dp))
            Text(
                "challengor",
                style = TextStyle(color = colors.content, fontSize = wordSize, fontWeight = FontWeight.Medium, letterSpacing = 0.04.em),
            )
        }
    }
    val link = @Composable {
        Text(data.link, style = TextStyle(color = colors.muted, fontSize = linkSize, letterSpacing = 0.02.em), maxLines = 1)
    }
    if (stacked) {
        Column {
            wordMark()
            Spacer(Modifier.height(8.dp))
            link()
        }
    } else {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            wordMark()
            Spacer(Modifier.weight(1f))
            link()
        }
    }
}

/**
 * Up to four photos as a quiet grid: one fills the area, two sit side by side ([wide]) or on top
 * of each other, three get one large tile and two small ones, four make a 2×2 grid.
 */
@Composable
private fun PhotoCollage(photos: List<ImageBitmap>, wide: Boolean, gap: Int, background: Color, modifier: Modifier) {
    Box(modifier.background(background)) {
        when (photos.size) {
            0 -> Unit
            1 -> Photo(photos[0], Modifier.fillMaxSize())
            2 -> Split(wide, gap, Modifier.fillMaxSize(), { Photo(photos[0], it) }, { Photo(photos[1], it) })
            3 -> Split(
                wide, gap, Modifier.fillMaxSize(),
                { Photo(photos[0], it) },
                { Split(!wide, gap, it, { m -> Photo(photos[1], m) }, { m -> Photo(photos[2], m) }) },
            )
            else -> Split(
                horizontal = false, gap, Modifier.fillMaxSize(),
                { Split(true, gap, it, { m -> Photo(photos[0], m) }, { m -> Photo(photos[1], m) }) },
                { Split(true, gap, it, { m -> Photo(photos[2], m) }, { m -> Photo(photos[3], m) }) },
            )
        }
    }
}

/** Two equal halves, side by side if [horizontal], else stacked. Each half gets its sizing modifier. */
@Composable
private fun Split(
    horizontal: Boolean,
    gap: Int,
    modifier: Modifier,
    first: @Composable (Modifier) -> Unit,
    second: @Composable (Modifier) -> Unit,
) {
    if (horizontal) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap.dp)) {
            first(Modifier.weight(1f).fillMaxHeight())
            second(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(gap.dp)) {
            first(Modifier.weight(1f).fillMaxWidth())
            second(Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun Photo(bitmap: ImageBitmap, modifier: Modifier) {
    Image(bitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier)
}
