package tech.hookin.challengor.ui.screens.worklapse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Trash
import kotlinx.coroutines.launch
import tech.hookin.challengor.model.CameraFacing
import tech.hookin.challengor.ui.components.BackTopBar
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.MainButton
import tech.hookin.challengor.ui.components.RewardedPlacement
import tech.hookin.challengor.ui.components.rememberAdGate
import tech.hookin.challengor.ui.screens.challenge.ConfirmDialog
import tech.hookin.challengor.ui.theme.ChallengorColors
import tech.hookin.challengor.ui.utils.formatDuration
import tech.hookin.challengor.ui.utils.long
import tech.hookin.challengor.ui.utils.plural
import tech.hookin.challengor.ui.utils.rememberVideoSharer
import tech.hookin.challengor.worklapse.LoopingVideoPlayer
import tech.hookin.challengor.worklapse.rememberVideoGallerySaver
import kotlin.math.roundToInt

/**
 * A work timelapse: plays its video (made here after the recording was stopped) and saves it to the
 * gallery (after a short ad, unless ad-free), shares it (free) or deletes it.
 */
@Composable
fun WorkLapseScreen(viewModel: WorkLapseViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val shareVideo = rememberVideoSharer()
    val saveToGallery = rememberVideoGallerySaver()
    val adGate = rememberAdGate(RewardedPlacement.SAVE_VIDEO)
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun say(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    /** Runs [use] with the video's bytes, or says it couldn't be made. */
    fun withVideo(use: (ByteArray) -> Unit) {
        busy = true
        scope.launch {
            val video = viewModel.videoBytes()
            busy = false
            if (video != null) use(video) else say("The video couldn't be created.")
        }
    }

    Scaffold(
        topBar = {
            BackTopBar(
                title = "Work timelapse",
                onBack = onBack,
                actions = {
                    if (state.record != null) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(PhosphorIcons.Regular.Trash, contentDescription = "Delete work timelapse")
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        val record = state.record
        if (record == null) {
            Box(Modifier.padding(padding)) { EmptyState("This work timelapse doesn't exist anymore.") }
            return@Scaffold
        }
        BoxWithConstraints(Modifier.padding(padding).fillMaxSize()) {
        // The video fits the screen with the buttons below it, instead of pushing them out of sight.
        val videoMaxHeight = (maxHeight - VideoReservedHeight).coerceIn(240.dp, 560.dp)
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                listOf(state.taskTitle, state.challengeTitle).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            Text(
                buildString {
                    append(record.date.long())
                    append(" · ")
                    append(formatDuration(record.recordedMs))
                    append(" recorded with the ")
                    append(if (record.camera == CameraFacing.FRONT) "front" else "back")
                    append(" camera")
                },
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
            )
            Box(
                modifier = Modifier
                    .widthIn(max = 360.dp)
                    .heightIn(max = videoMaxHeight)
                    .aspectRatio(9f / 16f, matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(16.dp))
                    .background(ChallengorColors.NearBlack),
                contentAlignment = Alignment.Center,
            ) {
                val video = state.video
                when {
                    !record.finished -> Message("Still recording. Tap Stop on the bubble to make the video.")
                    video.path != null -> LoopingVideoPlayer(video.path, Modifier.fillMaxSize())
                    video.failed -> Message("The video couldn't be made. Its frames may not be on this device.")
                    else -> Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Message("Making your timelapse…")
                        LinearProgressIndicator(
                            progress = { video.progress ?: 0f },
                            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                            color = ChallengorColors.Sage,
                        )
                    }
                }
            }
            if (record.finished && state.video.path != null) {
                Text(
                    "${state.videoSeconds.roundToInt().coerceAtLeast(1)} s video · ${plural(record.frameCount, "frame")}",
                    style = MaterialTheme.typography.labelSmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (saveToGallery != null) {
                        MainButton(
                            text = "Save to gallery",
                            enabled = !busy,
                            onClick = {
                                adGate {
                                    withVideo { mp4 ->
                                        saveToGallery(state.videoFileName(), mp4) { saved ->
                                            say(if (saved) "Saved to your gallery" else "The video couldn't be saved.")
                                        }
                                    }
                                }
                            },
                        )
                    }
                    if (shareVideo != null) {
                        MainButton(
                            text = "Share",
                            enabled = !busy,
                            onClick = { withVideo { mp4 -> shareVideo(state.videoFileName(), mp4) } },
                        )
                    }
                }
            }
        }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete work timelapse?",
            text = "The recording and its video are removed from this device. Videos you saved to the gallery stay.",
            confirmLabel = "Delete",
            onConfirm = {
                confirmDelete = false
                scope.launch { if (viewModel.delete()) onBack() }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

/** Room for the titles above the video and the buttons below it. */
private val VideoReservedHeight = 230.dp

@Composable
private fun Message(text: String) {
    Text(text, color = ChallengorColors.Sage, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
}
