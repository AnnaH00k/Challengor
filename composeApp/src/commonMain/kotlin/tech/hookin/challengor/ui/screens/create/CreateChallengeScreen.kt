package tech.hookin.challengor.ui.screens.create

import tech.hookin.challengor.ui.utils.keepsFocusOnTap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CalendarBlank
import com.adamglin.phosphoricons.regular.Copy
import com.adamglin.phosphoricons.regular.LinkSimple
import com.adamglin.phosphoricons.regular.ListPlus
import com.adamglin.phosphoricons.regular.Repeat
import com.adamglin.phosphoricons.regular.X
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import tech.hookin.challengor.domain.MAX_CHALLENGE_DAYS
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.ui.components.BackTopBar
import tech.hookin.challengor.ui.components.ChoiceCard
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.ErrorText
import tech.hookin.challengor.ui.components.RepeatPicker
import tech.hookin.challengor.ui.components.SearchField
import tech.hookin.challengor.ui.components.SectionTitle
import tech.hookin.challengor.ui.components.SwitchCard
import tech.hookin.challengor.ui.components.TopicTag
import tech.hookin.challengor.ui.components.chipColors
import tech.hookin.challengor.ui.utils.formatUnitAmount
import tech.hookin.challengor.ui.utils.fromEpochMillis
import tech.hookin.challengor.ui.utils.label
import tech.hookin.challengor.ui.utils.long
import tech.hookin.challengor.ui.utils.short
import tech.hookin.challengor.ui.utils.toEpochMillis

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateChallengeScreen(
    viewModel: CreateChallengeViewModel,
    onBack: () -> Unit,
    onCreated: (challengeId: String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val draft = state.draft

    val listState = rememberLazyListState()
    // Debug screenshot: scrolled down to the day plan, its repeating tasks and a day of to-dos.
    LaunchedEffect(Unit) {
        if (!viewModel.demoScrollToTasks) return@LaunchedEffect
        viewModel.demoScrollToTasks = false
        repeat(20) {
            delay(200)
            val days = listState.layoutInfo.visibleItemsInfo.find { it.key == DAY_SELECTOR_KEY }
            if (days != null) {
                // The end of the repeating tasks above, the day's own to-dos below.
                listState.scrollToItem(days.index)
                listState.scrollBy(-listState.layoutInfo.viewportSize.height * 0.4f)
                return@LaunchedEffect
            }
            listState.scrollBy(listState.layoutInfo.viewportSize.height * 0.7f)
        }
    }

    Scaffold(
        topBar = { BackTopBar(title = if (state.isEditing) "Edit challenge" else "New challenge", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ContentList(Modifier.padding(padding), state = listState) {
            if (state.isEditing && state.participantCount > 0) {
                item {
                    Text(
                        (if (state.participantCount == 1) "1 person takes" else "${state.participantCount} people take") +
                            " part. Changes apply to their " +
                            "challenge too: entries of kept tasks stay, removed tasks no longer count.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            item { SectionTitle("1 · What is it about?") }
            item { FormField(draft.title, viewModel::setTitle, "Title") }
            item { FormField(draft.description, viewModel::setDescription, "Description (optional)", singleLine = false) }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FormField(draft.topicsInput, viewModel::setTopics, "Topics, comma separated (e.g. sport, health)")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) { draft.topics.forEach { TopicTag(it) } }
                }
            }

            item { SectionTitle("2 · Tasks per day") }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceCard(
                        title = ScheduleMode.DAILY_REPEAT.label,
                        description = "One list of tasks that repeats every day, e.g. \"10 push-ups\".",
                        selected = !draft.trackingOnly && draft.scheduleMode == ScheduleMode.DAILY_REPEAT,
                        onSelect = {
                            viewModel.setTrackingOnly(false)
                            viewModel.setScheduleMode(ScheduleMode.DAILY_REPEAT)
                        },
                    )
                    ChoiceCard(
                        title = ScheduleMode.DAY_PLAN.label,
                        description = "A structured plan: different to-dos for each day.",
                        selected = !draft.trackingOnly && draft.scheduleMode == ScheduleMode.DAY_PLAN,
                        onSelect = {
                            viewModel.setTrackingOnly(false)
                            viewModel.setScheduleMode(ScheduleMode.DAY_PLAN)
                        },
                    )
                    ChoiceCard(
                        title = "Time tracking only",
                        description = "A long-term project, e.g. work or a course: no daily checklist and not on Today. " +
                            "Pick its tasks in the tracker.",
                        selected = draft.trackingOnly,
                        onSelect = { viewModel.setTrackingOnly(true) },
                    )
                }
            }

            item { SectionTitle("3 · Time window") }
            if (draft.trackingOnly) {
                item { DateButton("Start", state.fixedStart, onPick = viewModel::setFixedStart) }
            } else item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceCard(
                        title = "Starts when someone joins",
                        description = "Everyone gets the same number of days from their own start.",
                        selected = state.timingKind == TimingKind.RELATIVE,
                        onSelect = { viewModel.setTimingKind(TimingKind.RELATIVE) },
                    )
                    ChoiceCard(
                        title = "Fixed dates",
                        description = "Everyone takes part in the same calendar window.",
                        selected = state.timingKind == TimingKind.FIXED,
                        onSelect = { viewModel.setTimingKind(TimingKind.FIXED) },
                    )
                    ChoiceCard(
                        title = "No end date",
                        description = "Runs from its start day on, as long as you like. For habits and time tracking.",
                        selected = state.timingKind == TimingKind.ONGOING,
                        onSelect = { viewModel.setTimingKind(TimingKind.ONGOING) },
                    )
                    when (state.timingKind) {
                        TimingKind.RELATIVE -> FormField(
                            value = state.durationText,
                            onValueChange = viewModel::setDuration,
                            label = "Number of days (1–$MAX_CHALLENGE_DAYS)",
                            keyboardType = KeyboardType.Number,
                        )

                        TimingKind.FIXED -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            DateButton("Start", state.fixedStart, onPick = viewModel::setFixedStart, Modifier.weight(1f))
                            DateButton("End", state.fixedEnd, onPick = viewModel::setFixedEnd, Modifier.weight(1f))
                        }

                        TimingKind.ONGOING -> DateButton("Start", state.fixedStart, onPick = viewModel::setFixedStart)
                    }
                }
            }

            item { SectionTitle("4 · Tasks") }
            if (draft.scheduleMode == ScheduleMode.DAY_PLAN) {
                item { RepeatingTaskEditor(state = state, viewModel = viewModel) }
                item(key = DAY_SELECTOR_KEY) { DaySelector(state, viewModel::selectDay) }
            }
            item {
                TaskEditor(state = state, viewModel = viewModel)
            }

            if (!draft.trackingOnly) item { SectionTitle("5 · Diary") }
            if (!draft.trackingOnly) item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SwitchCard(
                        title = "Daily note",
                        description = "Participants can write a line about each day.",
                        checked = draft.notesEnabled,
                        onCheckedChange = viewModel::setNotesEnabled,
                    )
                    SwitchCard(
                        title = "Progress photos",
                        description = "Participants can add photos to each day.",
                        checked = draft.photosEnabled,
                        onCheckedChange = viewModel::setPhotosEnabled,
                    )
                }
            }

            item { SectionTitle("6 · Who can find it?") }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceCard(
                        title = Visibility.PUBLIC.label,
                        description = "Listed in Explore and on your profile.",
                        selected = draft.visibility == Visibility.PUBLIC,
                        onSelect = { viewModel.setVisibility(Visibility.PUBLIC) },
                    )
                    ChoiceCard(
                        title = Visibility.LINK_ONLY.label,
                        description = "Only people you share the link with can join.",
                        selected = draft.visibility == Visibility.LINK_ONLY,
                        onSelect = { viewModel.setVisibility(Visibility.LINK_ONLY) },
                    )
                }
            }

            item {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    state.error?.let { ErrorText(it) }
                    Button(
                        onClick = { viewModel.save()?.let(onCreated) },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) { Text(if (state.isEditing) "Save changes" else "Create challenge") }
                }
            }
        }
    }
}

private const val DAY_SELECTOR_KEY = "day-selector"

@Composable
private fun FormField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth().keepsFocusOnTap(),
        singleLine = singleLine,
        minLines = if (singleLine) 1 else 2,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    )
}

@Composable
private fun DaySelector(state: CreateChallengeUiState, onSelect: (Int) -> Unit) {
    val fixedStart = (state.draft.timing as? Timing.Fixed)?.startDate
    if (state.planDays == 0) {
        Text("Choose a valid time window first.", color = MaterialTheme.colorScheme.error)
        return
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(state.planDays) { day ->
            val date = fixedStart?.plus(day, DateTimeUnit.DAY)
            FilterChip(
                selected = day == state.selectedDay,
                onClick = { onSelect(day) },
                label = { Text("Day ${day + 1}" + (date?.let { " · ${it.short()}" } ?: "") + if (state.dayHasTasks(day)) " ✓" else "") },
                colors = chipColors(),
            )
        }
    }
}

/** The repeating tasks a day plan has on top of its per-day to-dos (every plan day or by rule). */
@Composable
private fun RepeatingTaskEditor(
    state: CreateChallengeUiState,
    viewModel: CreateChallengeViewModel,
) {
    if (state.planDays == 0) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Repeating tasks (every plan day or by rule)", style = MaterialTheme.typography.labelLarge)
        if (state.repeatingTasks.isEmpty()) {
            Text("Optional: tasks that come back on several days, e.g. stretching 3× per week.", style = MaterialTheme.typography.bodySmall)
        }
        state.repeatingTasks.forEachIndexed { index, task ->
            TaskDraftEditor(
                key = null,
                index = index,
                task = task,
                viewModel = viewModel,
                repeating = true,
                move = TaskMove("Only on day ${state.selectedDay + 1}") { viewModel.moveTask(index, toRepeating = false) },
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AddTaskButton("Add repeating task") { viewModel.addTask(null) }
            UseExistingTaskButton(state) { viewModel.addExistingTask(null, it) }
        }
    }
}

@Composable
private fun TaskEditor(
    state: CreateChallengeUiState,
    viewModel: CreateChallengeViewModel,
) {
    val dayPlan = state.draft.scheduleMode == ScheduleMode.DAY_PLAN
    if (dayPlan && state.planDays == 0) return
    val key = state.taskKey

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = when {
                state.draft.trackingOnly -> "Tasks of the project"
                dayPlan -> "To-dos of day ${state.selectedDay + 1}"
                else -> "Tasks for every day"
            },
            style = MaterialTheme.typography.labelLarge,
        )
        state.currentTasks.forEachIndexed { index, task ->
            TaskDraftEditor(
                key = key,
                index = index,
                task = task,
                viewModel = viewModel,
                repeating = !dayPlan && !state.draft.trackingOnly,
                plain = state.draft.trackingOnly,
                // A day's to-do can become a repeating task of the plan.
                move = if (dayPlan) TaskMove("Repeat it") { viewModel.moveTask(index, toRepeating = true) } else null,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AddTaskButton("Add task") { viewModel.addTask(key) }
            if (!state.draft.trackingOnly) UseExistingTaskButton(state) { viewModel.addExistingTask(key, it) }
            if (dayPlan && state.selectedDay > 0) {
                OutlinedButton(onClick = viewModel::copyPreviousDay) {
                    Icon(PhosphorIcons.Regular.Copy, contentDescription = null)
                    Text("Copy day ${state.selectedDay}", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        // E.g. 1,000 words × 100 days: the goal participants work towards; short days can be made up.
        state.draft.goals.forEach { (unit, total) ->
            Text(
                text = "Total goal: ${formatUnitAmount(total, unit)} in ${state.planDays} days",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
        }
        if (state.draft.goals.isNotEmpty()) {
            Text(
                "Participants log how much they did each day. Doing less one day can be made up later.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun AddTaskButton(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) {
        Icon(PhosphorIcons.Regular.ListPlus, contentDescription = null)
        Text(label, modifier = Modifier.padding(start = 6.dp))
    }
}

/**
 * Opens a list of the tasks of the user's other challenges; the one tapped is used here too, sharing
 * its tracked time. Hidden while there is nothing to pick.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UseExistingTaskButton(state: CreateChallengeUiState, onPick: (taskId: String) -> Unit) {
    val groups = state.pickableTasks
    if (groups.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) {
        Icon(PhosphorIcons.Regular.LinkSimple, contentDescription = null)
        Text("Use existing task", modifier = Modifier.padding(start = 6.dp))
    }
    if (!open) return
    var query by remember { mutableStateOf("") }
    val shown = groups.matching(query)
    ModalBottomSheet(
        onDismissRequest = { open = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        // Title and search stay on top while the list scrolls.
        Column(
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Use existing task", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Time you track on it counts in both challenges.",
                style = MaterialTheme.typography.bodySmall,
            )
            SearchField(query = query, onQueryChange = { query = it }, placeholder = "Search tasks or challenges")
        }
        Column(
            modifier = Modifier
                .padding(start = 24.dp, end = 24.dp, bottom = 32.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (shown.isEmpty()) {
                Text("No task matches \"${query.trim()}\".", style = MaterialTheme.typography.bodyMedium)
            }
            shown.forEach { group ->
                Text(group.challengeTitle, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                group.tasks.forEach { task ->
                    TextButton(
                        onClick = {
                            onPick(task.id)
                            open = false
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(task.title, modifier = Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

/** A chip that moves a day-plan task between its day and the repeating tasks. */
private class TaskMove(val label: String, val onMove: () -> Unit)

/**
 * Title, remove button and the optional daily amount target or time of one task in list [key],
 * plus how often it repeats ([repeating]) and, in a day plan, a [move] to the other list.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskDraftEditor(
    key: Int?,
    index: Int,
    task: TaskDraft,
    viewModel: CreateChallengeViewModel,
    repeating: Boolean,
    move: TaskMove? = null,
    /** Just a title: tasks of a tracking-only project have no target. */
    plain: Boolean = false,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (task.isLinked) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(PhosphorIcons.Regular.LinkSimple, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    if (task.linkedFrom.isBlank()) "Shared task: its tracked time counts here"
                    else "From ${task.linkedFrom}: its tracked time counts here",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = task.title,
                onValueChange = { viewModel.setTaskTitle(key, index, it) },
                label = { Text(if (key == null && move != null) "Repeating task ${index + 1}" else "Task ${index + 1}") },
                singleLine = true,
                modifier = Modifier.weight(1f).keepsFocusOnTap(),
            )
            IconButton(onClick = { viewModel.removeTask(key, index) }) {
                Icon(PhosphorIcons.Regular.X, contentDescription = "Remove task ${index + 1}")
            }
        }
        if (!plain) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val amount = task.measured && !task.isTimed
            // A shared task counts tracked time: it's ticked or has a time goal, never an amount.
            if (!task.isLinked) FilterChip(
                selected = amount,
                onClick = { viewModel.setTaskMeasured(key, index, !amount) },
                label = { Text("Measure an amount (e.g. words, km)") },
                colors = chipColors(),
            )
            FilterChip(
                selected = task.isTimed,
                onClick = { viewModel.setTaskTimed(key, index, !task.isTimed) },
                label = { Text(if (task.isLinked) "Daily time goal" else "Track time") },
                colors = chipColors(),
            )
            if (move != null) {
                FilterChip(
                    selected = false,
                    onClick = move.onMove,
                    label = { Text(move.label) },
                    leadingIcon = {
                        Icon(
                            if (key == null) PhosphorIcons.Regular.CalendarBlank else PhosphorIcons.Regular.Repeat,
                            contentDescription = null,
                        )
                    },
                    colors = chipColors(),
                )
            }
        }
        if (task.isTimed) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = task.hours,
                    onValueChange = { viewModel.setTaskHours(key, index, it) },
                    label = { Text("Hours per day") },
                    placeholder = { Text("0") },
                    singleLine = true,
                    suffix = { Text("h") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f).keepsFocusOnTap(),
                )
                OutlinedTextField(
                    value = task.target,
                    onValueChange = { viewModel.setTaskTarget(key, index, it) },
                    label = { Text("Minutes") },
                    placeholder = { Text("0") },
                    singleLine = true,
                    suffix = { Text("min") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f).keepsFocusOnTap(),
                )
            }
            if (!task.isLinked) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Participants can count time from their own challenges",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(checked = task.ownSources, onCheckedChange = { viewModel.setTaskOwnSources(key, index, it) })
                }
            }
        } else if (task.measured) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = task.target,
                    onValueChange = { viewModel.setTaskTarget(key, index, it) },
                    label = { Text("Daily target") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f).keepsFocusOnTap(),
                )
                OutlinedTextField(
                    value = task.unit,
                    onValueChange = { viewModel.setTaskUnit(key, index, it) },
                    label = { Text("Unit") },
                    placeholder = { Text("words") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).keepsFocusOnTap(),
                )
            }
        }
        if (repeating) {
            RepeatPicker(task.repeat, onChange = { viewModel.setTaskRepeat(key, index, it) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateButton(
    label: String,
    date: LocalDate,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier) {
        Icon(PhosphorIcons.Regular.CalendarBlank, contentDescription = null)
        Text("$label: ${date.long()}", modifier = Modifier.padding(start = 6.dp))
    }
    if (!open) return

    val pickerState = rememberDatePickerState(initialSelectedDateMillis = date.toEpochMillis())
    DatePickerDialog(
        onDismissRequest = { open = false },
        confirmButton = {
            TextButton(onClick = {
                pickerState.selectedDateMillis?.let { onPick(LocalDate.fromEpochMillis(it)) }
                open = false
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        DatePicker(state = pickerState, colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface))
    }
}
