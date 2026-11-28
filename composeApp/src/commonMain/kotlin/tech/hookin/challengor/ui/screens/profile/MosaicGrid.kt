package tech.hookin.challengor.ui.screens.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.components.diary.PhotoShape
import tech.hookin.challengor.ui.components.diary.rememberPhotoBitmap
import tech.hookin.challengor.ui.theme.ChallengorColors

private val Gap = 8.dp

/**
 * The profile's photo mosaic: two staggered columns. Not lazy, so it can sit inside the profile's
 * list; [mosaicOf] caps the number of tiles.
 */
@Composable
fun MosaicGrid(tiles: List<MosaicTile>, onOpenChallenge: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Gap)) {
        staggered(tiles).forEach { column ->
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Gap)) {
                column.forEach { tile ->
                    MosaicTileView(tile, Modifier.fillMaxWidth().aspectRatio(1f / tile.aspect)) {
                        onOpenChallenge(tile.challengeId)
                    }
                }
            }
        }
    }
}

@Composable
private fun MosaicTileView(tile: MosaicTile, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier = modifier.clip(PhotoShape).clickable(onClick = onClick)) {
        when (tile) {
            is MosaicTile.Cover -> {
                MosaicPhoto(tile.photo)
                // Soft shade at the bottom so the title stays readable on any photo.
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0.5f to Color.Transparent, 1f to ChallengorColors.NearBlack.copy(alpha = 0.7f)),
                    ),
                )
                TileCaption(tile.title, tile.label, ChallengorColors.Sage, Modifier.align(Alignment.BottomStart))
            }
            is MosaicTile.Extra -> MosaicPhoto(tile.photo)
            is MosaicTile.Typographic -> {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.secondaryContainer))
                TileCaption(
                    title = tile.title,
                    label = tile.label,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
    }
}

@Composable
private fun MosaicPhoto(photo: ProgressPhoto) {
    val bitmap by rememberPhotoBitmap(photo, thumbnail = true)
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.secondaryContainer))
    bitmap?.let { Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()) }
}

@Composable
private fun TileCaption(title: String, label: String, color: Color, modifier: Modifier) {
    Column(modifier = modifier.padding(12.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Text(label, style = MaterialTheme.typography.labelSmall, color = color.copy(alpha = 0.8f))
    }
}
