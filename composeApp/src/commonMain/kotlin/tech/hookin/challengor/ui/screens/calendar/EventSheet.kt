@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package tech.hookin.challengor.ui.screens.calendar

import androidx.compose.foundation.background
import tech.hookin.challengor.ui.utils.isWebPlatform
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Bell
import com.adamglin.phosphoricons.regular.CalendarBlank
import com.adamglin.phosphoricons.regular.Copy
import com.adamglin.phosphoricons.regular.Play
import com.adamglin.phosphoricons.regular.Target
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import tech.hookin.challengor.data.EventInput
import tech.hookin.challengor.domain.EVENT_REPEAT_KINDS
import tech.hookin.challengor.domain.RecurrenceDraft
import tech.hookin.challengor.domain.RepeatKind
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.MAX_EVENT_NOTES_LENGTH
import tech.hookin.challengor.model.MAX_EVENT_TITLE_LENGTH
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.ui.components.ErrorText
import tech.hookin.challengor.ui.components.RepeatPicker
import tech.hookin.challengor.ui.components.SearchField
import tech.hookin.challengor.ui.components.TaskCheckRow
import tech.hookin.challengor.ui.components.chipColors
import tech.hookin.challengor.ui.utils.formatDuration
import tech.hookin.challengor.ui.utils.fromEpochMillis
import tech.hookin.challengor.ui.utils.keepsFocusOnTap
import tech.hookin.challengor.ui.utils.searchGroups
import tech.hookin.challengor.ui.utils.toEpochMillis

/** What the event sheet shows: a new event's form, or an existing event (on one of its days). */
internal sealed interface SheetTarget {
    data class New(val input: EventInput) : SheetTarget

    data class Existing(val eventId: String, val date: LocalDate, val editing: Boolean = false) : SheetTarget
}

/** What the sheet can do besides editing the form. */
internal class SheetActions(
    val onSaveNew: (EventInput) -> Boolean,
    val onSave: (eventId: String, EventInput) -> Boolean,
    val onDelete: (eventId: String) -> Unit,
    val onExport: (CalendarEvent) -> Unit,
    val onToggleTask: (CalendarTask, Boolean) -> Unit,
    /** Starts the linked timed task's timer and opens focus mode; `null` where focus isn't offered. */
    val onStartTimer: ((TaskLink, LocalDate) -> Unit)?,
    /** Copies an event, once, to start at a local time (beside the original); `false` if it couldn't. */
    val onDuplicate: (eventId: String, start: LocalDateTime) -> Boolean = { _, _ -> false },
)

@Composable
internal fun EventSheet(
    target: SheetTarget,
    state: CalendarUiState,
    actions: SheetActions,
    onTargetChange: (SheetTarget?) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = { onTargetChange(null) },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (target) {
                is SheetTarget.New -> EventForm(
                    initial = target.input,
                    state = state,
                    isNew = true,
                    onSave = { input -> if (actions.onSaveNew(input)) onTargetChange(null) },
                    onCancel = { onTargetChange(null) },
                    onDelete = null,
                )

                is SheetTarget.Existing -> {
                    val event = state.events[target.eventId]
                    if (event == null) {
                        Text("This event was deleted.")
                        return@Column
                    }
                    if (target.editing) {
                        EventForm(
                            initial = EventInput.from(event, state.timeZone),
                            state = state,
                            isNew = false,
                            onSave = { input -> if (actions.onSave(event.id, input)) onTargetChange(target.copy(editing = false)) },
                            onCancel = { onTargetChange(target.copy(editing = false)) },
                            onDelete = {
                                actions.onDelete(event.id)
                                onTargetChange(null)
                            },
                        )
                    } else {
                        EventDetails(
                            event = event,
                            date = target.date,
                            state = state,
                            actions = actions,
                            onEdit = { onTargetChange(target.copy(editing = true)) },
                            onClose = { onTargetChange(null) },
                        )
                    }
                }
            }
        }
    }
}

/** An existing event: when it is, its linked task with its done state and timer, and what can be done with it. */
@Composable
private fun EventDetails(
    event: CalendarEvent,
    date: LocalDate,
    state: CalendarUiState,
    actions: SheetActions,
    onEdit: () -> Unit,
    /** Closes the sheet, once the event is deleted or copied. */
    onClose: () -> Unit,
) {
    var confirmingDelete by remember { mutableStateOf(false) }
    val stored = EventInput.from(event, state.timeZone)
    // The day tapped, for a repeating event; the span stays the same.
    val shown = stored.copy(date = date, endDate = date.plus(stored.date.daysUntil(stored.endDate), DateTimeUnit.DAY))
    val (background, _) = state.colorsOf(event)

    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(background))
        Text(event.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
    }
    Text(shown.whenText(), style = MaterialTheme.typography.bodyLarge)
    event.recurrence.eventRepeatText()?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    event.reminderMinutes?.let { minutes ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(PhosphorIcons.Regular.Bell, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(reminderLabel(minutes), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 6.dp))
        }
    }
    if (event.notes.isNotBlank()) Text(event.notes, style = MaterialTheme.typography.bodyMedium)

    event.link?.let { link -> LinkedTaskPanel(link, date, state, actions) }

    // One tap recolours the event and saves it.
    EventColorChoice(
        selected = event.colorIndex,
        link = event.link,
        state = state,
        onSelect = { index -> actions.onSave(event.id, stored.copy(colorIndex = index)) },
    )

    HorizontalDivider()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onEdit) { Text("Edit") }
        // The copy starts with the occurrence shown, so it sits beside the original in the grid.
        OutlinedButton(onClick = { if (actions.onDuplicate(event.id, LocalDateTime(shown.date, shown.startTime))) onClose() }) {
            Icon(PhosphorIcons.Regular.Copy, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Duplicate", modifier = Modifier.padding(start = 6.dp))
        }
        OutlinedButton(onClick = { actions.onExport(event) }) {
            Icon(PhosphorIcons.Regular.CalendarBlank, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(if (isWebPlatform) "Download .ics file" else "Add to device calendar", modifier = Modifier.padding(start = 6.dp))
        }
        TextButton(onClick = { confirmingDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
    }
    if (confirmingDelete) {
        DeleteDialog(
            repeating = event.recurrence != null,
            onConfirm = {
                confirmingDelete = false
                actions.onDelete(event.id)
                onClose()
            },
            onDismiss = { confirmingDelete = false },
        )
    }
}

@Composable
private fun LinkedTaskPanel(link: TaskLink, date: LocalDate, state: CalendarUiState, actions: SheetActions) {
    val due = state.tasksOn(date).find { it.link == link }
    val title = due?.title ?: state.linkable.find { it.link == link }?.title
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(PhosphorIcons.Regular.Target, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(
                due?.challenge?.title ?: "Linked task",
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
        when {
            title == null -> Text("The linked task no longer exists.", style = MaterialTheme.typography.bodyMedium)
            due == null -> Text("$title isn't due on this day.", style = MaterialTheme.typography.bodyMedium)
            else -> {
                TaskCheckRow(
                    title = due.title,
                    checked = due.isComplete,
                    enabled = due.checkable,
                    onCheckedChange = { actions.onToggleTask(due, it) },
                )
                if (!due.editable) {
                    Text(
                        if (date > state.today) "Can be ticked off on the day." else "This day can't be changed anymore.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (due.dayTask.task.timed && due.editable && actions.onStartTimer != null) {
                    Button(onClick = { actions.onStartTimer.invoke(link, date) }) {
                        Icon(PhosphorIcons.Regular.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Start timer", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DeleteDialog(repeating: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete event?") },
        text = { if (repeating) Text("All of its repeats are deleted.") },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Minutes from [date] [time] to [endDate] [endTime], by the wall clock. */
private fun EventInput.durationMinutes(): Int =
    date.daysUntil(endDate) * MINUTES_PER_DAY + (endTime.toSecondOfDay() - startTime.toSecondOfDay()) / 60

private const val MINUTES_PER_DAY = 24 * 60

/** "Lasts 1 h 30 min", or `null` while it doesn't end after it starts. */
internal fun EventInput.lengthText(): String? =
    durationMinutes().takeIf { it > 0 }?.let { "Lasts ${formatDuration(it * 60_000L)}" }

/** Same length, starting at [time]. */
private fun EventInput.withStart(time: LocalTime): EventInput {
    val total = time.toSecondOfDay() / 60 + durationMinutes().coerceAtLeast(1)
    return copy(
        startTime = time,
        endDate = date.plus(total / MINUTES_PER_DAY, DateTimeUnit.DAY),
        endTime = LocalTime.fromSecondOfDay(total % MINUTES_PER_DAY * 60),
    )
}

/** Ends at [time]: the same day, or the next one if that is not after the start. */
private fun EventInput.withEnd(time: LocalTime): EventInput =
    copy(endTime = time, endDate = if (time > startTime) date else date.plus(1, DateTimeUnit.DAY))

/** Lasts [minutes] from its start. */
internal fun EventInput.withDuration(minutes: Int): EventInput {
    val total = startTime.toSecondOfDay() / 60 + minutes.coerceAtLeast(1)
    return copy(endDate = date.plus(total / MINUTES_PER_DAY, DateTimeUnit.DAY), endTime = LocalTime.fromSecondOfDay(total % MINUTES_PER_DAY * 60))
}

@Composable
private fun EventForm(
    initial: EventInput,
    state: CalendarUiState,
    isNew: Boolean,
    onSave: (EventInput) -> Unit,
    onCancel: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    var input by remember { mutableStateOf(initial) }
    var repeats by remember { mutableStateOf(initial.recurrence != null) }
    var draft by remember {
        mutableStateOf(RecurrenceDraft.from(initial.recurrence).let { if (it.kind in EVENT_REPEAT_KINDS) it else RecurrenceDraft() })
    }
    var showErrors by remember { mutableStateOf(false) }
    var pickingTask by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }

    fun recurrence(): Recurrence? = when {
        !repeats -> null
        draft.kind == RepeatKind.DAILY -> Recurrence.Daily
        else -> draft.toRecurrence(input.date)
    }
    val result = input.copy(recurrence = recurrence())
    val problem = result.problem(state.timeZone)

    Text(if (isNew) "New event" else "Edit event", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    OutlinedTextField(
        value = input.title,
        onValueChange = { input = input.copy(title = it.take(MAX_EVENT_TITLE_LENGTH)) },
        label = { Text("Title") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().keepsFocusOnTap(),
    )

    val linked = input.link?.let { link -> state.linkable.find { it.link == link } }
    OutlinedButton(onClick = { pickingTask = true }, modifier = Modifier.fillMaxWidth()) {
        Icon(PhosphorIcons.Regular.Target, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(
            when {
                linked != null -> "Task: ${linked.title} · ${linked.group}"
                input.link != null -> "Task: (no longer available)"
                else -> "Link to a task (optional)"
            },
            modifier = Modifier.padding(start = 6.dp).weight(1f),
            maxLines = 1,
        )
    }

    DateField(label = if (input.allDay) "From" else "Date", date = input.date) { picked ->
        input = input.copy(date = picked, endDate = picked.plus(input.date.daysUntil(input.endDate).coerceAtLeast(0), DateTimeUnit.DAY))
    }
    SwitchRow("All day", input.allDay) { allDay ->
        input = if (allDay) input.copy(allDay = true, endDate = input.date) else input.copy(allDay = false).withEnd(input.endTime)
    }
    if (input.allDay) {
        DateField(label = "Until", date = input.endDate) { picked -> input = input.copy(endDate = maxOf(picked, input.date)) }
    } else {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TimeField("Starts", input.startTime, Modifier.weight(1f)) { input = input.withStart(it) }
            TimeField(if (input.endDate > input.date) "Ends (next day)" else "Ends", input.endTime, Modifier.weight(1f)) {
                input = input.withEnd(it)
            }
        }
        input.lengthText()?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }

    SwitchRow("Repeat", repeats) { repeats = it }
    if (repeats) RepeatPicker(draft = draft, onChange = { draft = it }, kinds = EVENT_REPEAT_KINDS)

    Text("Reminder", style = MaterialTheme.typography.labelMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ReminderChoices.forEach { minutes ->
            FilterChip(
                selected = input.reminderMinutes == minutes,
                onClick = { input = input.copy(reminderMinutes = minutes) },
                label = { Text(reminderLabel(minutes)) },
                colors = chipColors(),
            )
        }
    }

    Text("Colour", style = MaterialTheme.typography.labelMedium)
    EventColorChoice(selected = input.colorIndex, link = input.link, state = state) { input = input.copy(colorIndex = it) }

    OutlinedTextField(
        value = input.notes,
        onValueChange = { input = input.copy(notes = it.take(MAX_EVENT_NOTES_LENGTH)) },
        label = { Text("Notes") },
        minLines = 2,
        modifier = Modifier.fillMaxWidth().keepsFocusOnTap(),
    )

    if (showErrors && problem != null) ErrorText(problem)

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onDelete != null) {
            TextButton(onClick = { confirmingDelete = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        }
        Box(Modifier.weight(1f))
        TextButton(onClick = onCancel) { Text("Cancel") }
        Button(
            onClick = {
                showErrors = true
                if (problem == null) onSave(result)
            },
            colors = ButtonDefaults.buttonColors(),
        ) { Text("Save") }
    }

    if (pickingTask) {
        TaskPickerDialog(
            tasks = state.linkable,
            selected = input.link,
            onPick = { picked ->
                pickingTask = false
                val previousTitle = linked?.title
                val task = picked?.let { link -> state.linkable.find { it.link == link } }
                // A newly picked task brings its challenge's colour.
                var next = if (picked != input.link) input.copy(link = picked, colorIndex = null) else input
                // The title follows the task unless the user typed their own.
                if (task != null && (input.title.isBlank() || input.title == previousTitle)) next = next.copy(title = task.title)
                if (isNew && task?.targetMinutes != null && !next.allDay) next = next.withDuration(task.targetMinutes)
                input = next
            },
            onDismiss = { pickingTask = false },
        )
    }
    if (confirmingDelete && onDelete != null) {
        DeleteDialog(
            repeating = initial.recurrence != null,
            onConfirm = {
                confirmingDelete = false
                onDelete()
            },
            onDismiss = { confirmingDelete = false },
        )
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/**
 * The colour dots of an event with its own [selected] colour (`null` = the default: the colour of the
 * challenge its [link]ed task belongs to, or the theme's), and the free picker behind the rainbow dot.
 */
@Composable
private fun EventColorChoice(selected: Int?, link: TaskLink?, state: CalendarUiState, onSelect: (Int?) -> Unit) {
    var mixing by remember { mutableStateOf(false) }
    val defaultColor = eventColors(null, state.colorOfLink(link)).first
    EventColorRow(selected = selected, defaultColor = defaultColor, onSelect = onSelect, onCustom = { mixing = true })
    if (mixing) {
        EventColorPicker(
            current = eventColor(selected) ?: defaultColor,
            onPick = { argb ->
                mixing = false
                onSelect(argb)
            },
            onDismiss = { mixing = false },
        )
    }
}

@Composable
private fun DateField(label: String, date: LocalDate, onPick: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
        Icon(PhosphorIcons.Regular.CalendarBlank, contentDescription = null, modifier = Modifier.size(18.dp))
        Text("$label: ${date.dayLabel()}, ${date.year}", modifier = Modifier.padding(start = 6.dp))
    }
    if (open) DatePickDialog(initial = date, onPick = { open = false; onPick(it) }, onDismiss = { open = false })
}

/** A date picker in a dialog, starting at [initial]; [onPick] gets the day confirmed with OK. */
@Composable
internal fun DatePickDialog(initial: LocalDate, onPick: (LocalDate) -> Unit, onDismiss: () -> Unit) {
    val pickerState = rememberDatePickerState(initialSelectedDateMillis = initial.toEpochMillis())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val picked = pickerState.selectedDateMillis
                if (picked != null) onPick(LocalDate.fromEpochMillis(picked)) else onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        DatePicker(state = pickerState, colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface))
    }
}

@Composable
private fun TimeField(label: String, time: LocalTime, modifier: Modifier = Modifier, onPick: (LocalTime) -> Unit) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier) {
        Text("$label ${time.hhmm()}", maxLines = 1)
    }
    if (!open) return
    val pickerState = rememberTimePickerState(initialHour = time.hour, initialMinute = time.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = { open = false },
        text = { TimePicker(state = pickerState) },
        confirmButton = {
            TextButton(onClick = {
                open = false
                onPick(LocalTime(pickerState.hour, pickerState.minute))
            }) { Text("Set") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
    )
}

@Composable
private fun TaskPickerDialog(
    tasks: List<LinkableTask>,
    selected: TaskLink?,
    onPick: (TaskLink?) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val shown = tasks.matching(query)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Link to a task") },
        text = {
            // The search stays on top while the list scrolls.
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (tasks.isNotEmpty()) {
                    SearchField(query = query, onQueryChange = { query = it }, placeholder = "Search tasks or challenges")
                }
                Column(modifier = Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    PickRow("No task", selected == null) { onPick(null) }
                    when {
                        tasks.isEmpty() -> PickerNote("Join a challenge to plan its tasks here.")
                        shown.isEmpty() -> PickerNote("No task matches \"${query.trim()}\".")
                    }
                    shown.forEach { (group, items) ->
                        Text(group, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                        items.forEach { task -> PickRow(task.title, task.link == selected) { onPick(task.link) } }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * [this] tasks grouped by challenge, keeping those matching what was typed into the search: a matching
 * challenge shows all its tasks, otherwise only its tasks whose title matches. Ignores case and extra spaces.
 */
internal fun List<LinkableTask>.matching(query: String): Map<String, List<LinkableTask>> =
    groupBy { it.group }.toList()
        .searchGroups(
            query,
            groupName = { (group, _) -> group },
            items = { (_, tasks) -> tasks },
            itemName = { it.title },
            withItems = { (group, _), tasks -> group to tasks },
        )
        .toMap()

@Composable
private fun PickerNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
}

@Composable
private fun PickRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        text,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
    )
}

/** A task tapped in the day's task sheet: tick it off, plan it into the calendar, or time it. */
@Composable
internal fun TaskDetailsDialog(
    task: CalendarTask,
    today: LocalDate,
    onToggle: (Boolean) -> Unit,
    onSchedule: () -> Unit,
    onStartTimer: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(task.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${task.challenge.title} · ${task.date.dayLabel()}",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (task.dayTask.task.timed) {
                    Text(if (task.isComplete) "Done for the day." else "Done by tracking its time.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    TaskCheckRow(title = "Done", checked = task.isComplete, enabled = task.checkable, onCheckedChange = onToggle)
                }
                if (!task.editable) {
                    Text(
                        if (task.date > today) "Can be ticked off on the day." else "This day can't be changed anymore.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (onStartTimer != null && task.dayTask.task.timed && task.editable) {
                    OutlinedButton(onClick = onStartTimer) {
                        Icon(PhosphorIcons.Regular.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Start timer", modifier = Modifier.padding(start = 6.dp))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onSchedule) { Text("Plan in calendar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

/** A new event at [hour] on [date], an hour long. */
internal fun newEventAt(date: LocalDate, hour: Int): EventInput =
    EventInput(title = "", date = date, startTime = LocalTime(hour, 0)).withDuration(60)

/** A new event planning [task] on its day: at the next full hour today, else at 09:00. */
internal fun newEventFor(task: CalendarTask, linkable: List<LinkableTask>, nowHour: Int?): EventInput {
    val hour = nowHour?.let { (it + 1).coerceAtMost(23) } ?: 9
    val minutes = linkable.find { it.link == task.link }?.targetMinutes ?: 30
    return EventInput(title = task.title, date = task.date, startTime = LocalTime(hour, 0), link = task.link).withDuration(minutes)
}
