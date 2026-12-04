package tech.hookin.challengor.demo

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import tech.hookin.challengor.data.DemoData.PhotoTheme
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** The image as JPEG, for the photo and work timelapse storages. */
internal expect fun ImageBitmap.encodeDemoJpeg(quality: Int = 90): ByteArray

/**
 * Draws the demo user's pictures (debug builds only): progress photos, a profile picture and the
 * frames of a work timelapse. Plain shapes with a bit of grain, drawn with Compose so Android and
 * iOS get the same pictures.
 */
internal object DemoPainter {
    fun photo(theme: PhotoTheme, random: Random, portrait: Boolean): ByteArray {
        val w = if (portrait) 900 else 1200
        val h = if (portrait) 1200 else 900
        return paint(w, h) {
            when (theme) {
                PhotoTheme.TRAIL, PhotoTheme.RUNNING -> landscape(random, trees = true)
                PhotoTheme.MOUNTAINS -> landscape(random, trees = false)
                PhotoTheme.TRAVEL_CHINA, PhotoTheme.TRAVEL_INDIA -> city(random)
                PhotoTheme.POOL_GYM -> pool(random)
                PhotoTheme.STUDY -> book(random)
                PhotoTheme.DESK_CODE -> notebook(random)
            }
            grain(random, 4000)
        }
    }

    /** A hiker seen from behind, looking at the mountains: no face, like the stock avatar. */
    fun avatar(): ByteArray = paint(600, 600) {
        sky(Color(0xFF8FB8DE), Color(0xFFE9DFC8))
        drawPath(Path().apply {
            moveTo(0f, 600f); lineTo(0f, 330f); lineTo(140f, 210f); lineTo(260f, 300f); lineTo(400f, 170f)
            lineTo(600f, 320f); lineTo(600f, 600f); close()
        }, Color(0xFF5F8A8B))
        val hair = Color(0xFF6B4A32)
        val jacket = Color(0xFF1F3A5F)
        drawOval(jacket, Offset(120f, 420f), Size(360f, 320f))
        drawRoundRect(Color(0xFFD8CBB0), Offset(205f, 440f), Size(190f, 170f), CornerRadius(30f)) // backpack
        drawOval(hair, Offset(215f, 230f), Size(170f, 200f))
        drawRoundRect(hair, Offset(270f, 380f), Size(60f, 80f), CornerRadius(30f)) // ponytail
    }

    /**
     * Frame [index] of [count] of a work timelapse filmed with the front camera: Charlotte sketching
     * her portfolio project at her desk. Over the session the light moves, the lamp goes on, sticky
     * notes pile up on the wall and the notebook fills.
     */
    fun workFrame(index: Int, count: Int, width: Int, height: Int): ByteArray = paint(width, height) {
        workScene(index, if (count > 1) index.toFloat() / (count - 1) else 0f, Random(index * 31 + 7))
    }

    private inline fun paint(w: Int, h: Int, block: DrawScope.() -> Unit): ByteArray {
        val bitmap = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(bitmap), Size(w.toFloat(), h.toFloat()), block)
        return bitmap.encodeDemoJpeg()
    }
}

private val skies = listOf(
    Color(0xFF5B9BD5) to Color(0xFFBFE0F5), // clear day
    Color(0xFFF6A15A) to Color(0xFFFBD9A0), // golden hour
    Color(0xFF8E9AAF) to Color(0xFFD6DCE4), // overcast
    Color(0xFF3D3B73) to Color(0xFFE8846B), // dusk
    Color(0xFF7FB7E8) to Color(0xFFF2F7FA), // winter
)

private fun DrawScope.sky(top: Color, bottom: Color) {
    drawRect(Brush.verticalGradient(listOf(top, bottom), 0f, size.height))
}

private fun DrawScope.landscape(random: Random, trees: Boolean) {
    val w = size.width
    val h = size.height
    val (top, bottom) = skies[random.nextInt(skies.size)]
    sky(top, bottom)
    drawCircle(Color(0xFFFFF1C1).copy(alpha = 220 / 255f), w * 0.07f, Offset(w * random.between(0.2f, 0.8f), h * random.between(0.15f, 0.35f)))
    listOf(Color(0xFF6E8B74), Color(0xFF4F6F52), Color(0xFF2F4A35)).forEachIndexed { layer, color ->
        val base = h * (0.5f + layer * 0.14f)
        val path = Path().apply {
            moveTo(0f, h)
            lineTo(0f, base)
            var x = 0f
            while (x < w) {
                val step = w * random.between(0.12f, 0.3f)
                quadraticTo(x + step / 2, base - h * random.between(0.02f, 0.18f), x + step, base + h * random.between(-0.03f, 0.03f))
                x += step
            }
            lineTo(w, h)
            close()
        }
        drawPath(path, color)
    }
    if (trees) {
        repeat(random.nextInt(4, 10)) {
            val x = w * random.nextFloat()
            val treeBottom = h * random.between(0.82f, 0.98f)
            val treeSize = h * random.between(0.1f, 0.22f)
            drawPath(Path().apply {
                moveTo(x, treeBottom - treeSize)
                lineTo(x - treeSize * 0.28f, treeBottom)
                lineTo(x + treeSize * 0.28f, treeBottom)
                close()
            }, Color(0xFF1E3324))
        }
    }
}

private fun DrawScope.city(random: Random) {
    val w = size.width
    val h = size.height
    val (top, bottom) = skies[random.nextInt(skies.size)]
    sky(top, bottom)
    val facades = listOf(0xFFD9A86C, 0xFFC47F64, 0xFFE8D3B0, 0xFF9C6B5E, 0xFFB8B08D, 0xFFF0E2C8).map { Color(it) }
    val window = Color(0xFF3A4A5C).copy(alpha = 200 / 255f)
    var x = -20f
    while (x < w) {
        val bw = w * random.between(0.12f, 0.22f)
        val roofTop = h * random.between(0.25f, 0.55f)
        drawRect(facades[random.nextInt(facades.size)], Offset(x, roofTop), Size(bw, h - roofTop))
        // Pointed roof on some houses.
        if (random.nextBoolean()) {
            drawPath(Path().apply {
                moveTo(x, roofTop); lineTo(x + bw / 2, roofTop - bw * 0.4f); lineTo(x + bw, roofTop); close()
            }, Color(0xFF8A3B2E))
        }
        var wy = roofTop + bw * 0.2f
        while (wy < h * 0.85f) {
            drawRect(window, Offset(x + bw * 0.18f, wy), Size(bw * 0.22f, bw * 0.25f))
            drawRect(window, Offset(x + bw * 0.6f, wy), Size(bw * 0.22f, bw * 0.25f))
            wy += bw * 0.45f
        }
        x += bw
    }
    drawRect(Color(0xFF6B6B6B), Offset(0f, h * 0.9f), Size(w, h * 0.1f))
}

private fun DrawScope.book(random: Random) {
    val w = size.width
    val h = size.height
    val table = listOf(0xFF8B5E3C, 0xFF6F4A2F, 0xFFA97C50, 0xFF4E5D6C).map { Color(it) }
    drawRect(table[random.nextInt(table.size)])
    // Warm lamp light.
    drawRect(Brush.radialGradient(listOf(Color(0x66FFE0A0), Color.Transparent), Offset(w * 0.3f, h * 0.2f), w * 0.9f))
    val left = Rect(w * 0.12f, h * 0.2f, w * 0.5f, h * 0.82f)
    val right = Rect(w * 0.5f, h * 0.2f, w * 0.88f, h * 0.82f)
    drawRoundRect(Color(0x55000000), Offset(left.left + 14, left.top + 18), Size(right.right - left.left, right.bottom - right.top), CornerRadius(18f))
    val page = Color(0xFFFBF6EA)
    for (r in listOf(left, right)) drawRoundRect(page, r.topLeft, r.size, CornerRadius(14f))
    val text = Color(0xFF9C9488)
    for (r in listOf(left, right)) {
        var y = r.top + r.height * 0.1f
        while (y < r.bottom - r.height * 0.08f) {
            val end = r.right - r.width * random.between(0.1f, 0.25f)
            drawLine(text, Offset(r.left + r.width * 0.1f, y), Offset(end, y), strokeWidth = h * 0.008f)
            y += r.height * 0.055f
        }
    }
    drawLine(Color(0x33000000), Offset(w * 0.5f, h * 0.2f), Offset(w * 0.5f, h * 0.82f), strokeWidth = 6f)
    // A mug of tea.
    val mug = listOf(0xFFE07A5F, 0xFF81B29A, 0xFFF2CC8F).map { Color(it) }[random.nextInt(3)]
    val mx = if (random.nextBoolean()) w * 0.92f else w * 0.08f
    drawCircle(mug, w * 0.08f, Offset(mx, h * 0.9f))
    drawCircle(Color(0xFF7A4B2A), w * 0.06f, Offset(mx, h * 0.9f))
}

private fun DrawScope.notebook(random: Random) {
    val w = size.width
    val h = size.height
    drawRect(listOf(0xFFCFC6B8, 0xFF7D8A8F, 0xFFB79F84).map { Color(it) }[random.nextInt(3)])
    val paper = Rect(w * 0.18f, h * 0.1f, w * 0.82f, h * 0.92f)
    rotate(random.between(-8f, 8f), Offset(w / 2f, h / 2f)) {
        drawRect(Color(0x44000000), Offset(paper.left + 12, paper.top + 16), paper.size)
        drawRect(Color(0xFFFFFDF5), paper.topLeft, paper.size)
        val line = Color(0xFFB8D0E8)
        val ink = Color(0xFF27408B)
        var y = paper.top + paper.height * 0.08f
        val filled = random.between(0.4f, 0.95f)
        while (y < paper.bottom - 20) {
            drawLine(line, Offset(paper.left, y), Offset(paper.right, y), strokeWidth = 3f)
            if (y < paper.top + paper.height * filled) {
                drawPath(handwriting(paper.left + 40, paper.right - random.between(30f, paper.width * 0.3f), y - 12, random), ink, style = Stroke(5f))
            }
            y += paper.height * 0.06f
        }
        drawLine(Color(0xFFE8A0A0), Offset(paper.left + 30, paper.top), Offset(paper.left + 30, paper.bottom), strokeWidth = 3f)
    }
    // Pen.
    drawLine(Color(0xFF222831), Offset(w * 0.7f, h * 0.95f), Offset(w * 0.95f, h * 0.6f), strokeWidth = w * 0.025f, cap = StrokeCap.Round)
}

/** A wavy stroke that reads as a line of handwriting from afar. */
private fun handwriting(start: Float, end: Float, y: Float, random: Random, step: Float = 18f, height: Float = 22f): Path =
    Path().apply {
        moveTo(start, y)
        var x = start
        while (x < end) {
            quadraticTo(x + step / 2, y - random.between(height * 0.27f, height), x + step, y)
            x += step
        }
    }

/** A pool from above: blue water with lane ropes and a few ripples. */
private fun DrawScope.pool(random: Random) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color(0xFF3F8FC4), Color(0xFF7CC3E0)), 0f, h))
    val lanes = random.nextInt(4, 7)
    repeat(lanes + 1) { i ->
        val x = w * i / lanes
        var y = 0f
        var red = true
        while (y < h) {
            drawCircle(if (red) Color(0xFFE9DFC8) else Color(0xFF1F3A5F), w * 0.008f, Offset(x, y))
            y += w * 0.02f
            red = !red
        }
    }
    repeat(40) {
        val x = w * random.nextFloat()
        val y = h * random.nextFloat()
        drawLine(Color(0x55FFFFFF), Offset(x, y), Offset(x + w * random.between(0.03f, 0.1f), y), strokeWidth = 3f, cap = StrokeCap.Round)
    }
}

/** A bit of noise and vignette so the drawings feel less flat. */
private fun DrawScope.grain(random: Random, dots: Int) {
    val w = size.width
    val h = size.height
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color(0x55000000)), Offset(w / 2f, h / 2f), maxOf(w, h) * 0.75f))
    val light = Color(0x14FFFFFF)
    val dark = Color(0x14000000)
    val dot = Size(2f, 2f)
    repeat(dots) {
        drawRect(if (random.nextBoolean()) light else dark, Offset(random.nextFloat() * w, random.nextFloat() * h), dot)
    }
}

/**
 * Charlotte at her desk, seen from the phone propped up in front of her. [t] is how far the session is
 * (0..1); [random] adds the small jitter of a real recording.
 */
private fun DrawScope.workScene(index: Int, t: Float, random: Random) {
    val w = size.width
    val h = size.height
    val u = w / 100f // layout unit: 1 % of the width

    // Wall, warmer as the afternoon goes on.
    drawRect(Brush.verticalGradient(listOf(lerp(Color(0xFFE6DDD0), Color(0xFFEBD8C0), t), lerp(Color(0xFFD3C6B4), Color(0xFFD2B99C), t)), 0f, h))

    // Window with the sky slowly turning to late afternoon and a cloud drifting by.
    val win = Rect(6 * u, 0.07f * h, 50 * u, 0.36f * h)
    drawRect(Color(0xFFF7F3EC), win.topLeft - Offset(1.6f * u, 1.6f * u), Size(win.width + 3.2f * u, win.height + 3.2f * u))
    drawRect(
        Brush.verticalGradient(
            listOf(lerp(Color(0xFF7FB2E0), Color(0xFFE9A46A), t * 0.8f), lerp(Color(0xFFCFE5F3), Color(0xFFF8D9A8), t)),
            win.top, win.bottom,
        ),
        win.topLeft, win.size,
    )
    val cloudX = win.left + win.width * (-0.2f + 1.3f * t)
    val cloud = Color.White.copy(alpha = 0.85f)
    for ((dx, dy, r) in listOf(Triple(0f, 0f, 3.4f), Triple(3.6f, -1.2f, 4.2f), Triple(7.4f, 0.2f, 3.2f))) {
        drawCircle(cloud, r * u, Offset(cloudX + dx * u, win.top + win.height * 0.34f + dy * u))
    }
    // Roofs across the street.
    drawPath(Path().apply {
        moveTo(win.left, win.bottom)
        lineTo(win.left, win.top + win.height * 0.72f)
        lineTo(win.left + win.width * 0.22f, win.top + win.height * 0.6f)
        lineTo(win.left + win.width * 0.44f, win.top + win.height * 0.72f)
        lineTo(win.left + win.width * 0.44f, win.top + win.height * 0.66f)
        lineTo(win.left + win.width * 0.72f, win.top + win.height * 0.52f)
        lineTo(win.right, win.top + win.height * 0.68f)
        lineTo(win.right, win.bottom)
        close()
    }, lerp(Color(0xFF9A6E5C), Color(0xFF7D5446), t))
    val bar = Color(0xFFF7F3EC)
    drawLine(bar, Offset(win.center.x, win.top), Offset(win.center.x, win.bottom), strokeWidth = 1.4f * u)
    drawLine(bar, Offset(win.left, win.center.y), Offset(win.right, win.center.y), strokeWidth = 1.4f * u)

    // Sunlight from the window, wandering across the wall.
    val beamX = (28 + 44 * t) * u
    drawPath(Path().apply {
        moveTo(beamX, 0.1f * h)
        lineTo(beamX + 16 * u, 0.1f * h)
        lineTo(beamX + 30 * u, 0.62f * h)
        lineTo(beamX + 14 * u, 0.62f * h)
        close()
    }, Color(0xFFFFF4DC).copy(alpha = 0.16f + 0.06f * t))

    // Shelf with books and a plant.
    drawRect(Color(0xFF8B6447), Offset(60 * u, 0.25f * h), Size(36 * u, 1.4f * u))
    var bx = 62 * u
    listOf(0xFF3D5A80, 0xFFE07A5F, 0xFF81B29A, 0xFFF2CC8F, 0xFF6D597A).forEachIndexed { i, c ->
        val bw = (2.4f + (i % 3) * 0.6f) * u
        val bh = (8f + (i * 7 % 4)) * u
        drawRect(Color(c), Offset(bx, 0.25f * h - bh), Size(bw, bh))
        bx += bw + 0.4f * u
    }
    drawRoundRect(Color(0xFFC8775A), Offset(86 * u, 0.25f * h - 5 * u), Size(7 * u, 5 * u), CornerRadius(u))
    for ((dx, dy) in listOf(-2.6f to -7f, 0f to -9.5f, 2.8f to -7.5f, -0.6f to -6f)) {
        drawOval(Color(0xFF4F7A55), Offset(89.5f * u + dx * u - 2.2f * u, 0.25f * h + dy * u - 3 * u), Size(4.4f * u, 6 * u))
    }

    // Sticky notes: one more every few minutes of work.
    val notes = (1 + t * 5.5f).toInt().coerceAtMost(6)
    val noteColors = listOf(0xFFFFE066, 0xFFFFB5A7, 0xFFA8DADC, 0xFFFFE066, 0xFFC1E1A6, 0xFFFFB5A7)
    repeat(notes) { i ->
        val nx = (60 + (i % 3) * 11.5f) * u
        val ny = 0.29f * h + (i / 3) * 10.5f * u
        rotate(((i * 37) % 9 - 4).toFloat(), Offset(nx + 4.5f * u, ny + 4.5f * u)) {
            drawRect(Color(noteColors[i]), Offset(nx, ny), Size(9 * u, 9 * u))
            drawLine(Color(0x55333333), Offset(nx + 1.5f * u, ny + 3 * u), Offset(nx + 7 * u, ny + 3 * u), strokeWidth = 0.5f * u)
            drawLine(Color(0x55333333), Offset(nx + 1.5f * u, ny + 5.2f * u), Offset(nx + 6 * u, ny + 5.2f * u), strokeWidth = 0.5f * u)
        }
    }

    // Desk lamp, switched on halfway through.
    val lampOn = t > 0.55f
    val lampHead = Offset(84 * u, 0.6f * h)
    if (lampOn) {
        drawCircle(Brush.radialGradient(listOf(Color(0x66FFE7A8), Color.Transparent), lampHead, 40 * u), 40 * u, lampHead)
    }
    drawLine(Color(0xFF2F3E46), Offset(90 * u, 0.78f * h), Offset(93 * u, 0.66f * h), strokeWidth = 1.4f * u, cap = StrokeCap.Round)
    drawLine(Color(0xFF2F3E46), Offset(93 * u, 0.66f * h), lampHead, strokeWidth = 1.4f * u, cap = StrokeCap.Round)
    drawArc(Color(0xFF2F3E46), 160f, 220f, true, lampHead - Offset(6 * u, 4 * u), Size(12 * u, 9 * u))
    if (lampOn) drawCircle(Color(0xFFFFF3C4), 2 * u, lampHead + Offset(0f, 2.6f * u))

    // Charlotte: mostly looking down at her notebook, now and then up and out of the window.
    val lookingUp = (index / 40) % 5 == 2 && index % 40 < 14
    val sway = sin(index * 0.13f) * 1.2f * u + random.between(-0.4f, 0.4f) * u
    val nod = if (lookingUp) -1.5f * u else (1.6f + sin(index * 0.31f) * 0.6f) * u
    val head = Offset(50 * u + sway, 0.5f * h + nod)
    val hair = Color(0xFF5A3825)
    val skin = Color(0xFFE9B99A)
    val sweater = Color(0xFF4A6FA5)
    // Hair behind, shoulders and neck.
    drawRoundRect(hair, Offset(head.x - 15 * u, head.y - 6 * u), Size(30 * u, 30 * u), CornerRadius(12 * u))
    drawRoundRect(sweater, Offset(head.x - 30 * u, 0.6f * h + 9 * u), Size(60 * u, 0.4f * h), CornerRadius(16 * u))
    drawRect(skin, Offset(head.x - 4.5f * u, head.y + 10 * u), Size(9 * u, 13 * u))
    drawArc(Color(0xFF3B5A88), 0f, 180f, true, Offset(head.x - 8 * u, head.y + 17.5f * u), Size(16 * u, 8 * u))
    // Face, then the hair on top.
    drawOval(skin, Offset(head.x - 12 * u, head.y - 14 * u), Size(24 * u, 28 * u))
    drawArc(hair, 180f, 180f, true, Offset(head.x - 13 * u, head.y - 17 * u), Size(26 * u, 20 * u))
    drawArc(hair, 200f, 110f, true, Offset(head.x - 13 * u, head.y - 11 * u), Size(16 * u, 10 * u))
    val eyeY = head.y + 2 * u
    val dark = Color(0xFF2B2B2B)
    if (lookingUp) {
        drawCircle(dark, 1.3f * u, Offset(head.x - 5 * u, eyeY - 0.6f * u))
        drawCircle(dark, 1.3f * u, Offset(head.x + 5 * u, eyeY - 0.6f * u))
    } else {
        // Eyes on the page: lids down.
        drawArc(dark, 20f, 140f, false, Offset(head.x - 7.2f * u, eyeY - 1.4f * u), Size(4.4f * u, 2.6f * u), style = Stroke(0.7f * u, cap = StrokeCap.Round))
        drawArc(dark, 20f, 140f, false, Offset(head.x + 2.8f * u, eyeY - 1.4f * u), Size(4.4f * u, 2.6f * u), style = Stroke(0.7f * u, cap = StrokeCap.Round))
    }
    drawCircle(Color(0x33E07A5F), 2.4f * u, Offset(head.x - 7 * u, head.y + 6 * u))
    drawCircle(Color(0x33E07A5F), 2.4f * u, Offset(head.x + 7 * u, head.y + 6 * u))
    drawArc(Color(0xFFB5525A), 20f, 140f, false, Offset(head.x - 3 * u, head.y + 6.5f * u), Size(6 * u, 3 * u), style = Stroke(0.8f * u, cap = StrokeCap.Round))

    // Desk with the notebook filling up, a mug and her hands.
    val deskTop = 0.78f * h
    drawRect(Color(0xFFB08259), Offset(0f, deskTop), Size(w, h - deskTop))
    drawRect(Color(0xFFC79A6D), Offset(0f, deskTop), Size(w, 1.2f * u))
    val page = Rect(26 * u, deskTop + 4 * u, 74 * u, deskTop + 0.17f * h)
    drawRect(Color(0x33000000), page.topLeft + Offset(0.8f * u, 0.8f * u), page.size)
    drawRect(Color(0xFFFFFDF5), page.topLeft, page.size)
    drawLine(Color(0x22000000), Offset(page.center.x, page.top), Offset(page.center.x, page.bottom), strokeWidth = 0.5f * u)
    val written = (t * 14).toInt() + 1
    val lineRandom = Random(5)
    for (line in 0 until 14) {
        val left = line < 7
        val y = page.top + (2.4f + (line % 7) * 2.2f) * u
        val start = (if (left) page.left else page.center.x) + 2.2f * u
        val end = (if (left) page.center.x else page.right) - lineRandom.between(2f, 6f) * u
        drawLine(Color(0xFFB8D0E8), Offset(start - 1.4f * u, y + 0.3f * u), Offset(end + 1f * u, y + 0.3f * u), strokeWidth = 0.25f * u)
        if (line < written) drawPath(handwriting(start, end, y, lineRandom, 0.9f * u, 1.3f * u), Color(0xFF27408B), style = Stroke(0.3f * u))
    }
    // The writing hand moves along the current line.
    val penX = (if (written <= 7) page.left + 6 * u else page.center.x + 6 * u) + ((index * 7) % 30) * 0.6f * u
    drawOval(skin, Offset(penX - 3 * u, deskTop + 8 * u), Size(7 * u, 5 * u))
    drawLine(Color(0xFF222831), Offset(penX - 1 * u, deskTop + 9.4f * u), Offset(penX + 4 * u, deskTop + 3.8f * u), strokeWidth = 0.9f * u, cap = StrokeCap.Round)
    drawOval(skin, Offset(28 * u, deskTop + 13 * u), Size(8 * u, 5 * u))
    // Tea: steaming at first, the cup goes up to her mouth now and then.
    val sipping = index % 90 in 60..66
    val mug = if (sipping) Offset(head.x + 6 * u, head.y + 12 * u) else Offset(12 * u, deskTop + 1 * u)
    drawRoundRect(Color(0xFFE07A5F), Offset(mug.x - 4 * u, mug.y - 9 * u), Size(8 * u, 9 * u), CornerRadius(1.4f * u))
    drawArc(Color(0xFFE07A5F), -90f, 180f, false, Offset(mug.x + 2 * u, mug.y - 7 * u), Size(5 * u, 5 * u), style = Stroke(1.2f * u))
    if (!sipping && t < 0.35f) {
        val steam = Color.White.copy(alpha = 0.5f * (1 - t / 0.35f))
        for (s in 0..1) {
            val sx = mug.x - 1.4f * u + s * 2.8f * u
            val phase = index * 0.4f + s * PI.toFloat()
            drawPath(Path().apply {
                moveTo(sx, mug.y - 10 * u)
                quadraticTo(sx + sin(phase) * 1.6f * u, mug.y - 13 * u, sx, mug.y - 16 * u)
            }, steam, style = Stroke(0.6f * u, cap = StrokeCap.Round))
        }
    }

    grain(random, 900)
}

private fun Random.between(from: Float, until: Float): Float = from + nextFloat() * (until - from)
