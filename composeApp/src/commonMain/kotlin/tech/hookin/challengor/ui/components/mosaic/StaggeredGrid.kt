package tech.hookin.challengor.ui.components.mosaic

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.components.diary.PhotoShape
import tech.hookin.challengor.ui.components.diary.rememberPhotoBitmap
import tech.hookin.challengor.ui.theme.ChallengorColors

/** Tiles a mosaic shows at first, and how many more each "Show more" tap adds. */
const val MOSAIC_PAGE = 10

/**
 * A Tumblr-like mosaic: [items] spread over [columns] staggered columns, each tile as tall as its [aspect]
 * (height relative to width) and clipped to [PhotoShape]. Not lazy, so it can sit inside a list; callers cap
 * the number of items.
 */
@Composable
fun <T> StaggeredGrid(
    items: List<T>,
    aspect: (T) -> Float,
    modifier: Modifier = Modifier,
    columns: Int = 2,
    gap: Dp = 8.dp,
    tile: @Composable BoxScope.(T) -> Unit,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
        staggered(items, columns, aspect).forEach { column ->
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(gap)) {
                column.forEach { item ->
                    Box(Modifier.fillMaxWidth().aspectRatio(1f / aspect(item)).clip(PhotoShape)) { tile(item) }
                }
            }
        }
    }
}

/** Splits [items] over [columns] columns, always adding to the shortest one, so the columns end evenly. */
fun <T> staggered(items: List<T>, columns: Int = 2, aspect: (T) -> Float): List<List<T>> {
    val result = List(columns) { mutableListOf<T>() }
    val heights = FloatArray(columns)
    items.forEach { item ->
        val shortest = heights.indices.minBy { heights[it] }
        result[shortest] += item
        heights[shortest] += aspect(item)
    }
    return result
}

/** Tile height relative to width for [photo], kept between 4:3 landscape and 2:3 portrait. */
fun photoAspect(photo: ProgressPhoto): Float =
    if (photo.width <= 0) 1f else (photo.height.toFloat() / photo.width).coerceIn(0.75f, 1.5f)

/** A photo filling its tile, cropped to fit; a calm tint stands in while it loads. */
@Composable
fun MosaicPhoto(photo: ProgressPhoto, modifier: Modifier = Modifier) {
    val bitmap by rememberPhotoBitmap(photo, thumbnail = true)
    Box(modifier.fillMaxSize().background(MaterialTheme.colorScheme.secondaryContainer)) {
        bitmap?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
    }
}

/** Soft shade towards the bottom of a tile, starting at [from] (0–1), so a caption stays readable on any photo. */
@Composable
fun MosaicShade(modifier: Modifier = Modifier, from: Float = 0.5f) {
    Box(
        modifier.fillMaxSize().background(
            Brush.verticalGradient(from to Color.Transparent, 1f to ChallengorColors.NearBlack.copy(alpha = 0.7f)),
        ),
    )
}
