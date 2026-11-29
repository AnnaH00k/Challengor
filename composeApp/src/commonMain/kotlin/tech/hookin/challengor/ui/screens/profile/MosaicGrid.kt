package tech.hookin.challengor.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.ui.components.mosaic.MOSAIC_PAGE
import tech.hookin.challengor.ui.components.mosaic.MosaicPhoto
import tech.hookin.challengor.ui.components.mosaic.MosaicShade
import tech.hookin.challengor.ui.components.mosaic.StaggeredGrid
import tech.hookin.challengor.ui.theme.ChallengorColors

/**
 * The profile's photo mosaic: two staggered columns, [MOSAIC_PAGE] tiles at first and more on request.
 * Each challenge shows a random one of its photos, chosen by [seed] (see [withRandomPhotos]).
 */
@Composable
fun MosaicGrid(mosaic: List<MosaicTile>, seed: Int, onOpenChallenge: (String) -> Unit, modifier: Modifier = Modifier) {
    var shown by rememberSaveable { mutableIntStateOf(MOSAIC_PAGE) }
    val tiles = remember(mosaic, seed) { mosaic.withRandomPhotos(seed) }
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        StaggeredGrid(tiles.take(shown), aspect = { it.aspect }) { tile ->
            MosaicTileView(tile, Modifier.fillMaxSize().clickable { onOpenChallenge(tile.challengeId) })
        }
        if (tiles.size > shown) {
            TextButton(onClick = { shown += MOSAIC_PAGE }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Show more")
            }
        }
    }
}

@Composable
private fun MosaicTileView(tile: MosaicTile, modifier: Modifier) {
    Box(modifier = modifier) {
        when (tile) {
            is MosaicTile.Cover -> {
                MosaicPhoto(tile.photo)
                MosaicShade()
                TileCaption(tile.title, tile.label, ChallengorColors.Sage, Modifier.align(Alignment.BottomStart))
            }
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
