package tech.hookin.challengor.ui.screens.today.tracker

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

/** What the entry sheet is open for: a new entry added by hand, or an existing one. */
private sealed interface SheetTarget {
    data object New : SheetTarget
    data class Edit(val row: TrackerEntry) : SheetTarget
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

    ContentList {
        item(key = "timer") { TimerBar(state, now, viewModel) }
        item(key = "week") {
            WeekHeader(
                totalMillis = state.weekTotalMillis(now),
                onOpenReports = onOpenTimeStats,
                onAddManual = { sheet = SheetTarget.New },
            )
        }
        if (state.days.isEmpty()) {
            item(key = "empty") { EmptyState("No time tracked yet. Start the timer above or add an entry by hand.") }
        }
        state.days.forEach { day ->
            item(key = "day-${day.date}") {
                DayCard(
                    day = day,
                    today = state.today,
                    onContinue = { viewModel.continueEntry(it) },
                    onEdit = { sheet = SheetTarget.Edit(it) },
                    onDelete = { viewModel.deleteEntry(it.entry.id) },
                )
            }
        }
        if (state.hasMore) {
            item(key = "older") {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    TextButton(onClick = viewModel::showOlder) { Text("Show older entries") }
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
        )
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
internal fun ChallengeChip(task: TrackerTask?, modifier: Modifier = Modifier) {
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
                task?.challengeTitle ?: NO_CHALLENGE_TITLE,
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
    TrackerCard {
        // Read inside the card: the page scheme's primary is the card's background colour.
        val colors = MaterialTheme.colorScheme
        if (running != null) {
            Text("Tracking", style = MaterialTheme.typography.labelMedium)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        running.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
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
    // Only a picked suggestion (or task) starts a challenge task; typed text alone is tracked without
    // a challenge. A picked task that is gone (e.g. after midnight) or was typed over no longer counts.
    val selected = picked?.takeIf { it in state.tasks && it.title == text.trim() }
    val suggestions = if (selected == null) state.suggestionsFor(text) else emptyList()
    val colors = MaterialTheme.colorScheme

    fun start() {
        val started = selected?.let(viewModel::start) ?: viewModel.startUnassigned(text)
        if (started) {
            text = ""
            picked = null
            focusManager.clearFocus()
        }
    }

    OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(MAX_TITLE_LENGTH) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        placeholder = { Text("What are you working on?") },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Go),
        keyboardActions = KeyboardActions(onGo = { if (text.isNotBlank()) start() }),
    )
    suggestions.forEach { task ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    picked = task
                    text = task.title
                }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(task.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            ChallengeChip(task, Modifier.widthIn(max = 160.dp))
        }
    }
    if (selected == null && text.isNotBlank()) {
        Text(
            "Starts “${text.trim()}” without a challenge. You can assign it to a task later.",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TaskPicker(
            tasks = state.tasks,
            selected = selected,
            onPick = {
                picked = it
                text = it.title
            },
            modifier = Modifier.weight(1f),
        )
        Text(formatHms(0), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Button(onClick = ::start, enabled = selected != null || text.isNotBlank()) {
            Icon(PhosphorIcons.Regular.Play, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Start", modifier = Modifier.padding(start = 6.dp))
        }
    }
}

/** A button showing the chosen task's challenge, opening a menu of all tasks to pick from. */
@Composable
internal fun TaskPicker(
    tasks: List<TrackerTask>,
    selected: TrackerTask?,
    onPick: (TrackerTask) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "Pick a task",
    /** Offers "No task" at the top of the menu, for time without a challenge. */
    onClear: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier.clickable(enabled = tasks.isNotEmpty() || onClear != null) { open = true }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (selected != null) {
                ChallengeChip(selected, Modifier.weight(1f, fill = false))
            } else {
                Text(
                    if (tasks.isEmpty()) "No tasks today" else placeholder,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (tasks.isNotEmpty() || onClear != null) {
                Icon(PhosphorIcons.Regular.CaretDown, contentDescription = "Choose a task", modifier = Modifier.size(14.dp))
            }
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (onClear != null) {
                DropdownMenuItem(
                    text = { Text("No task") },
                    leadingIcon = { Box(Modifier.size(10.dp).background(MaterialTheme.colorScheme.outline, CircleShape)) },
                    onClick = {
                        onClear()
                        open = false
                    },
                )
            }
            tasks.forEach { task ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(task.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(task.challengeTitle, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    },
                    leadingIcon = { Box(Modifier.size(10.dp).background(colorOf(task), CircleShape)) },
                    onClick = {
                        onPick(task)
                        open = false
                    },
                )
            }
        }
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
    onContinue: (TrackerEntry) -> Unit,
    onEdit: (TrackerEntry) -> Unit,
    onDelete: (TrackerEntry) -> Unit,
) {
    TrackerCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(dayLabel(day.date, today), modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
            Text("Total ${formatDuration(day.totalMillis)}", style = MaterialTheme.typography.labelLarge)
        }
        day.items.forEachIndexed { index, row ->
            if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            EntryRow(row, onContinue = { onContinue(row) }, onEdit = { onEdit(row) }, onDelete = { onDelete(row) })
        }
    }
}

@Composable
private fun EntryRow(row: TrackerEntry, onContinue: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(row.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            ChallengeChip(row.task)
            Text(
                // Typed-in minutes have no time of day, so no made-up clock times.
                if (row.entry.hasTimeOfDay) {
                    "${formatClockTime(row.entry.startedAt)} – ${formatClockTime(row.endedAt)} · ${formatDuration(row.entry.durationMillis)}"
                } else {
                    "Logged · ${formatDuration(row.entry.durationMillis)}"
                },
                style = MaterialTheme.typography.labelSmall,
            )
        }
        IconButton(onClick = onContinue, enabled = row.canContinue, modifier = Modifier.size(36.dp)) {
            Icon(PhosphorIcons.Regular.Play, contentDescription = "Continue", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onEdit, enabled = row.editable, modifier = Modifier.size(36.dp)) {
            Icon(PhosphorIcons.Regular.PencilSimple, contentDescription = "Edit entry", modifier = Modifier.size(18.dp))
        }
        IconButton(onClick = onDelete, enabled = row.editable, modifier = Modifier.size(36.dp)) {
            Icon(PhosphorIcons.Regular.Trash, contentDescription = "Delete entry", modifier = Modifier.size(18.dp))
        }
    }
}

private const val MAX_TITLE_LENGTH = 80
