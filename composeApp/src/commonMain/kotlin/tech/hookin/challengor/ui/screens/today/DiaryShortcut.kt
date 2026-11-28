package tech.hookin.challengor.ui.screens.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import tech.hookin.challengor.model.MAX_NOTE_LENGTH
import tech.hookin.challengor.ui.components.diary.DiaryActions
import tech.hookin.challengor.ui.components.diary.rememberPhotoPicker
import tech.hookin.challengor.ui.navigation.AppLinks
import tech.hookin.challengor.ui.navigation.DiaryRequest
import tech.hookin.challengor.ui.theme.SheetSystemBarsEffect

/**
 * Starts the diary entry asked for from outside the app (the note and camera buttons of the Live
 * Activity): a note sheet with the keyboard up, or the camera. Waits until Today shows the requested
 * day; if that day has no such challenge, or the creator turned the diary part off, Today just stays open.
 */
@Composable
internal fun DiaryShortcut(state: TodayUiState, viewModel: TodayViewModel) {
    val request by AppLinks.diary.collectAsStateWithLifecycle()
    var noteFor by remember { mutableStateOf<Pair<DayChecklist, DiaryActions>?>(null) }
    var photoFor by remember { mutableStateOf<DiaryActions?>(null) }
    val picker = rememberPhotoPicker { bytes -> if (bytes != null) photoFor?.addPhoto?.invoke(bytes) {} }

    // Step 1: show the requested day, then take the request over, so later data changes can't cancel it.
    var target by remember { mutableStateOf<DiaryRequest?>(null) }
    LaunchedEffect(request, state.selectedDate) {
        val wanted = request ?: return@LaunchedEffect
        if (state.selectedDate != wanted.date) {
            viewModel.selectDate(wanted.date) // Runs again once Today shows that day.
            return@LaunchedEffect
        }
        AppLinks.consumeDiary()
        target = wanted
    }

    // Step 2: once the app is fully in front, open the note or the camera.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentState by rememberUpdatedState(state)
    LaunchedEffect(target) {
        val wanted = target ?: return@LaunchedEffect
        // The link arrives while the app is still coming to the front; iOS refuses to present the
        // camera (and the keyboard) until it is fully active.
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        delay(FOREGROUND_SETTLE_MILLIS)
        target = null
        val item = currentState.active.find { it.participation.id == wanted.participationId && it.editable }
            ?: return@LaunchedEffect
        val diary = viewModel.diaryActions(item.participation.id, item.date)
        when (wanted.kind) {
            DiaryRequest.Kind.NOTE -> if (diary.notesEnabled) noteFor = item to diary
            DiaryRequest.Kind.PHOTO -> if (diary.photosEnabled && diary.photosSupported) {
                photoFor = diary
                (picker.takePhoto ?: picker.chooseFromGallery).invoke()
            }
        }
    }

    noteFor?.let { (item, diary) -> NoteSheet(item, diary) { noteFor = null } }
}

private const val FOREGROUND_SETTLE_MILLIS = 400L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteSheet(item: DayChecklist, diary: DiaryActions, onClose: () -> Unit) {
    var text by remember { mutableStateOf(item.note) }
    val focus = remember { FocusRequester() }
    val save = {
        if (text.trim() != item.note) diary.setNote(text)
        onClose()
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = save, sheetState = sheetState) {
        SheetSystemBarsEffect()
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(item.challenge.title, style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(MAX_NOTE_LENGTH) },
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text("How did today go?") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                minLines = 2,
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) { Text("Cancel") }
                Button(onClick = save) { Text("Save") }
            }
        }
    }
    // Focus (and so the keyboard) only once the sheet is up; earlier requests are dropped.
    LaunchedEffect(Unit) {
        snapshotFlow { sheetState.currentValue }.first { it == SheetValue.Expanded }
        focus.requestFocus()
    }
}
