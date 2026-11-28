package tech.hookin.challengor.ui.components.worklapse

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Pause
import com.adamglin.phosphoricons.regular.Play
import com.adamglin.phosphoricons.regular.Stop
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.utils.formatElapsed
import tech.hookin.challengor.worklapse.RecorderStatus
import tech.hookin.challengor.worklapse.WorkLapseCameraPreview
import tech.hookin.challengor.worklapse.WorkLapseCapture
import tech.hookin.challengor.ui.navigation.DemoLaunch
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import org.jetbrains.compose.resources.decodeToImageBitmap
import kotlin.math.roundToInt

private val Recording = Color(0xFFE5484D)

/**
 * The FaceTime-style bubble of a running work timelapse: the live camera picture with the recorded
 * time and Pause / Stop. Drawn above all screens (focus mode too); it can be dragged and snaps to the
 * nearest corner, and a tap makes it bigger or smaller again. Only inside the app: Challengor
 * doesn't draw over other apps. [onStopped] gets the stopped recording, to show its video.
 */
@Composable
fun RecordingBubble(onStopped: (workTimelapseId: String) -> Unit) {
    val container = LocalAppContainer.current
    val state by container.workLapseCapture.state.collectAsStateWithLifecycle()
    if (!state.active) return
    val recorder = container.workLapseRecorder

    var expanded by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (expanded) 150.dp else 96.dp)
    val height = width * (16f / 9f)
    val now by produceState(container.clock.nowMillis(), state.status) {
        while (true) {
            value = container.clock.nowMillis()
            delay(1_000)
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(12.dp)) {
        val density = LocalDensity.current
        val scope = rememberCoroutineScope()
        val maxX = with(density) { (maxWidth - width).toPx() }.coerceAtLeast(0f)
        val maxY = with(density) { (maxHeight - height).toPx() }.coerceAtLeast(0f)
        val position = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
        // Starts top right, below the app bars.
        // The faked recording of the debug screenshots sits bottom right, clear of focus mode's clock.
        var corner by remember { mutableStateOf(if (state.id == WorkLapseCapture.DEMO_RECORDING_ID) Corner.BOTTOM_END else Corner.TOP_END) }
        var placed by remember { mutableStateOf(false) }

        fun target(c: Corner) = Offset(if (c.end) maxX else 0f, if (c.bottom) maxY else with(density) { 56.dp.toPx() }.coerceAtMost(maxY))

        // Stays in its corner when the size or the screen changes.
        LaunchedEffect(maxX, maxY) {
            if (placed) position.animateTo(target(corner)) else position.snapTo(target(corner))
            placed = true
        }

        val shown = position.value.let { Offset(it.x.coerceIn(0f, maxX), it.y.coerceIn(0f, maxY)) }
        Box(
            modifier = Modifier
                .offset { IntOffset(shown.x.roundToInt(), shown.y.roundToInt()) }
                .size(width, height)
                .shadow(8.dp, RoundedCornerShape(18.dp))
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black)
                .pointerInput(maxX, maxY) {
                    detectDragGestures(
                        onDrag = { change, amount ->
                            change.consume()
                            // Read inside: the moves run one after another, so none is lost.
                            scope.launch {
                                val p = position.value
                                position.snapTo(Offset((p.x + amount.x).coerceIn(0f, maxX), (p.y + amount.y).coerceIn(0f, maxY)))
                            }
                        },
                        onDragEnd = {
                            val p = position.value
                            corner = Corner.nearest(p.x > maxX / 2, p.y > maxY / 2)
                            scope.launch { position.animateTo(target(corner)) }
                        },
                    )
                }
                .clickable { expanded = !expanded },
        ) {
            val demoFrame = remember { DemoLaunch.bubbleFrame?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } }
            if (demoFrame != null && state.id == WorkLapseCapture.DEMO_RECORDING_ID) {
                // Debug screenshots: a faked recording has no camera, so it shows a drawn frame.
                Image(demoFrame, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                WorkLapseCameraPreview(Modifier.fillMaxSize())
            }
            val paused = state.status == RecorderStatus.PAUSED
            if (paused) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
                    Text(
                        if (state.autoPaused) "Paused\ntap ▶ to go on" else "Paused",
                        color = Color.White,
                        fontSize = 11.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(Modifier.size(7.dp).background(if (paused) Color.White.copy(alpha = 0.6f) else Recording, CircleShape))
                Text(formatElapsed(state.elapsedMs(now)), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color.Black.copy(alpha = 0.35f)),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                IconButton(onClick = { if (paused) recorder.resume() else recorder.pause() }, modifier = Modifier.size(36.dp)) {
                    Icon(
                        if (paused) PhosphorIcons.Regular.Play else PhosphorIcons.Regular.Pause,
                        contentDescription = if (paused) "Resume recording" else "Pause recording",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
                IconButton(onClick = { recorder.stop()?.let(onStopped) }, modifier = Modifier.size(36.dp)) {
                    Icon(PhosphorIcons.Regular.Stop, contentDescription = "Stop recording", tint = Recording, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

private enum class Corner(val end: Boolean, val bottom: Boolean) {
    TOP_START(false, false), TOP_END(true, false), BOTTOM_START(false, true), BOTTOM_END(true, true);

    companion object {
        fun nearest(end: Boolean, bottom: Boolean) = entries.first { it.end == end && it.bottom == bottom }
    }
}

/**
 * After the app was killed during a recording: offers to make the video from the frames that were
 * saved, or to delete them. Asks about one recording at a time, once per app start.
 */
@Composable
fun WorkLapseLeftovers(onFinished: (workTimelapseId: String) -> Unit) {
    val container = LocalAppContainer.current
    var leftover by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        leftover = container.workLapses.leftovers(container.workLapseCapture.state.value.id).maxByOrNull { it.startedAt }?.id
    }
    val id = leftover ?: return
    fun next() {
        leftover = container.workLapses.leftovers(container.workLapseCapture.state.value.id).firstOrNull { it.id != id }?.id
    }
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Finish your work timelapse?") },
        text = { Text("Challengor was closed while it was recording. The frames recorded until then are saved.") },
        confirmButton = {
            TextButton(onClick = {
                scope.launch {
                    val ok = container.workLapses.finishLeftover(id)
                    next()
                    if (ok) onFinished(id)
                }
            }) { Text("Finish video") }
        },
        dismissButton = {
            TextButton(onClick = {
                scope.launch {
                    container.workLapses.delete(id)
                    next()
                }
            }) { Text("Delete") }
        },
    )
}
