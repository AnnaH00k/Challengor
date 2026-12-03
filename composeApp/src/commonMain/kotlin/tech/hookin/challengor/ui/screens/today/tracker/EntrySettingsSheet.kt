package tech.hookin.challengor.ui.screens.today.tracker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.ui.components.ChallengeColorSetting
import tech.hookin.challengor.ui.components.EntryBillableRow
import tech.hookin.challengor.ui.theme.SheetSystemBarsEffect

/** What the settings sheet of a tracker entry shows about its challenge and task. */
data class EntrySettings(
    val challengeId: String,
    val challengeTitle: String,
    val taskId: String,
    /** `null` if the task was removed from the challenge. */
    val taskTitle: String?,
    val trackingOnly: Boolean,
    /** The user created the challenge, so they may rename it and its tasks. */
    val canRename: Boolean,
    /** The user's own colour choice, `null` = automatic. */
    val pickedColor: Int?,
    /** The colour shown now. */
    val colorIndex: Int,
)

/**
 * Tapping a tracker entry: rename its challenge and task (if the user created the challenge) and pick
 * the challenge's colour, also for tasks that are done or challenges that have ended. The colour is
 * saved straight away; the names on Save. [onEditTimes] opens the entry's time sheet, if it can be edited.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntrySettingsSheet(
    settings: EntrySettings,
    onRenameChallenge: (String) -> Boolean,
    onRenameTask: (String) -> Boolean,
    onColor: (Int?) -> Unit,
    onEditTimes: (() -> Unit)?,
    onDismiss: () -> Unit,
    /** The tapped entry's "Billable" switch, saved right away; `null` hides it (its project isn't billed). */
    billable: Boolean? = null,
    onBillable: (Boolean) -> Unit = {},
) {
    var challengeName by remember { mutableStateOf(settings.challengeTitle) }
    var taskName by remember { mutableStateOf(settings.taskTitle.orEmpty()) }
    var failure by remember { mutableStateOf<String?>(null) }
    val taskLabel = if (settings.trackingOnly) "Task (description)" else "Task"
    val changed = challengeName.trim() != settings.challengeTitle || (settings.taskTitle != null && taskName.trim() != settings.taskTitle)
    val valid = challengeName.isNotBlank() && (settings.taskTitle == null || taskName.isNotBlank())

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        SheetSystemBarsEffect()
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp)
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(if (settings.trackingOnly) "Project & task" else "Challenge & task", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

            if (settings.canRename) {
                OutlinedTextField(
                    value = challengeName,
                    onValueChange = { challengeName = it.take(MAX_NAME_LENGTH); failure = null },
                    label = { Text(if (settings.trackingOnly) "Project" else "Challenge") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (settings.taskTitle != null) {
                    OutlinedTextField(
                        value = taskName,
                        onValueChange = { taskName = it.take(MAX_NAME_LENGTH); failure = null },
                        label = { Text(taskLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            } else {
                NameLine(if (settings.trackingOnly) "Project" else "Challenge", settings.challengeTitle)
                NameLine(taskLabel, settings.taskTitle ?: REMOVED_TASK_TITLE)
                Text(
                    "Only the person who created this challenge can rename it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            ChallengeColorSetting(picked = settings.pickedColor, current = settings.colorIndex, onPick = onColor)

            if (billable != null) EntryBillableRow(billable, onBillable)

            failure?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error) }

            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (onEditTimes != null) TextButton(onClick = onEditTimes) { Text("Edit times") }
                Spacer(Modifier.weight(1f))
                if (settings.canRename) {
                    TextButton(onClick = onDismiss) { Text("Cancel") }
                    Button(
                        enabled = changed && valid,
                        onClick = {
                            val challengeOk = challengeName.trim() == settings.challengeTitle || onRenameChallenge(challengeName)
                            val taskOk = settings.taskTitle == null || taskName.trim() == settings.taskTitle || onRenameTask(taskName)
                            when {
                                !challengeOk -> failure = "The name couldn't be saved."
                                !taskOk -> failure = "${challengeName.trim()} already has a task called “${taskName.trim()}”."
                                else -> onDismiss()
                            }
                        },
                    ) { Text("Save") }
                } else {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}

@Composable
private fun NameLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

private const val MAX_NAME_LENGTH = 120
