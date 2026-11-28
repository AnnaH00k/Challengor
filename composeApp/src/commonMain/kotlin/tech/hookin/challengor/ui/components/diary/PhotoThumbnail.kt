package tech.hookin.challengor.ui.components.diary

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.decodeToImageBitmap
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.LocalAppContainer

val PhotoShape = RoundedCornerShape(12.dp)

/** Loads and decodes a photo off the main thread; `null` while loading or if the file is gone. */
@Composable
fun rememberPhotoBitmap(photo: ProgressPhoto, thumbnail: Boolean): State<ImageBitmap?> {
    val diary = LocalAppContainer.current.diary
    return produceState<ImageBitmap?>(initialValue = null, photo.id, thumbnail) {
        value = withContext(Dispatchers.Default) {
            runCatching { diary.imageOf(photo, thumbnail)?.decodeToImageBitmap() }.getOrNull()
        }
    }
}

/** A small, square-cropped progress photo with rounded corners. Shows a calm tint until it has loaded. */
@Composable
fun PhotoThumbnail(
    photo: ProgressPhoto,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    onClick: (() -> Unit)? = null,
) {
    val bitmap by rememberPhotoBitmap(photo, thumbnail = true)
    val alpha by animateFloatAsState(if (bitmap != null) 1f else 0f, label = "photo")
    Box(
        modifier = modifier
            .size(size)
            .clip(PhotoShape)
            .background(MaterialTheme.colorScheme.secondaryContainer)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        bitmap?.let {
            Image(
                bitmap = it,
                contentDescription = "Progress photo",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().alpha(alpha),
            )
        }
    }
}
