package tech.hookin.challengor.ui.components.diary

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.FilmStrip
import tech.hookin.challengor.model.MIN_TIMELAPSE_FRAMES

/**
 * Under the journey: the participant's collage videos (tap to edit) and "Create collage video", which is
 * offered from [MIN_TIMELAPSE_FRAMES] photos on and only while the challenge allows photos.
 */
@Composable
fun JourneyTimelapses(
    journey: Journey,
    timelapses: List<DiaryTimelapse>,
    photosEnabled: Boolean,
    onOpen: (timelapseId: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val canCreate = photosEnabled && journey.photoCount >= MIN_TIMELAPSE_FRAMES
    if (!canCreate && timelapses.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        timelapses.forEach { item -> TimelapseTile(item, onClick = { onOpen(item.timelapse.id) }) }
        if (canCreate) {
            OutlinedButton(onClick = { onOpen(null) }, modifier = Modifier.fillMaxWidth()) {
                Icon(PhosphorIcons.Regular.FilmStrip, contentDescription = null)
                Text("Create collage video", modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}
