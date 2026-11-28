package tech.hookin.challengor.demo

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import java.io.ByteArrayOutputStream

internal actual fun ImageBitmap.encodeDemoJpeg(quality: Int): ByteArray =
    ByteArrayOutputStream().use { out ->
        val bitmap = asAndroidBitmap()
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
        bitmap.recycle()
        out.toByteArray()
    }
