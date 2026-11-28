package tech.hookin.challengor.ui.components.worklapse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.VideoCamera
import tech.hookin.challengor.model.WorkTimelapse
import tech.hookin.challengor.ui.components.diary.PhotoShape
import tech.hookin.challengor.ui.theme.ChallengorColors
import tech.hookin.challengor.ui.utils.formatDuration
import tech.hookin.challengor.ui.utils.short

/** A work timelapse in the challenge's video list, with the task it was recorded for. */
data class WorkLapseItem(val record: WorkTimelapse, val taskTitle: String)

/** The participant's work timelapses, newest first; tap opens one. Shows nothing without any. */
@Composable
fun WorkLapseTiles(items: List<WorkLapseItem>, onOpen: (id: String) -> Unit, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items.forEach { item -> WorkLapseTile(item, onClick = { onOpen(item.record.id) }) }
    }
}

@Composable
private fun WorkLapseTile(item: WorkLapseItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(56.dp).background(ChallengorColors.ForestDeep, PhotoShape), contentAlignment = Alignment.Center) {
            Icon(PhosphorIcons.Regular.VideoCamera, contentDescription = null, tint = ChallengorColors.Sage, modifier = Modifier.size(28.dp))
        }
        Column {
            Text("Work timelapse", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                listOf(item.taskTitle, item.record.date.short(), formatDuration(item.record.recordedMs))
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
