package tech.hookin.challengor.ui.screens.today

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.regular.X
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.TaskMeasure
import tech.hookin.challengor.domain.MAX_TIMED_TARGET_MINUTES
import tech.hookin.challengor.domain.RecurrenceDraft
import tech.hookin.challengor.domain.describe
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.ui.components.ErrorText
import tech.hookin.challengor.ui.components.RepeatPicker
import tech.hookin.challengor.ui.components.chipColors
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.utils.keepsFocusOnTap

/**
 * The user's own everyday tasks of one day, outside of any challenge, with a quick entry to add one
 * and a list to remove them. [checklist] is `null` until the first task was added.
 */
@Composable
fun EverydayCard(
    checklist: DayChecklist?,
    tasks: List<TaskTemplate>,
    today: LocalDate,
    onToggle: (taskId: String, done: Boolean) -> Unit,
    onLogAmount: (taskId: String, amount: Int) -> Unit,
    onAdd: (title: String, recurrence: Recurrence?, measure: TaskMeasure) -> Boolean,
    onDelete: (taskId: String) -> Unit,
    timer: TimerActions? = null,
) {
    var adding by remember { mutableStateOf(false) }
    var managing by remember { mutableStateOf(false) }
    OnCard {
        Card(
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Everyday", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Your own repeating tasks", style = MaterialTheme.typography.labelMedium)
                when {
                    checklist == null || tasks.isEmpty() && checklist.tasks.isEmpty() ->
                        Text("Add tasks you do regularly, like reading or the laundry.", style = MaterialTheme.typography.bodySmall)
                    checklist.tasks.isEmpty() -> Text("Nothing due on this day.", style = MaterialTheme.typography.bodySmall)
                    else -> DayTaskList(checklist.tasks, checklist.editable, onToggle, onLogAmount, timer)
                }
                if (adding) {
                    AddEverydayTask(
                        today = today,
                        onAdd = { title, recurrence, measure -> onAdd(title, recurrence, measure).also { if (it) adding = false } },
                        onCancel = { adding = false },
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { adding = true; managing = false }) {
                            Icon(PhosphorIcons.Regular.Plus, contentDescription = null)
                            Text("Add task", modifier = Modifier.padding(start = 6.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        if (tasks.isNotEmpty()) {
                            TextButton(onClick = { managing = !managing }) { Text(if (managing) "Done" else "Edit tasks") }
                        }
                    }
                }
                if (managing && !adding) {
                    tasks.forEach { task ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(task.title, style = MaterialTheme.typography.bodyMedium)
                                Text(task.recurrence.describe(), style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(onClick = { onDelete(task.id) }) {
                                Icon(PhosphorIcons.Regular.X, contentDescription = "Remove ${task.title}")
                            }
                        }
                    }
                    Text("Removed tasks stay on earlier days, so your streak doesn't change.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

private enum class MeasureKind { CHECK, AMOUNT, TIME }

/** Title, the repeat rule and optionally an amount or time per day of a new everyday task. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddEverydayTask(
    today: LocalDate,
    onAdd: (title: String, recurrence: Recurrence?, measure: TaskMeasure) -> Boolean,
    onCancel: () -> Unit,
) {
    var title by remember { mutableStateOf("") }
    var repeat by remember { mutableStateOf(RecurrenceDraft()) }
    var measureKind by remember { mutableStateOf(MeasureKind.CHECK) }
    var target by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    fun submit() {
        val value = target.trim().toIntOrNull()
        val measure = when (measureKind) {
            MeasureKind.CHECK -> TaskMeasure.None
            MeasureKind.AMOUNT -> TaskMeasure.Amount(value ?: 0, unit)
            MeasureKind.TIME -> TaskMeasure.Time(value ?: 0)
        }
        error = when {
            title.isBlank() -> "Please enter a title"
            repeat.validate() != null -> repeat.validate()
            measureKind == MeasureKind.AMOUNT && ((value ?: 0) <= 0 || unit.isBlank()) -> "Enter a daily target and a unit"
            measureKind == MeasureKind.TIME && (value ?: 0) !in 1..MAX_TIMED_TARGET_MINUTES -> "Enter 1 to $MAX_TIMED_TARGET_MINUTES minutes"
            !onAdd(title, repeat.toRecurrence(today), measure) -> "This task couldn't be added"
            else -> null
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it; error = null },
            label = { Text("New task") },
            placeholder = { Text("Read 20 pages") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().keepsFocusOnTap(),
        )
        RepeatPicker(repeat, onChange = { repeat = it; error = null })
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = measureKind == MeasureKind.AMOUNT,
                onClick = { measureKind = if (measureKind == MeasureKind.AMOUNT) MeasureKind.CHECK else MeasureKind.AMOUNT },
                label = { Text("Measure an amount") },
                colors = chipColors(),
            )
            FilterChip(
                selected = measureKind == MeasureKind.TIME,
                onClick = { measureKind = if (measureKind == MeasureKind.TIME) MeasureKind.CHECK else MeasureKind.TIME },
                label = { Text("Track time") },
                colors = chipColors(),
            )
        }
        if (measureKind != MeasureKind.CHECK) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = target,
                    onValueChange = { if (it.all(Char::isDigit) && it.length <= 6) target = it },
                    label = { Text(if (measureKind == MeasureKind.TIME) "Minutes per day" else "Daily target") },
                    singleLine = true,
                    suffix = if (measureKind == MeasureKind.TIME) ({ Text("min") }) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f).keepsFocusOnTap(),
                )
                if (measureKind == MeasureKind.AMOUNT) {
                    OutlinedTextField(
                        value = unit,
                        onValueChange = { unit = it },
                        label = { Text("Unit") },
                        placeholder = { Text("pages") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).keepsFocusOnTap(),
                    )
                }
            }
        }
        error?.let { ErrorText(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = ::submit) { Text("Add") }
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}
