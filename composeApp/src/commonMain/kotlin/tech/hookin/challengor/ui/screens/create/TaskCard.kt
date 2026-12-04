package tech.hookin.challengor.ui.screens.create

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CalendarBlank
import com.adamglin.phosphoricons.regular.CaretDown
import com.adamglin.phosphoricons.regular.CaretUp
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.LinkSimple
import com.adamglin.phosphoricons.regular.Repeat
import com.adamglin.phosphoricons.regular.Target
import com.adamglin.phosphoricons.regular.Timer
import com.adamglin.phosphoricons.regular.X
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.CountedSources
import tech.hookin.challengor.ui.components.RepeatPicker
import tech.hookin.challengor.ui.screens.challenge.CountedChoices
import tech.hookin.challengor.ui.screens.challenge.CountedFromRow
import tech.hookin.challengor.ui.screens.challenge.CountedFromSheet
import tech.hookin.challengor.ui.screens.challenge.CountedTask
import tech.hookin.challengor.ui.utils.keepsFocusOnTap

/** Moves a day-plan task between its day and the repeating tasks. */
internal class TaskMove(val label: String, val onMove: () -> Unit)

private val TaskKind.label: String
    get() = when (this) {
        TaskKind.CHECK -> "Tick"
        TaskKind.AMOUNT -> "Amount"
        TaskKind.TIME -> "Time"
    }

private val TaskKind.icon
    get() = when (this) {
        TaskKind.CHECK -> PhosphorIcons.Regular.Check
        TaskKind.AMOUNT -> PhosphorIcons.Regular.Target
        TaskKind.TIME -> PhosphorIcons.Regular.Timer
    }

/**
 * One task of list [key] in its own box: number, title, move up/down and remove; below what it asks for
 * each day (tick, amount or time), how often it repeats ([repeating]) and, in a day plan, a [move] to the
 * other list. [plain]: just a title, for the tasks of a tracking-only project.
 */
@Composable
internal fun TaskCard(
    key: Int?,
    index: Int,
    count: Int,
    task: TaskDraft,
    viewModel: CreateChallengeViewModel,
    hasCountedOptions: Boolean,
    repeating: Boolean,
    move: TaskMove? = null,
    plain: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        contentColor = colors.onSurface,
        border = BorderStroke(1.dp, colors.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (task.isLinked) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(PhosphorIcons.Regular.LinkSimple, contentDescription = null, tint = colors.primary)
                    Text(
                        if (task.linkedFrom.isBlank()) "Shared task: its tracked time counts here"
                        else "From ${task.linkedFrom}: its tracked time counts here",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.primary,
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                NumberBadge(index + 1, size = 24.dp, outlined = true)
                OutlinedTextField(
                    value = task.title,
                    onValueChange = { viewModel.setTaskTitle(key, index, it) },
                    label = { Text("Task") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).padding(start = 8.dp).keepsFocusOnTap(),
                )
                IconButton(onClick = { viewModel.moveTaskBy(key, index, -1) }, enabled = index > 0) {
                    Icon(PhosphorIcons.Regular.CaretUp, contentDescription = "Move task ${index + 1} up")
                }
                IconButton(onClick = { viewModel.moveTaskBy(key, index, 1) }, enabled = index < count - 1) {
                    Icon(PhosphorIcons.Regular.CaretDown, contentDescription = "Move task ${index + 1} down")
                }
                IconButton(onClick = { viewModel.removeTask(key, index) }) {
                    Icon(PhosphorIcons.Regular.X, contentDescription = "Remove task ${index + 1}")
                }
            }
            if (plain) return@Column
            // A shared task counts tracked time: it's ticked or has a time goal, never an amount.
            SegmentedChoice(
                options = if (task.isLinked) listOf(TaskKind.CHECK, TaskKind.TIME) else TaskKind.entries,
                selected = task.kind,
                label = { it.label },
                icon = { it.icon },
                onSelect = { viewModel.setTaskKind(key, index, it) },
            )
            when (task.kind) {
                TaskKind.CHECK -> Unit
                TaskKind.AMOUNT -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(task.target, { viewModel.setTaskTarget(key, index, it) }, "Daily target", Modifier.weight(1f))
                    OutlinedTextField(
                        value = task.unit,
                        onValueChange = { viewModel.setTaskUnit(key, index, it) },
                        label = { Text("Unit") },
                        placeholder = { Text("words") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).keepsFocusOnTap(),
                    )
                }
                TaskKind.TIME -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NumberField(task.hours, { viewModel.setTaskHours(key, index, it) }, "Hours per day", Modifier.weight(1f), suffix = "h")
                        NumberField(task.target, { viewModel.setTaskTarget(key, index, it) }, "Minutes", Modifier.weight(1f), suffix = "min")
                    }
                    if (!task.isLinked) CountedTimeBox(key, index, task, viewModel, hasCountedOptions)
                }
            }
            if (repeating) RepeatPicker(task.repeat, onChange = { viewModel.setTaskRepeat(key, index, it) })
            if (move != null) {
                TextButton(onClick = move.onMove) {
                    Icon(
                        if (key == null) PhosphorIcons.Regular.CalendarBlank else PhosphorIcons.Regular.Repeat,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(move.label, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun NumberField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier, suffix: String? = null) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        placeholder = { Text("0") },
        singleLine = true,
        suffix = suffix?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = modifier.keepsFocusOnTap(),
    )
}

/** Whether participants may count time from their own challenges, and the user's own choice for it. */
@Composable
private fun CountedTimeBox(key: Int?, index: Int, task: TaskDraft, viewModel: CreateChallengeViewModel, hasCountedOptions: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(shape = MaterialTheme.shapes.small, color = colors.surfaceContainerLow, contentColor = colors.onSurface) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                    Text("Count time from own challenges", style = MaterialTheme.typography.bodyMedium)
                    Text("Time tracked in other challenges fills this task, chosen by each participant.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(checked = task.ownSources, onCheckedChange = { viewModel.setTaskOwnSources(key, index, it) })
            }
            if (task.ownSources && hasCountedOptions) {
                CountedFromChoice(task, viewModel::countedChoices) { viewModel.setTaskCountedFrom(key, index, it) }
            }
        }
    }
}

/**
 * Opens a choice of the user's other challenges and tasks; all that are ticked fill ONE new timed task,
 * their tracked time added up. Hidden while there is nothing to pick.
 */
@Composable
internal fun UseExistingTaskButton(state: CreateChallengeUiState, choices: () -> CountedChoices, onPick: (sources: CountedSources) -> Unit) {
    if (!state.hasCountedOptions) return
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) {
        Icon(PhosphorIcons.Regular.LinkSimple, contentDescription = null)
        Text("Use existing tasks", modifier = Modifier.padding(start = 6.dp))
    }
    if (open) {
        CountedFromSheet(
            task = CountedTask(taskId = "", title = "", sources = CountedSources()),
            choices = remember { choices() },
            onSave = { _, sources -> onPick(sources) },
            onDismiss = { open = false },
            title = "Count time from",
            saveLabel = "Add as one task",
        )
    }
}

/** For a timed task that counts the user's own time: what is chosen, opening the same choice to change it. */
@Composable
private fun CountedFromChoice(task: TaskDraft, choices: (CountedSources) -> CountedChoices, onChange: (CountedSources) -> Unit) {
    var open by remember { mutableStateOf(false) }
    CountedFromRow(
        task = CountedTask(taskId = "", title = "Your time from", sources = task.countedFrom),
        onClick = { open = true },
    )
    if (open) {
        CountedFromSheet(
            task = CountedTask(taskId = "", title = task.title.ifBlank { "this task" }, sources = task.countedFrom),
            choices = remember { choices(task.countedFrom) },
            onSave = { _, sources -> onChange(sources) },
            onDismiss = { open = false },
        )
    }
}
