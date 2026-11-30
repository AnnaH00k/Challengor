package tech.hookin.challengor.ui.screens.today.tracker

import tech.hookin.challengor.model.TimeEntry
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretLeft
import com.adamglin.phosphoricons.regular.CaretRight
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import tech.hookin.challengor.model.MAX_ENTRY_DESCRIPTION_LENGTH
import tech.hookin.challengor.model.MILLIS_PER_MINUTE
import tech.hookin.challengor.ui.theme.SheetSystemBarsEffect
import tech.hookin.challengor.ui.utils.long
import tech.hookin.challengor.ui.utils.weekdayShort

private const val DEFAULT_MANUAL_MINUTES = 30L

/**
 * What the entry sheet starts with. [date] is the day the entry counts for; [startDay] the calendar
 * day it started on, which differs for a timer started for an earlier day, so editing other fields
 * doesn't move the start.
 */
data class EntryDraft(
    /** `null` = no task: time without a challenge. */
    val task: TrackerTask?,
    val date: LocalDate,
    val startDay: LocalDate,
    val startedAt: Long,
    val durationMillis: Long,
    val description: String = "",
)

/** A new entry by hand: the last half hour, for today, without a task until one is picked. */
fun newEntryDraft(now: Long, today: LocalDate, task: TrackerTask? = null): EntryDraft {
    val end = now - now % MILLIS_PER_MINUTE
    val start = end - DEFAULT_MANUAL_MINUTES * MILLIS_PER_MINUTE
    return EntryDraft(task, today, localDateTimeOf(start).date, start, end - start)
}

fun editEntryDraft(row: TrackerEntry): EntryDraft = editEntryDraft(row.entry, row.task)

/** Editing [entry], which counts for [task] (`null` = no challenge). */
fun editEntryDraft(entry: TimeEntry, task: TrackerTask?): EntryDraft =
    EntryDraft(
        task,
        entry.date,
        localDateTimeOf(entry.startedAt).date,
        entry.startedAt,
        entry.durationMillis,
        entry.description,
    )

/**
 * Changes an entry's description, day, task (or "No task"), start and end (or length); the end and
 * the length follow each other. [onSave] returns `false` if the entry couldn't be saved, e.g. because
 * that task's challenge doesn't cover the chosen day.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EntrySheet(
    title: String,
    initial: EntryDraft,
    today: LocalDate,
    tasksOn: (LocalDate) -> List<TrackerTask>,
    problemWith: (startedAt: Long, durationMillis: Long) -> String?,
    onSave: (task: TrackerTask?, description: String, date: LocalDate, startedAt: Long, durationMillis: Long) -> Boolean,
    onDismiss: () -> Unit,
    /** Shows a Delete button, e.g. when editing from the calendar. */
    onDelete: (() -> Unit)? = null,
) {
    var task by remember { mutableStateOf(initial.task) }
    var description by remember { mutableStateOf(initial.description) }
    var date by remember { mutableStateOf(initial.date) }
    var startDay by remember { mutableStateOf(initial.startDay) }
    var startedAt by remember { mutableStateOf(initial.startedAt) }
    var durationMillis by remember { mutableStateOf<Long?>(initial.durationMillis) }
    var startText by remember { mutableStateOf(localDateTimeOf(initial.startedAt).time.clockText()) }
    var endText by remember { mutableStateOf(localDateTimeOf(initial.startedAt + initial.durationMillis).time.clockText()) }
    var lengthText by remember { mutableStateOf(durationText(initial.durationMillis)) }
    var saveFailed by remember { mutableStateOf(false) }

    val options = remember(date) { tasksOn(date) }.let { list -> task?.let { if (it in list) list else list + it } ?: list }
    val startValid = parseClockTime(startText) != null
    val problem = when {
        !startValid -> "Enter the start as 9:05"
        durationMillis == null -> "Enter the end as 17:30 or the length as 1:30"
        task == null && description.isBlank() -> "Describe what you did or pick a task"
        else -> problemWith(startedAt, durationMillis!!)
    }

    fun endFromLength() {
        val length = durationMillis ?: return
        endText = localDateTimeOf(startedAt + length).time.clockText()
    }

    fun lengthFromEnd() {
        val start = parseClockTime(startText) ?: return
        val end = parseClockTime(endText) ?: run { durationMillis = null; return }
        val (from, length) = entryTimes(startDay, start, end)
        startedAt = from
        durationMillis = length
        lengthText = durationText(length)
    }

    fun moveDays(days: Int) {
        date = date.plus(days, DateTimeUnit.DAY)
        startDay = startDay.plus(days, DateTimeUnit.DAY)
        startedAt = epochMillisAt(startDay, localDateTimeOf(startedAt).time)
        saveFailed = false
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        SheetSystemBarsEffect()
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { moveDays(-1) }) { Icon(PhosphorIcons.Regular.CaretLeft, contentDescription = "Day before") }
                Text(
                    "${date.weekdayShort()}, ${date.long()}",
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold,
                )
                IconButton(onClick = { moveDays(1) }, enabled = date < today) {
                    Icon(PhosphorIcons.Regular.CaretRight, contentDescription = "Day after")
                }
            }

            OutlinedTextField(
                value = description,
                onValueChange = {
                    description = it.take(MAX_ENTRY_DESCRIPTION_LENGTH)
                    saveFailed = false
                },
                label = { Text("Description") },
                placeholder = { Text("What did you work on?") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(task?.title ?: "No task", fontWeight = FontWeight.SemiBold)
                TaskPicker(
                    tasks = options,
                    selected = task,
                    onPick = {
                        task = it
                        saveFailed = false
                    },
                    placeholder = "Assign to a task",
                    onClear = {
                        task = null
                        saveFailed = false
                    },
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = startText,
                    onValueChange = { input ->
                        startText = input.take(5)
                        parseClockTime(input)?.let { startedAt = epochMillisAt(startDay, it) }
                        // The end stays where it is; the length follows.
                        lengthFromEnd()
                        saveFailed = false
                    },
                    label = { Text("Start") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = endText,
                    onValueChange = { input ->
                        endText = input.take(5)
                        lengthFromEnd()
                        saveFailed = false
                    },
                    label = { Text("End") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = lengthText,
                    onValueChange = { input ->
                        lengthText = input.take(5)
                        durationMillis = parseDurationText(input)
                        endFromLength()
                        saveFailed = false
                    },
                    label = { Text("Length") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f),
                )
            }

            val message = if (saveFailed) "This day can't be changed for that task" else problem
            if (message != null) {
                Text(message, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(onClick = { onDelete(); onDismiss() }) {
                        Text("Delete", color = MaterialTheme.colorScheme.error)
                    }
                    Spacer(Modifier.weight(1f))
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = {
                        val length = durationMillis ?: return@Button
                        if (onSave(task, description.trim(), date, startedAt, length)) onDismiss() else saveFailed = true
                    },
                    enabled = problem == null,
                ) { Text("Save") }
            }
        }
    }
}
