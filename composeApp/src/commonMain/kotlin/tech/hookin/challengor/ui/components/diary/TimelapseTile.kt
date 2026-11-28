package tech.hookin.challengor.ui.components.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.PlayCircle
import com.adamglin.phosphoricons.regular.X
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.theme.ChallengorColors
import tech.hookin.challengor.ui.utils.plural
import kotlin.math.roundToInt

/** A timelapse in a list or diary day: its first frame with a play sign, frames and speed. Tap plays it. */
@Composable
fun TimelapseTile(item: DiaryTimelapse, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    var playing by remember { mutableStateOf(false) }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable { if (onClick != null) onClick() else playing = true }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            item.frames.firstOrNull()?.let { PhotoThumbnail(it, size = 56.dp) }
            Box(Modifier.size(56.dp).background(Color.Black.copy(alpha = 0.3f), PhotoShape))
            Icon(PhosphorIcons.Regular.PlayCircle, contentDescription = null, tint = ChallengorColors.Sage, modifier = Modifier.size(28.dp))
        }
        Column {
            Text("Collage video", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                "${plural(item.frames.size, "photo")} · ${item.timelapse.fps.roundToInt()} fps",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    if (playing) TimelapseDialog(item.frames, item.timelapse.fps, onDismiss = { playing = false })
}

/**
 * Full-screen playback of a timelapse. The speed can be changed freely while watching; that
 * only affects this viewing, the saved speed stays.
 */
@Composable
fun TimelapseDialog(frames: List<ProgressPhoto>, fps: Float, onDismiss: () -> Unit) {
    var speed by remember { mutableFloatStateOf(fps) }
    val content = ChallengorColors.Sage
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(ChallengorColors.NearBlack).safeDrawingPadding()) {
            TimelapsePlayer(
                photos = frames,
                fps = speed,
                onFpsChange = { speed = it },
                contentColor = content,
                fullSize = true,
                modifier = Modifier.align(Alignment.Center).widthIn(max = 600.dp).padding(16.dp),
            )
            IconButton(
                onClick = onDismiss,
                colors = IconButtonDefaults.iconButtonColors(contentColor = content),
                modifier = Modifier.padding(8.dp),
            ) { Icon(PhosphorIcons.Regular.X, contentDescription = "Close") }
        }
    }
}
