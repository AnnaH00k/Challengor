package tech.hookin.challengor.ui.components.diary

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Camera
import com.adamglin.phosphoricons.regular.Image
import com.adamglin.phosphoricons.regular.Plus
import kotlinx.coroutines.delay
import tech.hookin.challengor.data.PhotoError
import tech.hookin.challengor.model.MAX_NOTE_LENGTH
import tech.hookin.challengor.model.MAX_PHOTOS_PER_DAY
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.ui.utils.keepsFocusOnTap

private const val NOTE_SAVE_DELAY_MILLIS = 600L
private const val ERROR_VISIBLE_MILLIS = 4_000L

/** The counter only appears this close to [MAX_NOTE_LENGTH]. */
private const val COUNTER_THRESHOLD = 40

/**
 * The diary of one challenge day, compact enough to sit under its tasks: a one-line note that
 * saves itself, plus up to [MAX_PHOTOS_PER_DAY] photos. Without [actions] the day is read-only
 * and only shows what's there (or nothing at all).
 */
@Composable
fun DayDiaryRow(
    note: String,
    photos: List<ProgressPhoto>,
    actions: DiaryActions?,
    modifier: Modifier = Modifier,
    placeholder: String = "How did today go?",
) {
    // With neither part allowed by the creator, the day only shows what was written earlier.
    if (actions == null || (!actions.notesEnabled && !actions.photosEnabled)) {
        if (note.isNotBlank() || photos.isNotEmpty()) {
            Column(modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (photos.isNotEmpty()) PhotoStrip(photos)
                if (note.isNotBlank()) QuotedNote(note)
            }
        }
        return
    }

    // A fresh field per day, so a pending save never lands on another day.
    key(actions.participationId, actions.date) {
        var error by remember { mutableStateOf<PhotoError?>(null) }
        LaunchedEffect(error) {
            if (error != null) {
                delay(ERROR_VISIBLE_MILLIS)
                error = null
            }
        }
        Column(modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (actions.notesEnabled) {
                NoteField(note, actions.setNote, placeholder)
            } else if (note.isNotBlank()) {
                QuotedNote(note)
            }
            if (!actions.photosEnabled) {
                if (photos.isNotEmpty()) PhotoStrip(photos)
            } else if (actions.canAddPhotos) {
                PhotoStrip(photos, onDelete = { actions.deletePhoto(it.id) }) {
                    if (photos.size < MAX_PHOTOS_PER_DAY) {
                        AddPhotoButton(onPicked = { bytes ->
                            if (bytes == null) error = PhotoError.UNREADABLE else actions.addPhoto(bytes) { error = it }
                        })
                    }
                }
            } else {
                // The web: photos synced from the apps show, new ones are taken in the app.
                if (photos.isNotEmpty()) PhotoStrip(photos, onDelete = { actions.deletePhoto(it.id) })
                Hint("Photos are available in the app")
            }
            error?.let { Text(it.message, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error) }
        }
    }
}

/**
 * A day's photos in a row; tapping one opens them full-screen.
 * [trailing] comes after the photos, e.g. an add button. Pass [onDelete] to allow deleting in the viewer.
 */
@Composable
fun PhotoStrip(
    photos: List<ProgressPhoto>,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    onDelete: ((ProgressPhoto) -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    var viewing by remember { mutableStateOf<Int?>(null) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        photos.forEachIndexed { index, photo ->
            PhotoThumbnail(photo, size = size, onClick = { viewing = index })
        }
        trailing()
    }
    viewing?.let { index ->
        PhotoViewer(photos, initialIndex = index, onDismiss = { viewing = null }, onDelete = onDelete)
    }
}

/** A diary line as a quote. */
@Composable
fun QuotedNote(text: String, modifier: Modifier = Modifier) {
    Text(
        text = "“$text”",
        modifier = modifier,
        style = MaterialTheme.typography.bodyMedium,
        fontStyle = FontStyle.Italic,
    )
}

/** One line of text that saves shortly after typing stops, when it loses focus and when it leaves the screen. */
@Composable
private fun NoteField(note: String, onSave: (String) -> Unit, placeholder: String) {
    val colors = MaterialTheme.colorScheme
    val focusManager = LocalFocusManager.current
    var text by remember { mutableStateOf(note) }
    var focused by remember { mutableStateOf(false) }
    val saved by rememberUpdatedState(note)
    val save by rememberUpdatedState(onSave)
    fun saveIfChanged() {
        if (text.trim() != saved) save(text)
    }

    // Changes from elsewhere (e.g. the same day on another screen) show up unless the user is typing.
    LaunchedEffect(note) { if (!focused) text = note }
    LaunchedEffect(text) {
        delay(NOTE_SAVE_DELAY_MILLIS)
        saveIfChanged()
    }
    DisposableEffect(Unit) { onDispose { saveIfChanged() } }

    Column {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(MAX_NOTE_LENGTH) },
            modifier = Modifier
                .fillMaxWidth()
                .keepsFocusOnTap()
                .onFocusChanged {
                    if (focused && !it.isFocused) saveIfChanged()
                    focused = it.isFocused
                },
            placeholder = { Text(placeholder) },
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium,
            shape = MaterialTheme.shapes.medium,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = colors.primary,
                unfocusedBorderColor = colors.outlineVariant,
                focusedContainerColor = colors.surface,
                unfocusedContainerColor = colors.surface,
                cursorColor = colors.primary,
                focusedPlaceholderColor = colors.onSurface.copy(alpha = 0.6f),
                unfocusedPlaceholderColor = colors.onSurface.copy(alpha = 0.6f),
            ),
        )
        if (text.length >= MAX_NOTE_LENGTH - COUNTER_THRESHOLD) {
            Text(
                text = "${text.length} / $MAX_NOTE_LENGTH",
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, end = 4.dp),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.End,
                color = if (text.length >= MAX_NOTE_LENGTH) colors.error else colors.onSurface.copy(alpha = 0.7f),
            )
        }
    }
}

/** An outlined empty tile in the photo row:opens the gallery, or on phones asks camera or gallery first. */
@Composable
private fun AddPhotoButton(onPicked: (ByteArray?) -> Unit, size: Dp = 56.dp) {
    val picker = rememberPhotoPicker(onPicked)
    var menuOpen by remember { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Box {
        Box(
            modifier = Modifier
                .size(size)
                .clip(PhotoShape)
                .border(1.dp, colors.outlineVariant, PhotoShape)
                .clickable { if (picker.takePhoto != null) menuOpen = true else picker.chooseFromGallery() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (picker.takePhoto != null) PhosphorIcons.Regular.Camera else PhosphorIcons.Regular.Plus,
                contentDescription = "Add photo",
                tint = colors.onSurface.copy(alpha = 0.7f),
            )
        }
        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
            picker.takePhoto?.let { takePhoto ->
                DropdownMenuItem(
                    text = { Text("Take photo") },
                    leadingIcon = { Icon(PhosphorIcons.Regular.Camera, contentDescription = null) },
                    onClick = { menuOpen = false; takePhoto() },
                )
            }
            DropdownMenuItem(
                text = { Text("Choose from gallery") },
                leadingIcon = { Icon(PhosphorIcons.Regular.Image, contentDescription = null) },
                onClick = { menuOpen = false; picker.chooseFromGallery() },
            )
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
}
