package tech.hookin.challengor.ui.screens.today.tracker

import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretDown
import com.adamglin.phosphoricons.regular.CaretUp
import com.adamglin.phosphoricons.regular.ChartBar
import com.adamglin.phosphoricons.regular.PencilSimple
import com.adamglin.phosphoricons.regular.Play
import com.adamglin.phosphoricons.regular.ClockCounterClockwise
import com.adamglin.phosphoricons.regular.Stop
import com.adamglin.phosphoricons.regular.Target
import com.adamglin.phosphoricons.regular.Trash
import kotlinx.coroutines.delay
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import tech.hookin.challengor.domain.TimeLogDay
import tech.hookin.challengor.ui.components.AdFormat
import tech.hookin.challengor.ui.components.AdPlacement
import tech.hookin.challengor.ui.components.AdSlot
import tech.hookin.challengor.ui.components.AdsConfig
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.screens.stats.NO_CHALLENGE_TITLE
import tech.hookin.challengor.ui.theme.NoChallengeColor
import tech.hookin.challengor.ui.theme.challengeColor
import tech.hookin.challengor.ui.screens.today.LocalFocusLauncher
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.utils.formatClockTime
import tech.hookin.challengor.ui.utils.formatDuration
import tech.hookin.challengor.ui.utils.long
import tech.hookin.challengor.ui.utils.short
import tech.hookin.challengor.ui.utils.weekdayShort

/** What the sheet is open for: a new entry added by hand, an existing one, or its challenge and task. */
private sealed interface SheetTarget {
    data object New : SheetTarget
    data class Edit(val row: TrackerEntry) : SheetTarget
    data class Settings(val row: TrackerEntry, val task: TrackerTask) : SheetTarget
}

/**
 * The Today tab in tracker mode: a timer bar, this week's total and the entries grouped by day.
 * [onOpenTimeStats] opens the reports (the time statistics).
 */
@Composable
fun TrackerScreen(viewModel: TrackerViewModel, onOpenTimeStats: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val running = state.running
    // Ticks once a second while a timer runs.
    val now by produceState(viewModel.now(), running) {
        value = viewModel.now()
        while (running != null) {
            delay(1000)
            value = viewModel.now()
        }
    }
    var sheet by remember { mutableStateOf<SheetTarget?>(null) }
    // Opened groups (day + task), kept here so they stay open while scrolling.
    var expanded by remember { mutableStateOf(emptySet<String>()) }

    ContentList {
        item(key = "timer") { TimerBar(state, now, viewModel) }
        item(key = "week") {
            WeekHeader(
                totalMillis = state.weekTotalMillis(now),
                onOpenReports = onOpenTimeStats,
                onAddManual = { sheet = SheetTarget.New },
            )
        }
        item(key = "ad-week") { AdSlot(AdPlacement.TRACKER, AdFormat.BANNER) }
        if (state.days.isEmpty()) {
            item(key = "empty") {
                EmptyState(
                    if (state.hasMore) "No time tracked in these weeks. Older entries are further back."
                    else "No time tracked yet. Start the timer above or add an entry by hand.",
                )
            }
        }
        state.days.forEachIndexed { index, day ->
            item(key = "day-${day.date}") {
                DayCard(
                    day = day,
                    today = state.today,
                    expanded = expanded,
                    onToggle = { id -> expanded = if (id in expanded) expanded - id else expanded + id },
                    onContinue = { viewModel.continueEntry(it) },
                    // Time without a challenge has only its own times and description to change.
                    onOpen = { row ->
                        val task = row.task
                        sheet = when {
                            task != null -> SheetTarget.Settings(row, task)
                            row.editable -> SheetTarget.Edit(row)
                            else -> null
                        }
                    },
                    onEdit = { sheet = SheetTarget.Edit(it) },
                    onDelete = { viewModel.deleteEntry(it.entry.id) },
                )
            }
            if ((index + 1) % AdsConfig.FEED_INTERVAL == 0 && index < state.days.lastIndex) {
                item(key = "ad-${day.date}") { AdSlot(AdPlacement.TRACKER, AdFormat.BANNER) }
            }
        }
        if (state.hasMore) {
            item(key = "older") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = viewModel::showOlder) { Text("Show 2 more weeks") }
                }
            }
        }
    }

    when (val target = sheet) {
        null -> Unit
        SheetTarget.New -> EntrySheet(
            title = "Add manual entry",
            initial = remember { newEntryDraft(viewModel.now(), state.today) },
            today = state.today,
            tasksOn = viewModel::tasksOn,
            problemWith = viewModel::problemWith,
            onSave = { task, description, date, startedAt, duration ->
                viewModel.addManualEntry(task, description, date, startedAt, duration)
            },
            onDismiss = { sheet = null },
            projectsOn = viewModel::projectsOn,
            projectTask = viewModel::projectTask,
        )
        is SheetTarget.Settings -> viewModel.settingsOf(target.task)?.let { settings ->
            EntrySettingsSheet(
                settings = settings,
                onRenameChallenge = { viewModel.renameChallenge(settings.challengeId, it) },
                onRenameTask = { viewModel.renameTask(settings.taskId, it) },
                onColor = { viewModel.setColor(settings.challengeId, it) },
                onEditTimes = if (target.row.editable) ({ sheet = SheetTarget.Edit(target.row) }) else null,
                onDismiss = { sheet = null },
                billable = viewModel.entryBillable(target.row.entry.id),
                onBillable = { viewModel.setEntryBillable(target.row.entry.id, it) },
            )
        }
        is SheetTarget.Edit -> EntrySheet(
            title = "Edit entry",
            initial = remember(target) { editEntryDraft(target.row) },
            today = state.today,
            tasksOn = viewModel::tasksOn,
            problemWith = viewModel::problemWith,
            onSave = { task, description, date, startedAt, duration ->
                viewModel.updateEntry(target.row.entry.id, task, description, date, startedAt, duration)
            },
            onDismiss = { sheet = null },
            projectsOn = viewModel::projectsOn,
            projectTask = viewModel::projectTask,
            billable = viewModel.entryBillable(target.row.entry.id),
            onBillable = { viewModel.setEntryBillable(target.row.entry.id, it) },
        )
    }
}

@Composable
private fun TrackerCard(content: @Composable () -> Unit) {
    OnCard {
        Card(
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
        }
    }
}

/** The colour of a challenge, the same as in the time statistics. */
@Composable
private fun colorOf(task: TrackerTask): Color = challengeColor(task.colorIndex)

/** The coloured "project" chip: the challenge a task belongs to, or "No challenge" for [task] `null`. */
@Composable
internal fun ChallengeChip(
    task: TrackerTask?,
    modifier: Modifier = Modifier,
    /** What the chip says; the challenge by default, in its colour either way. */
    text: String = task?.challengeTitle ?: NO_CHALLENGE_TITLE,
) {
    val color = if (task != null) colorOf(task) else NoChallengeColor
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(8.dp).background(color, CircleShape))
            Text(
                text,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TimerBar(state: TrackerUiState, now: Long, viewModel: TrackerViewModel) {
    val running = state.running
    var editing by remember { mutableStateOf(false) }
    if (editing && running != null) {
        RunningEditSheet(
            running = running,
            tasks = state.tasks,
            projects = state.projects,
            onSave = viewModel::retarget,
            onDismiss = { editing = false },
        )
    }
    TrackerCard {
        // Read inside the card: the page scheme's primary is the card's background colour.
        val colors = MaterialTheme.colorScheme
        if (running != null) {
            Text("Tracking", style = MaterialTheme.typography.labelMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // Tap to change the description, project or task while it runs.
                Column(
                    modifier = Modifier.weight(1f).clickable { editing = true },
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            running.title,
                            modifier = Modifier.weight(1f, fill = false),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Icon(PhosphorIcons.Regular.PencilSimple, contentDescription = "Edit description", modifier = Modifier.size(16.dp))
                    }
                    ChallengeChip(running.task)
                }
                Text(
                    formatHms(running.elapsedMillis(now)),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                val openFocus = LocalFocusLauncher.current
                // The focus clock counts down a daily target, which only timed tasks have; time without
                // a challenge has none.
                val task = running.task
                if (openFocus != null && task != null && task.timed) {
                    TextButton(onClick = { openFocus(task.participationId, task.taskId, running.date) }) {
                        Icon(PhosphorIcons.Regular.Target, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("Open the focus clock", modifier = Modifier.padding(start = 6.dp))
                    }
                }
                Box(Modifier.weight(1f))
                Button(
                    onClick = viewModel::stop,
                    colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                ) {
                    Icon(PhosphorIcons.Regular.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Stop", modifier = Modifier.padding(start = 6.dp))
                }
            }
        } else {
            IdleTimer(state, viewModel)
        }
    }
}

/** No timer runs: type or pick what to work on, then start. */
@Composable
private fun IdleTimer(state: TrackerUiState, viewModel: TrackerViewModel) {
    val focusManager = LocalFocusManager.current
    var text by rememberSaveable { mutableStateOf("") }
    var picked by remember { mutableStateOf<TrackerTask?>(null) }
    var managing by remember { mutableStateOf(false) }
    var choosingProject by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    // The project typed text goes to, Clockify-style; kept for the next entry, so a day of one project needs one tap.
    var projectId by rememberSaveable { mutableStateOf<String?>(null) }
    val project = state.projects.find { it.challengeId == projectId }
    // A picked suggestion (or task) starts that task. Typed text goes to the chosen project as its task
    // (new or existing), or without a challenge. A picked task that is gone (e.g. after midnight) or
    // was typed over no longer counts.
    val selected = picked?.takeIf { it in state.tasks && it.title == text.trim() }
    val suggestions = if (selected == null) state.suggestionsFor(text, challengeId = project?.challengeId) else emptyList()
    val colors = MaterialTheme.colorScheme

    fun pick(task: TrackerTask) {
        picked = task
        text = task.title
        // Picking a project's task also picks the project; a checklist task has none.
        projectId = task.challengeId.takeIf { id -> state.projects.any { it.challengeId == id } }
    }

    fun start() {
        val started = when {
            selected != null -> viewModel.start(selected)
            project != null && text.isNotBlank() -> viewModel.startInProject(project, text)
            else -> viewModel.startUnassigned(text)
        }
        if (started) {
            text = ""
            picked = null
            focusManager.clearFocus()
        }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(MAX_TITLE_LENGTH) },
        modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        singleLine = true,
        placeholder = { Text("What are you working on?") },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { if (text.isNotBlank()) start() }),
    )
    ProjectPicker(project, onClick = { choosingProject = true })
    suggestions.forEach { task ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { pick(task) }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(task.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            ChallengeChip(task, Modifier.widthIn(max = 160.dp))
        }
    }
    if (selected == null && text.isNotBlank()) {
        val typed = text.trim()
        val known = project != null && state.tasks.any { it.challengeId == project.challengeId && it.title.equals(typed, ignoreCase = true) }
        Text(
            when {
                project == null && state.projects.isNotEmpty() ->
                    "Starts “$typed” without a challenge. Pick a challenge to track it there, or assign it later."
                project == null -> "Starts “$typed” without a challenge. You can assign it to a task later."
                known -> "Starts “$typed” in ${project.title}."
                else -> "Starts “$typed” in ${project.title} as a new task."
            },
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TaskPicker(
            tasks = state.tasks,
            selected = selected,
            onPick = ::pick,
            modifier = Modifier.weight(1f),
            recent = state.recent,
            onManage = { managing = true },
            projects = state.projects,
            addLabel = { typed -> project?.let { "Add “$typed” to ${it.title}" } ?: "Add “$typed” without a challenge" },
            // The name goes in as the description; Start makes it the project's task.
            onAdd = { typed ->
                text = typed.take(MAX_TITLE_LENGTH)
                picked = null
            },
            onPickProject = { id ->
                projectId = id
                // The project alone: a picked task's title makes room for the description to type.
                if (picked != null) {
                    picked = null
                    text = ""
                }
                // Straight on to typing the description; harmless if the field can't take focus yet.
                runCatching { focusRequester.requestFocus() }
            },
        )
        Text(formatHms(0), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Button(onClick = ::start, enabled = selected != null || text.isNotBlank()) {
            Icon(PhosphorIcons.Regular.Play, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Start", modifier = Modifier.padding(start = 6.dp))
        }
    }
    if (choosingProject) {
        ProjectPickerSheet(
            projects = state.projects,
            onPick = {
                projectId = it?.challengeId
                // A picked task of another challenge no longer fits the project.
                if (picked != null && picked?.challengeId != it?.challengeId) picked = null
                choosingProject = false
            },
            onDismiss = { choosingProject = false },
            onAdd = { name ->
                viewModel.addProject(name)?.let { added ->
                    projectId = added
                    if (picked != null && picked?.challengeId != added) picked = null
                }
                choosingProject = false
            },
        )
    }
    if (managing) {
        val switches by viewModel.switches.collectAsStateWithLifecycle()
        ManageTasksSheet(
            groups = switches,
            onChallenge = viewModel::setChallengeHidden,
            onTask = viewModel::setTaskHidden,
            onDismiss = { managing = false },
        )
    }
}

/** "Pick a challenge ▾", or the chosen one: opens the challenge list, like [TaskPicker] does for tasks. */
@Composable
internal fun ProjectPicker(
    project: TrackerProject?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** What it says while none is chosen. */
    emptyLabel: String = "Pick a challenge",
) {
    Row(
        modifier = modifier.clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (project != null) {
            ProjectChip(project, onClick = onClick, modifier = Modifier.weight(1f, fill = false))
        } else {
            Text(
                emptyLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
            )
        }
        Icon(PhosphorIcons.Regular.CaretDown, contentDescription = "Choose a challenge", modifier = Modifier.size(14.dp))
    }
}

/** A button showing the chosen task's challenge, opening a searchable sheet of all tasks to pick from. */
@Composable
internal fun TaskPicker(
    tasks: List<TrackerTask>,
    selected: TrackerTask?,
    onPick: (TrackerTask) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Pick a task",
    /** Offers "No task" at the top of the list, for time without a challenge. */
    onClear: (() -> Unit)? = null,
    /** Recently tracked tasks, shown on top. */
    recent: List<TrackerTask> = emptyList(),
    /** Opens the tracker's switches from the sheet. */
    onManage: (() -> Unit)? = null,
    /** Projects whose headline in the sheet picks the project itself, see [TaskPickerSheet]. */
    projects: List<TrackerProject> = emptyList(),
    onPickProject: ((challengeId: String) -> Unit)? = null,
    /** Offers the searched name when no task has it, see [TaskPickerSheet]. */
    addLabel: ((String) -> String)? = null,
    onAdd: ((String) -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = modifier.clickable(enabled = tasks.isNotEmpty() || projects.isNotEmpty() || onClear != null || onManage != null) { open = true }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (selected != null) {
            // The task itself (its description); the project already has its own chip.
            ChallengeChip(selected, Modifier.weight(1f, fill = false), text = selected.title.ifBlank { "New task" })
        } else {
            Text(
                if (tasks.isEmpty()) "No tasks today" else placeholder,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (tasks.isNotEmpty() || projects.isNotEmpty() || onClear != null || onManage != null) {
            Icon(PhosphorIcons.Regular.CaretDown, contentDescription = "Choose a task", modifier = Modifier.size(14.dp))
        }
    }
    if (open) {
        TaskPickerSheet(
            tasks = tasks,
            recent = recent,
            onPick = {
                onPick(it)
                open = false
            },
            onDismiss = { open = false },
            onClear = onClear?.let { clear -> { clear(); open = false } },
            onManage = onManage?.let { manage -> { open = false; manage() } },
            projects = projects,
            onPickProject = onPickProject?.let { pickProject -> { id: String -> open = false; pickProject(id) } },
            addLabel = addLabel,
            onAdd = onAdd?.let { add -> { typed: String -> open = false; add(typed) } },
        )
    }
}

@Composable
private fun WeekHeader(totalMillis: Long, onOpenReports: () -> Unit, onAddManual: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text("This week", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onBackground)
                Text(
                    formatDuration(totalMillis),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            TextButton(onClick = onOpenReports) {
                Icon(PhosphorIcons.Regular.ChartBar, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Reports", modifier = Modifier.padding(start = 6.dp))
            }
        }
        TextButton(onClick = onAddManual) {
            Icon(PhosphorIcons.Regular.ClockCounterClockwise, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Add manual entry", modifier = Modifier.padding(start = 6.dp))
        }
    }
}

private fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Today"
    today.minus(1, DateTimeUnit.DAY) -> "Yesterday"
    else -> "${date.weekdayShort()}, ${if (date.year == today.year) date.short() else date.long()}"
}

@Composable
private fun DayCard(
    day: TimeLogDay<TrackerEntry>,
    today: LocalDate,
    expanded: Set<String>,
    onToggle: (String) -> Unit,
    onContinue: (TrackerEntry) -> Unit,
    onOpen: (TrackerEntry) -> Unit,
    onEdit: (TrackerEntry) -> Unit,
    onDelete: (TrackerEntry) -> Unit,
) {
    val divider = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    TrackerCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(dayLabel(day.date, today), modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Text("Total ${formatDuration(day.totalMillis)}", style = MaterialTheme.typography.labelLarge)
        }
        groupEntries(day.items).forEachIndexed { index, group ->
            if (index > 0) HorizontalDivider(color = divider)
            if (group.count == 1) {
                val row = group.latest
                EntryRow(row, onOpen = { onOpen(row) }, onContinue = { onContinue(row) }, onEdit = { onEdit(row) }, onDelete = { onDelete(row) })
            } else {
                val id = "${day.date}|${group.key}"
                val open = id in expanded
                GroupRow(group, open = open, onToggle = { onToggle(id) }, onOpen = { onOpen(group.latest) }, onContinue = { onContinue(group.latest) })
                if (open) {
                    group.entries.forEach { row ->
                        HorizontalDivider(color = divider, modifier = Modifier.padding(start = 24.dp))
                        EntryRow(
                            row,
                            onOpen = { onOpen(row) },
                            onContinue = { onContinue(row) },
                            onEdit = { onEdit(row) },
                            onDelete = { onDelete(row) },
                            modifier = Modifier.padding(start = 24.dp),
                            nested = true,
                        )
                    }
                }
            }
        }
    }
}

/** "9:05 – 17:30 · 1h 15m", or "Logged · 30m" for typed-in minutes, which have no time of day. */
private fun timesText(hasTimeOfDay: Boolean, startedAt: Long, endedAt: Long, millis: Long): String =
    if (hasTimeOfDay) "${formatClockTime(startedAt)} – ${formatClockTime(endedAt)} · ${formatDuration(millis)}" else "Logged · ${formatDuration(millis)}"

/**
 * One time entry. Tapping the text opens [onOpen] (the challenge and task settings). [nested] is a
 * single entry inside an opened group: it only shows its times, the group row shows the rest.
 */
@Composable
private fun EntryRow(
    row: TrackerEntry,
    onOpen: () -> Unit,
    onContinue: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    nested: Boolean = false,
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(modifier = Modifier.weight(1f).clickable(onClick = onOpen), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (!nested) {
                Text(row.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                ChallengeChip(row.task)
            }
            Text(
                timesText(row.entry.hasTimeOfDay, row.entry.startedAt, row.endedAt, row.entry.durationMillis),
                style = if (nested) MaterialTheme.typography.bodySmall else MaterialTheme.typography.labelSmall,
            )
        }
        if (!nested) {
            IconButton(onClick = onContinue, enabled = row.canContinue, modifier = Modifier.size(36.dp)) {
                Icon(PhosphorIcons.Regular.Play, contentDescription = "Continue", modifier = Modifier.size(18.dp))
            }
        }
        IconButton(onClick = onEdit, enabled = row.editable, modifier = Modifier.size(36.dp)) {
            Icon(PhosphorIcons.Regular.PencilSimple, contentDescription = "Edit entry", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDelete, enabled = row.deletable, modifier = Modifier.size(36.dp)) {
            Icon(PhosphorIcons.Regular.Trash, contentDescription = "Delete entry", modifier = Modifier.size(18.dp))
        }
    }
}

/** Several entries of the same task on one day, as one row with their count, total and an arrow to open them. */
@Composable
private fun GroupRow(group: TrackerGroup, open: Boolean, onToggle: () -> Unit, onOpen: () -> Unit, onContinue: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            onClick = onToggle,
            shape = RoundedCornerShape(6.dp),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
            modifier = Modifier.size(28.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Text("${group.count}", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(modifier = Modifier.weight(1f).clickable(onClick = onOpen).padding(start = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(group.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ChallengeChip(group.task)
            Text(timesText(group.hasTimeOfDay, group.startedAt, group.endedAt, group.totalMillis), style = MaterialTheme.typography.labelSmall)
        }
        IconButton(onClick = onContinue, enabled = group.latest.canContinue, modifier = Modifier.size(36.dp)) {
            Icon(PhosphorIcons.Regular.Play, contentDescription = "Continue", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onToggle, modifier = Modifier.size(36.dp)) {
            Icon(
                if (open) PhosphorIcons.Regular.CaretUp else PhosphorIcons.Regular.CaretDown,
                contentDescription = if (open) "Hide the ${group.count} entries" else "Show the ${group.count} entries",
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private const val MAX_TITLE_LENGTH = 80
