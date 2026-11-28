package tech.hookin.challengor.ui.components.diary

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Pause
import com.adamglin.phosphoricons.regular.Play
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import tech.hookin.challengor.model.MAX_TIMELAPSE_FPS
import tech.hookin.challengor.model.MIN_TIMELAPSE_FPS
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.clampTimelapseFps
import tech.hookin.challengor.ui.theme.ChallengorColors
import tech.hookin.challengor.ui.utils.short
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.time.TimeSource

/**
 * Plays [photos] as a looping timelapse at [fps] frames per second, with play/pause, a scrub bar
 * and a speed slider from 1 to 60 fps. The speed slider changes only [fps] via [onFpsChange]; the
 * caller decides whether that is saved (editor) or just for this viewing (diary).
 * [contentColor] is the colour of the controls, for light pages and the dark full-screen view.
 * [fullSize] plays the full photos instead of the previews, for the full-screen view.
 */
@Composable
fun TimelapsePlayer(
    photos: List<ProgressPhoto>,
    fps: Float,
    onFpsChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    autoPlay: Boolean = true,
    contentColor: Color = MaterialTheme.colorScheme.onBackground,
    fullSize: Boolean = false,
) {
    val frames = rememberTimelapseFrames(photos, fullSize)
    var index by remember(frames) { mutableIntStateOf(0) }
    var playing by remember(frames) { mutableStateOf(autoPlay) }
    var shown by remember(frames) { mutableStateOf<ImageBitmap?>(null) }
    val safeFps = clampTimelapseFps(fps)
    val count = frames.size

    // The next frame is decoded before it's due, so at up to 60 fps this keeps pace with the screen,
    // and a slow decode (full-size photos) just holds the current frame a little longer.
    LaunchedEffect(frames, playing, safeFps) {
        if (!playing || count < 2) return@LaunchedEffect
        while (isActive) {
            val started = TimeSource.Monotonic.markNow()
            val next = (index + 1) % count
            frames.frame(next)
            val wait = (1000f / safeFps).roundToLong() - started.elapsedNow().inWholeMilliseconds
            if (wait > 0) delay(wait)
            index = next
        }
    }
    LaunchedEffect(frames, index, frames.loadedCount > index) {
        frames.frame(index)?.let { shown = it }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(frameAspect(photos))
                .clip(PhotoShape)
                .background(ChallengorColors.NearBlack),
            contentAlignment = Alignment.Center,
        ) {
            shown?.let {
                Image(it, contentDescription = "Collage video frame", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            }
            if (shown == null) CircularProgressIndicator(color = ChallengorColors.Sage)
            photos.getOrNull(index)?.let { photo ->
                Text(
                    photo.date.short(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = ChallengorColors.Sage,
                    modifier = Modifier.align(Alignment.BottomStart).padding(10.dp),
                )
            }
            if (!frames.isLoaded) {
                Text(
                    "Loading ${frames.loadedCount} / $count",
                    style = MaterialTheme.typography.labelSmall,
                    color = ChallengorColors.Sage,
                    modifier = Modifier.align(Alignment.TopEnd).padding(10.dp),
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { playing = !playing }) {
                Icon(
                    if (playing) PhosphorIcons.Regular.Pause else PhosphorIcons.Regular.Play,
                    contentDescription = if (playing) "Pause" else "Play",
                    tint = contentColor,
                )
            }
            Slider(
                value = index.toFloat(),
                onValueChange = { playing = false; index = it.roundToInt().coerceIn(0, count - 1) },
                valueRange = 0f..(count - 1).coerceAtLeast(1).toFloat(),
                enabled = count > 1,
                colors = sliderColors(contentColor),
                modifier = Modifier.weight(1f),
            )
            Text(
                "${index + 1} / $count",
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
                modifier = Modifier.padding(start = 8.dp).width(64.dp),
            )
        }

        SpeedSlider(safeFps, count, onFpsChange, contentColor)
    }
}

/** "Speed · 12 fps · 2.0 s" with a slider from [MIN_TIMELAPSE_FPS] to [MAX_TIMELAPSE_FPS]. */
@Composable
fun SpeedSlider(fps: Float, frameCount: Int, onFpsChange: (Float) -> Unit, contentColor: Color = MaterialTheme.colorScheme.onBackground) {
    Column {
        Text(
            "Speed · ${fps.roundToInt()} fps · ${formatSeconds(frameCount / fps)}",
            style = MaterialTheme.typography.labelLarge,
            color = contentColor,
        )
        Slider(
            value = fps,
            onValueChange = { onFpsChange(it.roundToInt().toFloat()) },
            valueRange = MIN_TIMELAPSE_FPS..MAX_TIMELAPSE_FPS,
            colors = sliderColors(contentColor),
        )
    }
}

@Composable
private fun sliderColors(color: Color) = SliderDefaults.colors(
    thumbColor = color,
    activeTrackColor = color,
    inactiveTrackColor = color.copy(alpha = 0.25f),
)

/** The first photo's shape, kept between square-ish and tall so the controls stay on screen. */
private fun frameAspect(photos: List<ProgressPhoto>): Float {
    val first = photos.firstOrNull { it.width > 0 && it.height > 0 } ?: return 3f / 4f
    return (first.width.toFloat() / first.height).coerceIn(9f / 16f, 4f / 3f)
}

/** "0.4 s", "2.5 s", "1 min 12 s". */
internal fun formatSeconds(seconds: Float): String {
    val tenths = (seconds * 10).roundToInt()
    return if (tenths < 600) "${tenths / 10}.${tenths % 10} s" else "${tenths / 600} min ${(tenths % 600) / 10} s"
}
