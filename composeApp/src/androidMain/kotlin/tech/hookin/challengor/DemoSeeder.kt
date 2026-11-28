package tech.hookin.challengor

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlinx.datetime.TimeZone
import tech.hookin.challengor.data.AppPreferences
import tech.hookin.challengor.data.DemoData
import tech.hookin.challengor.data.DemoData.PhotoTheme
import tech.hookin.challengor.data.LegacyMigration
import tech.hookin.challengor.data.LocalStore
import tech.hookin.challengor.data.PasswordHasher
import tech.hookin.challengor.data.AuthRepository
import tech.hookin.challengor.data.SystemClock
import tech.hookin.challengor.data.badgesOf
import tech.hookin.challengor.data.provideSettings
import tech.hookin.challengor.data.providePhotoStorage
import tech.hookin.challengor.model.ProfileImage
import tech.hookin.challengor.model.ProgressPhoto
import java.io.ByteArrayOutputStream
import kotlin.random.Random

/**
 * Debug only: replaces all app data with [DemoData]'s year of "Mia", including drawn progress
 * photos and a profile picture. Start with `adb shell am start ... --ez seed_demo true`.
 */
object DemoSeeder {
    suspend fun seed() {
        val settings = provideSettings()
        val clock = SystemClock
        val store = LocalStore(settings, LegacyMigration(PasswordHasher(), clock, AuthRepository::roleFor))
        val storage = providePhotoStorage()
        val before = store.current

        // Remove the files of whatever was stored before.
        before.photos.forEach { photo -> listOfNotNull(photo.localFile, photo.thumbnailFile).forEach { storage.delete(it) } }
        before.accounts.mapNotNull { it.avatar?.localFile }.forEach { storage.delete(it) }

        val timeZone = TimeZone.currentSystemDefault()
        val today = clock.today()
        val result = DemoData.build(today, timeZone, clock.nowMillis())
        val random = Random(7)

        val photos = result.photos.mapIndexedNotNull { index, wish ->
            val portrait = random.nextInt(3) == 0
            val bytes = drawPhoto(wish.theme, random, portrait)
            val id = "demo-photo-$index"
            val stored = storage.save(id, bytes) ?: return@mapIndexedNotNull null
            ProgressPhoto(
                id = id,
                participationId = wish.participationId,
                date = wish.date,
                localFile = stored.file,
                thumbnailFile = stored.thumbnailFile,
                width = stored.width,
                height = stored.height,
                createdAt = wish.takenAt,
                updatedAt = wish.takenAt,
            )
        }

        val avatarStored = storage.save("demo-avatar", drawAvatar())
        val avatar = avatarStored?.let {
            storage.delete(it.file) // only the small version is used, like ProfilePictureRepository
            ProfileImage(id = "demo-avatar", localFile = it.thumbnailFile, updatedAt = clock.nowMillis())
        }

        val state = result.state.copy(
            photos = photos,
            accounts = result.state.accounts.map { if (it.id == DemoData.USER_ID) it.copy(avatar = avatar) else it },
        )
        store.update { state }

        // Badges earned "over the year" shouldn't all pop up as new celebrations.
        val earned = state.badgesOf(DemoData.USER_ID, today, timeZone).filter { it.earned }.map { it.badge.id }
        AppPreferences(settings).initSeenBadges(DemoData.USER_ID, earned)
    }

    private fun drawPhoto(theme: PhotoTheme, random: Random, portrait: Boolean): ByteArray {
        val w = if (portrait) 900 else 1200
        val h = if (portrait) 1200 else 900
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        when (theme) {
            PhotoTheme.OUTDOORS -> landscape(canvas, w, h, random, trees = true)
            PhotoTheme.ADVENTURE -> landscape(canvas, w, h, random, trees = random.nextBoolean())
            PhotoTheme.CITY -> city(canvas, w, h, random)
            PhotoTheme.READING -> book(canvas, w, h, random)
            PhotoTheme.WRITING -> notebook(canvas, w, h, random)
            PhotoTheme.STRETCH -> sunrise(canvas, w, h, random)
        }
        grain(canvas, w, h, random)
        return bitmap.toJpeg()
    }

    private val skies = listOf(
        intArrayOf(0xFF5B9BD5.toInt(), 0xFFBFE0F5.toInt()), // clear day
        intArrayOf(0xFFF6A15A.toInt(), 0xFFFBD9A0.toInt()), // golden hour
        intArrayOf(0xFF8E9AAF.toInt(), 0xFFD6DCE4.toInt()), // overcast
        intArrayOf(0xFF3D3B73.toInt(), 0xFFE8846B.toInt()), // dusk
        intArrayOf(0xFF7FB7E8.toInt(), 0xFFF2F7FA.toInt()), // winter
    )

    private fun sky(canvas: Canvas, w: Int, h: Int, colors: IntArray) {
        val paint = Paint().apply { shader = LinearGradient(0f, 0f, 0f, h.toFloat(), colors[0], colors[1], Shader.TileMode.CLAMP) }
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
    }

    private fun landscape(canvas: Canvas, w: Int, h: Int, random: Random, trees: Boolean) {
        val colors = skies[random.nextInt(skies.size)]
        sky(canvas, w, h, colors)
        val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFF1C1.toInt(); alpha = 220 }
        canvas.drawCircle(w * random.between(0.2f, 0.8f), h * random.between(0.15f, 0.35f), w * 0.07f, sun)
        val greens = listOf(0xFF6E8B74.toInt(), 0xFF4F6F52.toInt(), 0xFF2F4A35.toInt())
        greens.forEachIndexed { layer, color ->
            val base = h * (0.5f + layer * 0.14f)
            val path = Path().apply {
                moveTo(0f, h.toFloat())
                lineTo(0f, base)
                var x = 0f
                while (x < w) {
                    val step = w * random.between(0.12f, 0.3f)
                    quadTo(x + step / 2, base - h * random.between(0.02f, 0.18f), x + step, base + h * random.between(-0.03f, 0.03f))
                    x += step
                }
                lineTo(w.toFloat(), h.toFloat())
                close()
            }
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        }
        if (trees) {
            val tree = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1E3324.toInt() }
            repeat(random.nextInt(4, 10)) {
                val x = w * random.nextFloat()
                val bottom = h * random.between(0.82f, 0.98f)
                val size = h * random.between(0.1f, 0.22f)
                canvas.drawPath(Path().apply {
                    moveTo(x, bottom - size)
                    lineTo(x - size * 0.28f, bottom)
                    lineTo(x + size * 0.28f, bottom)
                    close()
                }, tree)
            }
        }
    }

    private fun city(canvas: Canvas, w: Int, h: Int, random: Random) {
        sky(canvas, w, h, skies[random.nextInt(skies.size)])
        val facades = listOf(0xFFD9A86C, 0xFFC47F64, 0xFFE8D3B0, 0xFF9C6B5E, 0xFFB8B08D, 0xFFF0E2C8).map { it.toInt() }
        var x = -20f
        val window = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3A4A5C.toInt(); alpha = 200 }
        while (x < w) {
            val bw = w * random.between(0.12f, 0.22f)
            val top = h * random.between(0.25f, 0.55f)
            canvas.drawRect(x, top, x + bw, h.toFloat(), Paint().apply { color = facades[random.nextInt(facades.size)] })
            // Pointed roof on some houses.
            if (random.nextBoolean()) {
                canvas.drawPath(Path().apply {
                    moveTo(x, top); lineTo(x + bw / 2, top - bw * 0.4f); lineTo(x + bw, top); close()
                }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF8A3B2E.toInt() })
            }
            var wy = top + bw * 0.2f
            while (wy < h * 0.85f) {
                canvas.drawRect(x + bw * 0.18f, wy, x + bw * 0.4f, wy + bw * 0.25f, window)
                canvas.drawRect(x + bw * 0.6f, wy, x + bw * 0.82f, wy + bw * 0.25f, window)
                wy += bw * 0.45f
            }
            x += bw
        }
        canvas.drawRect(0f, h * 0.9f, w.toFloat(), h.toFloat(), Paint().apply { color = 0xFF6B6B6B.toInt() })
    }

    private fun book(canvas: Canvas, w: Int, h: Int, random: Random) {
        val table = listOf(0xFF8B5E3C, 0xFF6F4A2F, 0xFFA97C50, 0xFF4E5D6C).map { it.toInt() }
        canvas.drawColor(table[random.nextInt(table.size)])
        // Warm lamp light.
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
            shader = RadialGradient(w * 0.3f, h * 0.2f, w * 0.9f, 0x66FFE0A0, 0x00000000, Shader.TileMode.CLAMP)
        })
        val left = RectF(w * 0.12f, h * 0.2f, w * 0.5f, h * 0.82f)
        val right = RectF(w * 0.5f, h * 0.2f, w * 0.88f, h * 0.82f)
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x55000000 }
        canvas.drawRoundRect(RectF(left.left + 14, left.top + 18, right.right + 14, right.bottom + 18), 18f, 18f, shadow)
        val page = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFBF6EA.toInt() }
        canvas.drawRoundRect(left, 14f, 14f, page)
        canvas.drawRoundRect(right, 14f, 14f, page)
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9C9488.toInt(); strokeWidth = h * 0.008f }
        for (r in listOf(left, right)) {
            var y = r.top + r.height() * 0.1f
            while (y < r.bottom - r.height() * 0.08f) {
                val end = r.right - r.width() * random.between(0.1f, 0.25f)
                canvas.drawLine(r.left + r.width() * 0.1f, y, end, y, text)
                y += r.height() * 0.055f
            }
        }
        canvas.drawLine(w * 0.5f, h * 0.2f, w * 0.5f, h * 0.82f, Paint().apply { color = 0x33000000; strokeWidth = 6f })
        // A mug of tea.
        val mug = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = listOf(0xFFE07A5F, 0xFF81B29A, 0xFFF2CC8F)[random.nextInt(3)].toInt() }
        val mx = if (random.nextBoolean()) w * 0.92f else w * 0.08f
        canvas.drawCircle(mx, h * 0.9f, w * 0.08f, mug)
        canvas.drawCircle(mx, h * 0.9f, w * 0.06f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF7A4B2A.toInt() })
    }

    private fun notebook(canvas: Canvas, w: Int, h: Int, random: Random) {
        canvas.drawColor(listOf(0xFFCFC6B8, 0xFF7D8A8F, 0xFFB79F84).map { it.toInt() }[random.nextInt(3)])
        val paper = RectF(w * 0.18f, h * 0.1f, w * 0.82f, h * 0.92f)
        canvas.save()
        canvas.rotate(random.between(-8f, 8f), w / 2f, h / 2f)
        canvas.drawRect(RectF(paper.left + 12, paper.top + 16, paper.right + 12, paper.bottom + 16), Paint().apply { color = 0x44000000 })
        canvas.drawRect(paper, Paint().apply { color = 0xFFFFFDF5.toInt() })
        val line = Paint().apply { color = 0xFFB8D0E8.toInt(); strokeWidth = 3f }
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF27408B.toInt(); strokeWidth = 5f; style = Paint.Style.STROKE }
        var y = paper.top + paper.height() * 0.08f
        val filled = random.between(0.4f, 0.95f)
        while (y < paper.bottom - 20) {
            canvas.drawLine(paper.left, y, paper.right, y, line)
            if (y < paper.top + paper.height() * filled) {
                // Handwriting: a wavy stroke.
                val path = Path().apply {
                    moveTo(paper.left + 40, y - 12)
                    var x = paper.left + 40
                    val end = paper.right - random.between(30f, paper.width() * 0.3f)
                    while (x < end) {
                        quadTo(x + 9, y - 12 - random.between(6f, 22f), x + 18, y - 12)
                        x += 18
                    }
                }
                canvas.drawPath(path, ink)
            }
            y += paper.height() * 0.06f
        }
        canvas.drawLine(paper.left + 30, paper.top, paper.left + 30, paper.bottom, Paint().apply { color = 0xFFE8A0A0.toInt(); strokeWidth = 3f })
        canvas.restore()
        // Pen.
        canvas.drawLine(w * 0.7f, h * 0.95f, w * 0.95f, h * 0.6f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF222831.toInt(); strokeWidth = w * 0.025f; strokeCap = Paint.Cap.ROUND
        })
    }

    private fun sunrise(canvas: Canvas, w: Int, h: Int, random: Random) {
        sky(canvas, w, h, intArrayOf(0xFFF7B267.toInt(), 0xFFFDE4CF.toInt()))
        canvas.drawCircle(w * 0.5f, h * 0.62f, w * 0.16f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFF4D6.toInt() })
        // Floor and a yoga mat.
        canvas.drawRect(0f, h * 0.68f, w.toFloat(), h.toFloat(), Paint().apply { color = 0xFFC9A27E.toInt() })
        val mat = listOf(0xFF6A4C93, 0xFF1982C4, 0xFF8AC926, 0xFFFF595E)[random.nextInt(4)].toInt()
        canvas.drawRoundRect(RectF(w * 0.15f, h * 0.76f, w * 0.85f, h * 0.9f), 20f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = mat })
        // Window frame.
        val frame = Paint().apply { color = 0xFFF5F0E8.toInt(); strokeWidth = w * 0.02f; style = Paint.Style.STROKE }
        canvas.drawRect(w * 0.1f, h * 0.05f, w * 0.9f, h * 0.68f, frame)
        canvas.drawLine(w * 0.5f, h * 0.05f, w * 0.5f, h * 0.68f, frame)
    }

    /** A bit of noise and vignette so the drawings feel less flat. */
    private fun grain(canvas: Canvas, w: Int, h: Int, random: Random) {
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply {
            shader = RadialGradient(w / 2f, h / 2f, maxOf(w, h) * 0.75f, 0x00000000, 0x55000000, Shader.TileMode.CLAMP)
        })
        val dot = Paint()
        repeat(4000) {
            dot.color = if (random.nextBoolean()) 0x14FFFFFF else 0x14000000
            val x = random.nextFloat() * w
            val y = random.nextFloat() * h
            canvas.drawRect(x, y, x + 2, y + 2, dot)
        }
    }

    private fun drawAvatar(): ByteArray {
        val size = 600
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        sky(canvas, size, size, intArrayOf(0xFF9AD1D4.toInt(), 0xFFF6E7CB.toInt()))
        val skin = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE9B99A.toInt() }
        val hair = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF5A3825.toInt() }
        canvas.drawCircle(300f, 260f, 150f, hair)
        canvas.drawRect(150f, 260f, 450f, 470f, hair)
        canvas.drawOval(RectF(80f, 470f, 520f, 800f), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE07A5F.toInt() })
        canvas.drawRect(265f, 380f, 335f, 480f, skin)
        canvas.drawOval(RectF(185f, 150f, 415f, 410f), skin)
        canvas.drawArc(RectF(180f, 120f, 420f, 300f), 180f, 180f, true, hair)
        val eye = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2B2B2B.toInt() }
        canvas.drawCircle(255f, 285f, 11f, eye)
        canvas.drawCircle(345f, 285f, 11f, eye)
        canvas.drawArc(RectF(255f, 310f, 345f, 365f), 20f, 140f, false, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFB5525A.toInt(); style = Paint.Style.STROKE; strokeWidth = 8f; strokeCap = Paint.Cap.ROUND
        })
        return bitmap.toJpeg()
    }

    private fun Bitmap.toJpeg(): ByteArray =
        ByteArrayOutputStream().use { out ->
            compress(Bitmap.CompressFormat.JPEG, 90, out)
            recycle()
            out.toByteArray()
        }
}

private fun Random.between(from: Float, until: Float): Float = from + nextFloat() * (until - from)
