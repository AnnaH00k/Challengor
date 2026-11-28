package tech.hookin.challengor.ui.screens.timelapse

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretDown
import com.adamglin.phosphoricons.regular.CheckCircle
import com.adamglin.phosphoricons.regular.Trash
import kotlinx.coroutines.launch
import tech.hookin.challengor.data.TimelapseError
import tech.hookin.challengor.model.MIN_TIMELAPSE_FRAMES
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.components.BackTopBar
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.MainButton
import tech.hookin.challengor.ui.components.MaxContentWidth
import tech.hookin.challengor.ui.components.SectionTitle
import tech.hookin.challengor.ui.components.chipColors
import tech.hookin.challengor.ui.components.diary.PhotoShape
import tech.hookin.challengor.ui.components.diary.PhotoThumbnail
import tech.hookin.challengor.ui.components.diary.TimelapsePlayer
import tech.hookin.challengor.ui.screens.challenge.ConfirmDialog
import tech.hookin.challengor.ui.share.ShareFormat
import tech.hookin.challengor.ui.theme.ChallengorColors
import tech.hookin.challengor.ui.utils.long
import tech.hookin.challengor.ui.utils.rememberVideoSharer

/**
 * Makes a timelapse from the journey's photos: pick the frames, set the speed while watching the
 * preview, save it, show it on a diary day and share it as a video (phones only).
 */
@Composable
fun TimelapseEditorScreen(viewModel: TimelapseEditorViewModel, onBack: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val shareVideo = rememberVideoSharer()
    var confirmDelete by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var format by remember { mutableStateOf(ShareFormat.STORY) }

    fun say(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    Scaffold(
        topBar = {
            BackTopBar(
                title = if (state.saved == null) "New collage video" else "Collage video",
                onBack = onBack,
                actions = {
                    if (state.saved != null) {
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(PhosphorIcons.Regular.Trash, contentDescription = "Delete collage video")
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        if (state.challengeTitle == null) {
            Box(Modifier.padding(padding)) { EmptyState("This challenge doesn't exist anymore.") }
            return@Scaffold
        }
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(76.dp),
                modifier = Modifier.fillMaxSize().widthIn(max = MaxContentWidth),
                contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 96.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                fullWidth("preview") { Preview(state, viewModel) }
                fullWidth("actions") {
                    Actions(
                        state = state,
                        exporting = exporting,
                        format = format,
                        onFormat = { format = it },
                        canShare = shareVideo != null && state.exportSupported,
                        onSave = {
                            scope.launch { say(viewModel.save()?.message() ?: "Collage video saved") }
                        },
                        onShare = {
                            exporting = true
                            scope.launch {
                                val video = viewModel.exportVideo(format)
                                exporting = false
                                if (video != null) shareVideo?.invoke(state.videoFileName(), video) else say("The video couldn't be created.")
                            }
                        },
                    )
                }
                fullWidth("diary") {
                    DiaryDayChoice(state) { date ->
                        scope.launch {
                            if (!viewModel.attach(date)) say("Couldn't change the diary day.")
                        }
                    }
                }
                fullWidth("frames-title") { FramesTitle(state, viewModel) }
                items(state.photos, key = { it.id }) { photo ->
                    FrameTile(photo, selected = photo.id in state.selectedIds, onToggle = { viewModel.toggle(photo.id) })
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete collage video?",
            text = "Your photos stay; only the collage video is removed.",
            confirmLabel = "Delete",
            onConfirm = {
                confirmDelete = false
                scope.launch { if (viewModel.delete()) onBack() }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

private fun LazyGridScope.fullWidth(key: String, content: @Composable () -> Unit) =
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
private fun Preview(state: TimelapseEditorUiState, viewModel: TimelapseEditorViewModel) {
    val frames = state.frames
    if (frames.size < MIN_TIMELAPSE_FRAMES) {
        EmptyState("Pick at least $MIN_TIMELAPSE_FRAMES photos below to see your collage video.")
        return
    }
    TimelapsePlayer(photos = frames, fps = state.fps, onFpsChange = viewModel::setFps)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Actions(
    state: TimelapseEditorUiState,
    exporting: Boolean,
    format: ShareFormat,
    onFormat: (ShareFormat) -> Unit,
    canShare: Boolean,
    onSave: () -> Unit,
    onShare: () -> Unit,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        if (state.photosOff && state.saved == null) {
            Text(
                "The creator of this challenge turned photos off, so no new collage videos can be made.",
                color = MaterialTheme.colorScheme.error,
            )
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.Center,
        ) {
            MainButton(
                text = if (state.saved != null && !state.dirty) "Saved" else "Save",
                enabled = state.canSave && state.dirty,
                onClick = onSave,
            )
            if (canShare) {
                MainButton(
                    text = if (exporting) "Creating video…" else "Share video",
                    enabled = state.canSave && !exporting,
                    onClick = onShare,
                )
            }
        }
        if (canShare) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ShareFormat.entries.forEach { option ->
                    FilterChip(
                        selected = option == format,
                        onClick = { onFormat(option) },
                        label = { Text(option.label) },
                        colors = chipColors(),
                    )
                }
            }
        } else {
            Text(
                "Videos can be made in the phone apps. Here you can watch your collage video.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** "Show in diary: Day 12 · Mar 3, 2026" with a menu of the participant's days. */
@Composable
private fun DiaryDayChoice(state: TimelapseEditorUiState, onChoose: (kotlinx.datetime.LocalDate?) -> Unit) {
    if (state.attachDays.isEmpty() || !state.canSave) return
    var open by remember { mutableStateOf(false) }
    val current = state.attachedDay
    Row(
        modifier = Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Show in your diary", style = MaterialTheme.typography.labelLarge)
            Text(current?.label() ?: "Not in the diary", style = MaterialTheme.typography.bodySmall)
        }
        Icon(PhosphorIcons.Regular.CaretDown, contentDescription = "Choose a diary day")
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text("Not in the diary", fontWeight = if (current == null) FontWeight.Bold else null) },
                onClick = { open = false; if (current != null) onChoose(null) },
            )
            state.attachDays.forEach { day ->
                DropdownMenuItem(
                    text = { Text(day.label(), fontWeight = if (day == current) FontWeight.Bold else null) },
                    onClick = { open = false; if (day != current) onChoose(day.date) },
                )
            }
        }
    }
}

private fun AttachDay.label() = "Day $dayNumber · ${date.long()}"

@Composable
private fun FramesTitle(state: TimelapseEditorUiState, viewModel: TimelapseEditorViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            SectionTitle("Frames")
            Text(
                "${state.selectedIds.size} of ${state.photos.size} photos · tap to leave one out",
                style = MaterialTheme.typography.labelMedium,
            )
        }
        if (state.selectedIds.size < state.photos.size) {
            TextButton(onClick = viewModel::selectAll) { Text("All") }
        } else {
            TextButton(onClick = viewModel::selectNone) { Text("None") }
        }
    }
}

/** A photo of the frame picker; left-out photos are faded. */
@Composable
private fun FrameTile(photo: ProgressPhoto, selected: Boolean, onToggle: () -> Unit) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .then(if (selected) Modifier.border(2.dp, ChallengorColors.Sage, PhotoShape) else Modifier),
        contentAlignment = Alignment.TopEnd,
    ) {
        PhotoThumbnail(
            photo = photo,
            size = 76.dp,
            onClick = onToggle,
            modifier = Modifier.fillMaxSize().alpha(if (selected) 1f else 0.35f),
        )
        if (selected) {
            Icon(
                PhosphorIcons.Regular.CheckCircle,
                contentDescription = "Included",
                tint = ChallengorColors.Sage,
                modifier = Modifier.padding(4.dp).size(20.dp),
            )
        }
    }
}

private fun TimelapseError.message(): String = when (this) {
    TimelapseError.NOT_FOUND -> "This collage video doesn't exist anymore."
    TimelapseError.PHOTOS_OFF -> "Photos are turned off for this challenge."
    TimelapseError.TOO_FEW_FRAMES -> "Pick at least $MIN_TIMELAPSE_FRAMES photos."
}
