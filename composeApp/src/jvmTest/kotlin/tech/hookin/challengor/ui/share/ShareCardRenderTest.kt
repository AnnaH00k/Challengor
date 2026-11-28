package tech.hookin.challengor.ui.share

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.decodeToImageBitmap
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.utils.encodeToPng
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Renders every card variant off-screen through the same capture path as the share screen and
 * checks the PNG. The images land in `build/share-previews` for a quick visual check.
 */
class ShareCardRenderTest {
    private val outDir = File("build/share-previews").apply { mkdirs() }

    private fun data(photoCount: Int, note: String?) = ShareCardData(
        challengeTitle = "Morning walk by the lake",
        date = LocalDate(2026, 11, 28),
        dayNumber = 12,
        totalDays = 30,
        fraction = 0.38f,
        percent = 38,
        streak = 7,
        dayComplete = true,
        note = note,
        photos = List(photoCount) { photo(it) },
    )

    private fun photo(index: Int) = ProgressPhoto(
        id = "p$index", participationId = "x", date = LocalDate(2026, 11, 28),
        localFile = null, thumbnailFile = null, width = 800, height = 600, createdAt = 0, updatedAt = 0,
    )

    /** A soft gradient standing in for a real photo. */
    private fun fakePhoto(index: Int): ImageBitmap {
        val bitmap = ImageBitmap(800, 600)
        val hues = listOf(Color(0xFF8FA37A), Color(0xFFD9B48F), Color(0xFF5E7A8C), Color(0xFFB4846C))
        Canvas(bitmap).drawRect(
            Rect(0f, 0f, 800f, 600f),
            Paint().apply {
                shader = LinearGradientShader(Offset.Zero, Offset(800f, 600f), listOf(hues[index % 4], Color(0xFF2B3A22)))
            },
        )
        return bitmap
    }

    private fun capture(format: ShareFormat, style: ShareCardStyle, data: ShareCardData): ByteArray {
        var layer: GraphicsLayer? = null
        val scale = 0.25f
        val photos = data.photos.indices.map(::fakePhoto)
        val scene = ImageComposeScene(
            width = (format.widthPx * scale).toInt(),
            height = (format.heightPx * scale).toInt(),
            density = Density(1f),
        ) {
            val graphicsLayer = rememberGraphicsLayer()
            SideEffect { layer = graphicsLayer }
            CapturedAtFullSize(format.widthPx, format.heightPx, scale, graphicsLayer) {
                ShareCard(data, format, style = style, photos = photos)
            }
        }
        try {
            // Twice: the logo is a resource that loads after the first frame.
            scene.render()
            scene.render(1_000_000_000L)
            val image = runBlocking { assertNotNull(layer).toImageBitmap() }
            assertEquals(format.widthPx, image.width)
            assertEquals(format.heightPx, image.height)
            return image.encodeToPng()
        } finally {
            scene.close()
        }
    }

    @Test
    fun everyVariantExportsAFullSizePng() {
        val cases = listOf(
            0 to "Cold, quiet and absolutely worth it. The lake was glowing.",
            0 to null,
            1 to "Sunrise over the lake.",
            2 to null,
            3 to "Three in one morning.",
            4 to "Legs are tired, head is clear.",
        )
        for (format in ShareFormat.entries) for (style in ShareCardStyle.entries) for ((photos, note) in cases) {
            val png = capture(format, style, data(photos, note))
            assertContentEquals(PNG_SIGNATURE, png.copyOf(PNG_SIGNATURE.size))
            val decoded = png.decodeToImageBitmap()
            assertEquals(format.widthPx, decoded.width)
            assertEquals(format.heightPx, decoded.height)
            File(outDir, "${format.name.lowercase()}-${style.name.lowercase()}-$photos-${if (note != null) "note" else "plain"}.png")
                .writeBytes(png)
        }
    }

    private companion object {
        val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
    }
}
