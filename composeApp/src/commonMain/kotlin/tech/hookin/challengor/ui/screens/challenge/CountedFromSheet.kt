package tech.hookin.challengor.ui.screens.challenge

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretRight
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.recentlyTrackedTaskIds
import tech.hookin.challengor.data.tasksOf
import tech.hookin.challengor.model.CountedSources
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.ui.components.SearchField
import tech.hookin.challengor.ui.utils.plural
import tech.hookin.challengor.ui.utils.searchGroups

/** A task of this challenge that counts time from what the participant chooses, with their current choice. */
data class CountedTask(val taskId: String, val title: String, val sources: CountedSources)

/** One of the participant's other challenges, which can count as a whole or by single [tasks]. */
data class CountedOption(val challengeId: String, val title: String, val tasks: List<CountedOptionTask>)

data class CountedOptionTask(val id: String, val title: String)

/**
 * The challenges [userId] takes part in (not left, not deleted, not their everyday tasks) except
 * [exceptChallengeId], by title, with their tasks that pass [keep]: what can count for a task. Linked
 * tasks are left out, since their time is saved on the original.
 */
fun LocalState.countedOptionsFor(
    userId: String,
    exceptChallengeId: String?,
    keep: (TaskTemplate) -> Boolean = { true },
): List<CountedOption> =
    participations
        .filter { it.userId == userId && !it.left && it.challengeId != exceptChallengeId }
        .mapNotNull { p -> challenge(p.challengeId)?.takeIf { !it.deleted && !it.personal } }
        .distinctBy { it.id }
        .sortedBy { it.title.lowercase() }
        .map { challenge ->
            CountedOption(
                challengeId = challenge.id,
                title = challenge.title,
                tasks = tasksOf(challenge.id)
                    .filter { !it.deleted && it.linkedTaskId == null && keep(it) }
                    .sortedWith(compareBy({ it.dayIndex ?: -1 }, { it.position }))
                    .map { CountedOptionTask(it.id, it.title) },
            )
        }
        .filter { it.tasks.isNotEmpty() }

/** How far back "recently used" looks. */
const val RECENT_COUNTED_DAYS = 30

/**
 * What the choice offers: the tasks used lately right away, everything else only once asked for, since
 * long histories (e.g. imported projects) make the full list slow to build and draw.
 */
class CountedChoices(val recent: List<CountedOption>, loadAll: () -> List<CountedOption>) {
    val all: List<CountedOption> by lazy(loadAll)
}

/**
 * [countedOptionsFor] split into [CountedChoices]: recent are tasks with time in the last
 * [RECENT_COUNTED_DAYS] days, plus what is [chosen] already, so nothing ticked is hidden.
 */
fun LocalState.countedChoicesFor(
    userId: String,
    exceptChallengeId: String?,
    today: LocalDate,
    chosen: CountedSources = CountedSources(),
): CountedChoices {
    val used = recentlyTrackedTaskIds(userId, since = today.minus(RECENT_COUNTED_DAYS, DateTimeUnit.DAY))
    val recent = countedOptionsFor(userId, exceptChallengeId) { task ->
        task.id in used || task.id in chosen.taskIds || task.challengeId in chosen.challengeIds
    }
    return CountedChoices(recent) { countedOptionsFor(userId, exceptChallengeId) }
}

/**
 * The options matching what was typed into the search, ignoring case and extra spaces:
 * a matching challenge shows all its tasks, otherwise only its tasks whose title matches.
 */
fun List<CountedOption>.matching(query: String): List<CountedOption> =
    searchGroups(
        query,
        groupName = { it.title },
        items = { it.tasks },
        itemName = { it.title },
        withItems = { option, tasks -> option.copy(tasks = tasks) },
    )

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
 * Picks which of the participant's options count for [task]: a whole challenge (all its tasks) or single
 * tasks. Shows the recently used ones first; "Show all" or searching loads the rest. Nothing is saved
 * until the button at the bottom, which stays in view while the list scrolls.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CountedFromSheet(
    task: CountedTask,
    choices: CountedChoices,
    onSave: (taskId: String, sources: CountedSources) -> Unit,
    onDismiss: () -> Unit,
    title: String = "What counts for ${task.title}?",
    saveLabel: String = "Save",
) {
    var challengeIds by remember(task.taskId) { mutableStateOf(task.sources.challengeIds) }
    var taskIds by remember(task.taskId) { mutableStateOf(task.sources.taskIds) }
    var query by remember { mutableStateOf("") }
    var showAll by remember { mutableStateOf(false) }
    val everything = showAll || query.isNotBlank()
    val options = if (everything) choices.all else choices.recent
    val shown = options.matching(query)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        // Title and search stay on top, the button at the bottom; only the list scrolls.
        Column(
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Time you track there also counts here. It is only saved once.", style = MaterialTheme.typography.bodySmall)
            SearchField(query = query, onQueryChange = { query = it }, placeholder = "Search tasks or challenges")
            if (!everything) Text("Used in the last month", style = MaterialTheme.typography.labelLarge)
        }
        LazyColumn(
            modifier = Modifier.weight(1f, fill = false).padding(horizontal = 24.dp),
        ) {
            if (shown.isEmpty()) {
                item(key = "empty") {
                    Text(
                        when {
                            query.isNotBlank() -> "Nothing matches \"${query.trim()}\"."
                            everything -> "You're not in any other challenge yet."
                            else -> "No time tracked in the last month."
                        },
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                }
            }
            shown.forEach { option ->
                val whole = option.challengeId in challengeIds
                item(key = "c-${option.challengeId}") {
                    CheckRow(
                        label = option.title,
                        checked = whole,
                        bold = true,
                        onChange = { on -> challengeIds = if (on) challengeIds + option.challengeId else challengeIds - option.challengeId },
                    )
                }
                items(option.tasks, key = { "t-${option.challengeId}-${it.id}" }) { optionTask ->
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
            if (!everything) {
                item(key = "all") {
                    TextButton(onClick = { showAll = true }) { Text("Show all challenges") }
                }
            }
        }
        Button(
            onClick = {
                // Tasks of a challenge that counts as a whole don't need their own tick.
                val covered = options.filter { it.challengeId in challengeIds }.flatMap { o -> o.tasks.map { it.id } }
                onSave(task.taskId, CountedSources(challengeIds, taskIds - covered.toSet()))
                onDismiss()
            },
            modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 24.dp),
        ) { Text(saveLabel) }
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
