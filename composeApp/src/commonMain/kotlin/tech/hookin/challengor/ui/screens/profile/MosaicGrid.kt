package tech.hookin.challengor.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.ui.components.mosaic.MosaicPhoto
import tech.hookin.challengor.ui.components.mosaic.MosaicShade
import tech.hookin.challengor.ui.components.mosaic.StaggeredGrid
import tech.hookin.challengor.ui.theme.ChallengorColors

/** The profile's photo mosaic: two staggered columns; [mosaicOf] caps the number of tiles. */
@Composable
fun MosaicGrid(tiles: List<MosaicTile>, onOpenChallenge: (String) -> Unit, modifier: Modifier = Modifier) {
    StaggeredGrid(tiles, aspect = { it.aspect }, modifier = modifier) { tile ->
        MosaicTileView(tile, Modifier.fillMaxSize().clickable { onOpenChallenge(tile.challengeId) })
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
