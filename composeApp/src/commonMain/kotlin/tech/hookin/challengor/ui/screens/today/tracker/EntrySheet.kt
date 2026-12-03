package tech.hookin.challengor.ui.screens.today.tracker

import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.ui.components.EntryBillableRow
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
import tech.hookin.challengor.ui.screens.stats.NO_CHALLENGE_TITLE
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
    /** Tracking-only projects the entry can be put in on a day: its description becomes their task. */
    projectsOn: (LocalDate) -> List<TrackerProject> = { emptyList() },
    /** The project's task for a description, made if needed; `null` if that's not possible. */
    projectTask: (TrackerProject, String) -> TrackerTask? = { _, _ -> null },
    /** The entry's "Billable" switch, saved right away; `null` hides it (its project isn't billed). */
    billable: Boolean? = null,
    onBillable: (Boolean) -> Unit = {},
) {
    // Where the entry goes: a challenge, picked first, then a task of it. In a tracking-only challenge
    // (a "project") the task *is* the description (typed, found or made on saving); in a checklist
    // challenge it's one of its tasks; with no challenge the description is just the entry's text.
    val initialProject = initial.task?.project
    var picked by remember { mutableStateOf(initial.task?.let { TrackerProject(it.participationId, it.challengeId, it.challengeTitle, it.colorIndex) }) }
    var task by remember { mutableStateOf(initial.task?.takeIf { !it.trackingOnly }) }
    var description by remember { mutableStateOf(initial.task?.takeIf { it.trackingOnly }?.title ?: initial.description) }
    var choosingChallenge by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf(initial.date) }
    var startDay by remember { mutableStateOf(initial.startDay) }
    var startedAt by remember { mutableStateOf(initial.startedAt) }
    var durationMillis by remember { mutableStateOf<Long?>(initial.durationMillis) }
    var startText by remember { mutableStateOf(localDateTimeOf(initial.startedAt).time.clockText()) }
    var endText by remember { mutableStateOf(localDateTimeOf(initial.startedAt + initial.durationMillis).time.clockText()) }
    var lengthText by remember { mutableStateOf(durationText(initial.durationMillis)) }
    var saveFailed by remember { mutableStateOf(false) }

    val options = remember(date) { tasksOn(date) }.let { list -> task?.let { if (it in list) list else list + it } ?: list }
    // The entry's own project stays usable, even if it is switched off in the tracker.
    val projects = remember(date) {
        projectsOn(date).let { list ->
            initialProject?.takeIf { p -> list.none { it.challengeId == p.challengeId } }?.let { list + it } ?: list
        }
    }
    // The challenges that take time on the chosen day: tracking-only ones and those of the day's tasks.
    val challenges = (projects + options.filter { !it.trackingOnly }.map { TrackerProject(it.participationId, it.challengeId, it.challengeTitle, it.colorIndex) })
        .distinctBy { it.challengeId }
    // A picked challenge that doesn't take time on the chosen day no longer counts.
    val challenge = picked?.let { p -> challenges.find { it.challengeId == p.challengeId } }
    val chosenProject = challenge?.takeIf { c -> projects.any { it.challengeId == c.challengeId } }
    val startValid = parseClockTime(startText) != null
    val problem = when {
        !startValid -> "Enter the start as 9:05"
        durationMillis == null -> "Enter the end as 17:30 or the length as 1:30"
        picked != null && challenge == null -> "${picked?.title} can't take time on this day"
        chosenProject != null && description.isBlank() -> "Describe what you did: it becomes a task of ${chosenProject.title}"
        challenge != null && chosenProject == null && task == null -> "Pick a task of ${challenge.title}"
        challenge == null && description.isBlank() -> "Describe what you did or pick a challenge"
        else -> problemWith(startedAt, durationMillis ?: 0L)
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

            val checklistTask = task
            OutlinedTextField(
                value = checklistTask?.title ?: description,
                onValueChange = {
                    description = it.take(MAX_ENTRY_DESCRIPTION_LENGTH)
                    saveFailed = false
                },
                label = { Text("Description") },
                placeholder = { Text("What did you work on?") },
                singleLine = true,
                // A checklist challenge's task can't be renamed from here: its name is part of the checklist.
                enabled = checklistTask == null,
                supportingText = when {
                    checklistTask != null -> ({ Text("A task of ${checklistTask.challengeTitle}. Pick another task to change it.") })
                    chosenProject != null -> ({ Text("Becomes a task of ${chosenProject.title}, or goes to its task of that name.") })
                    else -> null
                },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                modifier = Modifier.fillMaxWidth(),
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Challenge", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ProjectPicker(challenge ?: picked, onClick = { choosingChallenge = true }, emptyLabel = NO_CHALLENGE_TITLE)
            }
            if (choosingChallenge) {
                ProjectPickerSheet(
                    projects = challenges,
                    onPick = { c ->
                        // A task of another challenge no longer fits; its name stays as the text, to edit from there.
                        if (task != null && task?.challengeId != c?.challengeId) {
                            task?.let { description = it.title }
                            task = null
                        }
                        picked = c
                        saveFailed = false
                        choosingChallenge = false
                    },
                    onDismiss = { choosingChallenge = false },
                )
            }

            if (challenge != null) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Task", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TaskPicker(
                        tasks = options.filter { it.challengeId == challenge.challengeId },
                        // In a tracking-only challenge the chip shows the typed description as its task.
                        selected = checklistTask ?: chosenProject?.takeIf { description.isNotBlank() }?.let {
                            TrackerTask(it.participationId, it.challengeId, it.title, "", description.trim(), timed = false, colorIndex = it.colorIndex, trackingOnly = true)
                        },
                        onPick = { t ->
                            if (t.trackingOnly) description = t.title else task = t
                            saveFailed = false
                        },
                        placeholder = if (chosenProject != null) "Type or pick a task" else "Pick a task",
                        addLabel = chosenProject?.let { p -> { typed: String -> "Add “$typed” to ${p.title}" } },
                        // The name becomes the description; saving makes it the challenge's task.
                        onAdd = chosenProject?.let {
                            { typed: String ->
                                description = typed.take(MAX_ENTRY_DESCRIPTION_LENGTH)
                                saveFailed = false
                            }
                        },
                    )
                }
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

            val message = when {
                !saveFailed -> problem
                chosenProject != null -> "This day can't be changed in ${chosenProject.title}"
                else -> "This day can't be changed for that task"
            }
            if (message != null) {
                Text(message, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }

            if (billable != null) EntryBillableRow(billable, onBillable)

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
                        // In a tracking-only challenge the description is the task's name, so the entry keeps none of its own.
                        val saved = when {
                            chosenProject != null -> projectTask(chosenProject, description)?.let { onSave(it, "", date, startedAt, length) } == true
                            checklistTask != null -> onSave(checklistTask, "", date, startedAt, length)
                            else -> onSave(null, description.trim(), date, startedAt, length)
                        }
                        if (saved) onDismiss() else saveFailed = true
                    },
                    enabled = problem == null,
                ) { Text("Save") }
            }
        }
    }
}
