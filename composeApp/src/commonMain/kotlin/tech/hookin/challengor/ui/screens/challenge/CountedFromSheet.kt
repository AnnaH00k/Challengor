package tech.hookin.challengor.ui.screens.challenge

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretRight
import tech.hookin.challengor.model.CountedSources
import tech.hookin.challengor.ui.utils.plural

/** A task of this challenge that counts time from what the participant chooses, with their current choice. */
data class CountedTask(val taskId: String, val title: String, val sources: CountedSources)

/** One of the participant's other challenges, which can count as a whole or by single [tasks]. */
data class CountedOption(val challengeId: String, val title: String, val tasks: List<CountedOptionTask>)

data class CountedOptionTask(val id: String, val title: String)

/** "Counts: 2 challenges, 1 task", or "Choose what counts" while nothing is chosen. */
fun countedSummary(sources: CountedSources): String {
    if (sources.isEmpty) return "Choose what counts"
    val parts = listOfNotNull(
        sources.challengeIds.size.takeIf { it > 0 }?.let { plural(it, "challenge") },
        sources.taskIds.size.takeIf { it > 0 }?.let { plural(it, "task") },
    )
    return "Counts: ${parts.joinToString(", ")}"
}

/** The tasks that can count time from the participant's own challenges, each opening its choice. */
@Composable
fun CountedFromCard(tasks: List<CountedTask>, onOpen: (taskId: String) -> Unit, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Time from your own challenges", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text("Time you track there also counts here.", style = MaterialTheme.typography.bodySmall)
        tasks.forEach { task -> CountedFromRow(task, onClick = { onOpen(task.taskId) }) }
    }
}

/** One task and what counts for it, e.g. "Coding · Counts: 1 challenge". */
@Composable
fun CountedFromRow(task: CountedTask, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(task.title)
            Text(
                countedSummary(task.sources),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        Icon(PhosphorIcons.Regular.CaretRight, contentDescription = null)
    }
}

/**
 * Picks which of the participant's [options] count for [task]: a whole challenge (all its tasks) or
 * single tasks. Nothing is saved until "Save".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountedFromSheet(
    task: CountedTask,
    options: List<CountedOption>,
    onSave: (taskId: String, sources: CountedSources) -> Unit,
    onDismiss: () -> Unit,
) {
    var challengeIds by remember(task.taskId) { mutableStateOf(task.sources.challengeIds) }
    var taskIds by remember(task.taskId) { mutableStateOf(task.sources.taskIds) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 32.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("What counts for ${task.title}?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Time you track there also counts here. It is only saved once.", style = MaterialTheme.typography.bodySmall)
            if (options.isEmpty()) {
                Text("You're not in any other challenge yet.", modifier = Modifier.padding(vertical = 8.dp))
            }
            options.forEach { option ->
                val whole = option.challengeId in challengeIds
                CheckRow(
                    label = option.title,
                    checked = whole,
                    bold = true,
                    onChange = { on -> challengeIds = if (on) challengeIds + option.challengeId else challengeIds - option.challengeId },
                )
                option.tasks.forEach { optionTask ->
                    // A whole challenge already counts all its tasks.
                    CheckRow(
                        label = optionTask.title,
                        checked = whole || optionTask.id in taskIds,
                        enabled = !whole,
                        onChange = { on -> taskIds = if (on) taskIds + optionTask.id else taskIds - optionTask.id },
                        modifier = Modifier.padding(start = 32.dp),
                    )
                }
            }
            Button(
                onClick = {
                    // Tasks of a challenge that counts as a whole don't need their own tick.
                    val covered = options.filter { it.challengeId in challengeIds }.flatMap { o -> o.tasks.map { it.id } }
                    onSave(task.taskId, CountedSources(challengeIds, taskIds - covered.toSet()))
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            ) { Text("Save") }
        }
    }
}

@Composable
private fun CheckRow(
    label: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    bold: Boolean = false,
) {
    Row(
        modifier = modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = onChange, enabled = enabled)
        Text(label, fontWeight = if (bold) FontWeight.SemiBold else null)
    }
}
