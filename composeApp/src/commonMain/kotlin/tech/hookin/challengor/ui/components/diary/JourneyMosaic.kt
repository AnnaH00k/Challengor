package tech.hookin.challengor.ui.components.diary

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ShareNetwork
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.components.mosaic.MosaicPhoto
import tech.hookin.challengor.ui.components.mosaic.MosaicShade
import tech.hookin.challengor.ui.components.mosaic.StaggeredGrid
import tech.hookin.challengor.ui.components.mosaic.photoAspect
import tech.hookin.challengor.ui.theme.ChallengorColors
import tech.hookin.challengor.ui.utils.plural

/** Tiles shown before "Show all", so a long journey doesn't push the rest of the page away. */
private const val COLLAPSED_TILES = 24

/** "Journey" heading with "12 photos · 9 days" underneath and, if [onShare] is set, a share button. */
@Composable
fun JourneyTitle(journey: Journey, modifier: Modifier = Modifier, onShare: (() -> Unit)? = null) {
    Row(modifier = modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Journey",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Text(
                "${plural(journey.photoCount, "photo")} · ${plural(journey.dayCount, "day")}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
            )
        }
        if (onShare != null) {
            IconButton(onClick = onShare) {
                Icon(PhosphorIcons.Regular.ShareNetwork, contentDescription = "Share your journey")
            }
        }
    }
}

/**
 * All photos of a [Journey] as a two-column staggered mosaic, oldest first, each labelled with its day.
 * Long journeys start collapsed to [COLLAPSED_TILES] tiles. Tapping a tile opens [PhotoViewer] over the whole
 * journey; [onDeletePhoto] is offered there while every photo's day is still editable.
 */
@Composable
fun JourneyMosaic(
    journey: Journey,
    modifier: Modifier = Modifier,
    onDeletePhoto: ((ProgressPhoto) -> Unit)? = null,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    val shown = if (expanded) journey.photos else journey.photos.take(COLLAPSED_TILES)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        StaggeredGrid(shown, aspect = { photoAspect(it.photo) }) { item ->
            MosaicPhoto(item.photo, Modifier.clickable { viewerIndex = journey.photos.indexOf(item) })
            MosaicShade(from = 0.6f)
            Text(
                "Day ${item.dayNumber}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = ChallengorColors.Sage,
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
            )
        }
        if (journey.photoCount > shown.size) {
            TextButton(onClick = { expanded = true }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("Show all ${journey.photoCount} photos")
            }
        }
    }

    viewerIndex?.let { index ->
        PhotoViewer(
            photos = journey.photos.map { it.photo },
            initialIndex = index,
            onDismiss = { viewerIndex = null },
            onDelete = onDeletePhoto?.takeIf { journey.photos.all { it.editable } },
        )
    }
}
