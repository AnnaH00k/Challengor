package tech.hookin.challengor.ui.screens.today.tracker

import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.Regular
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.ui.theme.challengeColor

/**
 * Picks a task to track: a search over task and challenge names, the recently tracked tasks on top,
 * then all tasks grouped by challenge. Long lists (e.g. projects imported from Clockify) stay quick.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TaskPickerSheet(
    tasks: List<TrackerTask>,
    recent: List<TrackerTask>,
    onPick: (TrackerTask) -> Unit,
    onDismiss: () -> Unit,
    /** Offers "No task" at the top, for time without a challenge. */
    onClear: (() -> Unit)? = null,
    /** Opens the tracker's switches, to turn challenges and tasks on or off. */
    onManage: (() -> Unit)? = null,
    /** Projects whose headline picks the project itself (no task), for a description typed afterwards. */
    projects: List<TrackerProject> = emptyList(),
    onPickProject: ((challengeId: String) -> Unit)? = null,
    /** When the search finds no task of that name: what adding it does, e.g. "Add “x” to Minijob". */
    addLabel: ((String) -> String)? = null,
    onAdd: ((String) -> Unit)? = null,
) {
    val projectIds = projects.mapTo(HashSet()) { it.challengeId }
    var query by remember { mutableStateOf("") }
    val text = query.trim()
    val matching = if (text.isEmpty()) tasks else tasks.filter { it.matches(text) }
    val groups = matching.groupBy { it.challengeId }.values.toList()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxHeight(0.9f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pick a task", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (onManage != null) TextButton(onClick = onManage) { Text("Manage tasks") }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search tasks and challenges") },
            )
            LazyColumn(Modifier.weight(1f)) {
                if (onAdd != null && addLabel != null && text.isNotEmpty() && tasks.none { it.title.trim().equals(text, ignoreCase = true) }) {
                    item(key = "add") { AddRow(addLabel(text)) { onAdd(text) } }
                }
                if (onClear != null && text.isEmpty()) {
                    item(key = "none") {
                        PickRow("No task", null, MaterialTheme.colorScheme.outline) { onClear() }
                    }
                }
                if (text.isEmpty() && recent.isNotEmpty()) {
                    item(key = "recent-header") { GroupHeader("Recent", null) }
                    items(recent, key = { "recent-${it.participationId}-${it.taskId}" }) { task ->
                        PickRow(task.title, task.challengeTitle, challengeColor(task.colorIndex)) { onPick(task) }
                    }
                }
                groups.forEach { group ->
                    val first = group.first()
                    val pickProject = onPickProject?.takeIf { first.challengeId in projectIds }
                    item(key = "header-${first.participationId}") {
                        GroupHeader(
                            first.challengeTitle,
                            challengeColor(first.colorIndex),
                            onClick = pickProject?.let { pick -> { pick(first.challengeId) } },
                        )
                    }
                    items(group, key = { "${it.participationId}-${it.taskId}" }) { task ->
                        PickRow(task.title, null, challengeColor(task.colorIndex)) { onPick(task) }
                    }
                }
                // Projects without a task to show (new, or all switched off) can still be picked by name.
                if (onPickProject != null) {
                    val shown = groups.mapTo(HashSet()) { it.first().challengeId }
                    projects.filter { it.challengeId !in shown && (text.isEmpty() || it.title.contains(text, ignoreCase = true)) }
                        .forEach { project ->
                            item(key = "project-${project.challengeId}") {
                                GroupHeader(project.title, challengeColor(project.colorIndex), onClick = { onPickProject(project.challengeId) })
                            }
                        }
                }
                if (matching.isEmpty() && (onPickProject == null || projects.none { text.isEmpty() || it.title.contains(text, ignoreCase = true) })) {
                    item(key = "empty") {
                        Text(
                            if (tasks.isEmpty()) "No tasks to track today." else "Nothing matches “$text”.",
                            modifier = Modifier.padding(vertical = 16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** A group's headline; with [onClick] (a project) it picks the project itself, without a task. */
@Composable
private fun GroupHeader(title: String, color: Color?, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (color != null) Box(Modifier.size(10.dp).background(color, CircleShape))
        Text(
            title,
            modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onClick != null) {
            Text("Use challenge", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun PickRow(title: String, subtitle: String?, color: Color, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

/**
 * The tracker's switches: which challenges and tasks are offered for timing. Switched-off ones keep
 * their tracked time in the statistics and can be switched on again any time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ManageTasksSheet(
    groups: List<TrackerSwitchGroup>,
    onChallenge: (challengeId: String, hidden: Boolean) -> Unit,
    onTask: (challengeId: String, taskId: String, hidden: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf(emptySet<String>()) }
    val text = query.trim()
    val shown = if (text.isEmpty()) {
        groups
    } else {
        groups.mapNotNull { group ->
            when {
                group.title.contains(text, ignoreCase = true) -> group
                else -> group.copy(tasks = group.tasks.filter { it.title.contains(text, ignoreCase = true) }).takeIf { it.tasks.isNotEmpty() }
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxHeight(0.9f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Manage tasks", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Switch off what you don't work on any more, so it doesn't clutter the task list. Its tracked time still counts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text("Search tasks and challenges") },
            )
            LazyColumn(Modifier.weight(1f)) {
                shown.forEachIndexed { index, group ->
                    if (group.hidden && (index == 0 || !shown[index - 1].hidden)) {
                        item(key = "off-header") {
                            Text(
                                "Switched off",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                            )
                        }
                    }
                    item(key = "challenge-${group.challengeId}") {
                        val open = group.challengeId in expanded || text.isNotEmpty()
                        Column {
                            HorizontalDivider()
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(Modifier.size(10.dp).background(challengeColor(group.colorIndex), CircleShape))
                                Column(Modifier.weight(1f)) {
                                    Text(group.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val label = "${group.tasks.size} " + if (group.tasks.size == 1) "task" else "tasks"
                                    Text(
                                        if (open) "Hide $label" else "Show $label",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.clickable {
                                            expanded = if (group.challengeId in expanded) expanded - group.challengeId else expanded + group.challengeId
                                        },
                                    )
                                }
                                Switch(checked = !group.hidden, onCheckedChange = { on -> onChallenge(group.challengeId, !on) })
                            }
                            if (open) {
                                group.tasks.forEach { task ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(task.title, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Switch(
                                            checked = !task.hidden,
                                            enabled = !group.hidden,
                                            onCheckedChange = { on -> onTask(group.challengeId, task.taskId, !on) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (shown.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            if (groups.isEmpty()) "Join or create a challenge to track time for its tasks." else "Nothing matches “$text”.",
                            modifier = Modifier.padding(vertical = 16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** Picks the tracking-only project a typed description goes to, or none. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProjectPickerSheet(
    projects: List<TrackerProject>,
    onPick: (TrackerProject?) -> Unit,
    onDismiss: () -> Unit,
    /** Makes a new project of the searched name when none has it. */
    onAdd: ((String) -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    val text = query.trim()
    val matching = if (text.isEmpty()) projects else projects.filter { it.title.contains(text, ignoreCase = true) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxHeight(0.7f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Challenge", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                placeholder = { Text(if (onAdd != null) "Search or add a challenge" else "Search challenges") },
            )
            LazyColumn(Modifier.weight(1f)) {
                if (onAdd != null && text.isNotEmpty() && projects.none { it.title.trim().equals(text, ignoreCase = true) }) {
                    item(key = "add") { AddRow("Add challenge “$text”") { onAdd(text) } }
                }
                if (text.isEmpty()) {
                    item(key = "none") { PickRow("No challenge", "Track it without a challenge", MaterialTheme.colorScheme.outline) { onPick(null) } }
                }
                items(matching, key = { it.challengeId }) { project ->
                    PickRow(project.title, null, challengeColor(project.colorIndex)) { onPick(project) }
                }
                if (projects.isEmpty() && text.isEmpty()) {
                    item(key = "empty") {
                        Text(
                            "No challenges to track yet. Type a name above to add one, or import from Clockify in Settings.",
                            modifier = Modifier.padding(vertical = 16.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/** "Add …": what the search typed, as a new item. */
@Composable
private fun AddRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        androidx.compose.material3.Icon(
            com.adamglin.PhosphorIcons.Regular.Plus,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(label, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The project chip under the tracker's text field: the chosen project, or "No project". */
@Composable
internal fun ProjectChip(project: TrackerProject?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val color = project?.let { challengeColor(it.colorIndex) } ?: MaterialTheme.colorScheme.outline
    androidx.compose.material3.Surface(
        modifier = modifier.clickable(onClick = onClick),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(Modifier.size(8.dp).background(color, CircleShape))
            Text(
                project?.title ?: "No challenge",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Changes what the running timer runs for, keeping its start: the description (in a project it is
 * the task, found or made on saving) and the project or checklist task, like the entry editor.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RunningEditSheet(
    running: TrackerRunning,
    tasks: List<TrackerTask>,
    projects: List<TrackerProject>,
    /** `true` if saved. Exactly one of task (checklist), project or neither; [String] the description. */
    onSave: (task: TrackerTask?, project: TrackerProject?, description: String) -> Boolean,
    onDismiss: () -> Unit,
) {
    val initial = running.task
    var project by remember { mutableStateOf(initial?.project) }
    var task by remember { mutableStateOf(initial?.takeIf { !it.trackingOnly }) }
    var description by remember { mutableStateOf(initial?.takeIf { it.trackingOnly }?.title ?: running.description) }
    var failed by remember { mutableStateOf(false) }
    val options = task?.let { t -> if (t in tasks) tasks else tasks + t } ?: tasks
    val allProjects = initial?.project?.takeIf { p -> projects.none { it.challengeId == p.challengeId } }?.let { projects + it } ?: projects
    val checklistTask = task
    val problem = when {
        checklistTask == null && description.isBlank() ->
            project?.let { "Describe what you're doing: it becomes a task of ${it.title}" } ?: "Describe what you're doing or pick a task"
        failed -> "That can't be tracked today"
        else -> null
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Edit running timer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = checklistTask?.title ?: description,
                onValueChange = {
                    description = it.take(tech.hookin.challengor.model.MAX_ENTRY_DESCRIPTION_LENGTH)
                    failed = false
                },
                label = { Text("Description") },
                singleLine = true,
                enabled = checklistTask == null,
                supportingText = when {
                    checklistTask != null -> ({ Text("A task of ${checklistTask.challengeTitle}. Pick another task to change it.") })
                    project != null -> ({ Text("Becomes a task of ${project?.title}, or goes to its task of that name.") })
                    else -> null
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    project?.let { "in ${it.title}" } ?: checklistTask?.let { "in ${it.challengeTitle}" } ?: "No challenge",
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TaskPicker(
                    tasks = options,
                    selected = checklistTask ?: project?.let {
                        TrackerTask(it.participationId, it.challengeId, it.title, "", description.trim(), timed = false, colorIndex = it.colorIndex, trackingOnly = true)
                    },
                    onPick = { picked ->
                        if (picked.trackingOnly) {
                            project = picked.project
                            task = null
                            description = picked.title
                        } else {
                            task = picked
                            project = null
                        }
                        failed = false
                    },
                    placeholder = "Pick a challenge or task",
                    onClear = {
                        checklistTask?.let { description = it.title }
                        task = null
                        project = null
                        failed = false
                    },
                    projects = allProjects,
                    addLabel = { typed -> project?.let { "Add “$typed” to ${it.title}" } ?: "Add “$typed” without a challenge" },
                    onAdd = { typed ->
                        task = null
                        description = typed.take(tech.hookin.challengor.model.MAX_ENTRY_DESCRIPTION_LENGTH)
                        failed = false
                    },
                    onPickProject = { id ->
                        checklistTask?.let { description = it.title }
                        project = allProjects.find { it.challengeId == id }
                        task = null
                        failed = false
                    },
                )
            }
            if (problem != null) {
                Text(problem, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                androidx.compose.material3.Button(
                    onClick = { if (onSave(checklistTask, project, description.trim())) onDismiss() else failed = true },
                    enabled = problem == null || failed,
                ) { Text("Save") }
            }
        }
    }
}
