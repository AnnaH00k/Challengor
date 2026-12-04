package tech.hookin.challengor.ui.screens.create

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Copy
import com.adamglin.phosphoricons.regular.ListPlus
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.plus
import tech.hookin.challengor.domain.TIME_UNIT
import tech.hookin.challengor.model.CountedSources
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.ui.components.chipColors
import tech.hookin.challengor.ui.utils.formatUnitAmount
import tech.hookin.challengor.ui.utils.short

internal const val DAY_SELECTOR_KEY = "day-selector"

/**
 * Step 4: the tasks, each in its own box. A day plan first shows its repeating tasks in a tinted box,
 * then a day picker and that day's to-dos. Ends with the add buttons and the total goal.
 */
internal fun LazyListScope.tasksSection(state: CreateChallengeUiState, viewModel: CreateChallengeViewModel, number: Int) {
    val draft = state.draft
    val dayPlan = draft.scheduleMode == ScheduleMode.DAY_PLAN
    item(key = "tasks-header") {
        SectionHeader(
            number,
            when {
                draft.trackingOnly -> "Tasks of the project"
                dayPlan -> "Tasks"
                else -> "Tasks for every day"
            },
            subtitle = when {
                draft.trackingOnly -> "Just names; you pick them in the tracker."
                dayPlan -> "Repeating tasks plus different to-dos per day."
                else -> "Each task is ticked, counts an amount or tracks time."
            },
            modifier = Modifier.padding(top = 8.dp),
        )
    }
    if (dayPlan) {
        if (state.planDays == 0) {
            item(key = "tasks-no-window") {
                Text("Choose a valid time window first.", color = MaterialTheme.colorScheme.error)
            }
            return
        }
        item(key = "repeating") { RepeatingTasks(state, viewModel) }
        item(key = DAY_SELECTOR_KEY) { DaySelector(state, viewModel::selectDay) }
    }
    val key = state.taskKey
    val tasks = state.currentTasks
    itemsIndexed(tasks, key = { index, _ -> "task-$key-$index" }) { index, task ->
        TaskCard(
            key = key,
            index = index,
            count = tasks.size,
            task = task,
            viewModel = viewModel,
            hasCountedOptions = state.hasCountedOptions,
            repeating = !dayPlan && !draft.trackingOnly,
            plain = draft.trackingOnly,
            // A day's to-do can become a repeating task of the plan.
            move = if (dayPlan) TaskMove("Repeat it on several days") { viewModel.moveTask(index, toRepeating = true) } else null,
        )
    }
    item(key = "tasks-actions") { TaskActions(state, viewModel) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskActions(state: CreateChallengeUiState, viewModel: CreateChallengeViewModel) {
    val dayPlan = state.draft.scheduleMode == ScheduleMode.DAY_PLAN
    val key = state.taskKey
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AddTaskButton(if (dayPlan) "Add to-do for day ${state.selectedDay + 1}" else "Add task") { viewModel.addTask(key) }
            if (!state.draft.trackingOnly) {
                UseExistingTaskButton(state, { viewModel.countedChoices(CountedSources()) }) { viewModel.addExistingTasks(key, it) }
            }
            if (dayPlan && state.selectedDay > 0) {
                OutlinedButton(onClick = viewModel::copyPreviousDay) {
                    Icon(PhosphorIcons.Regular.Copy, contentDescription = null)
                    Text("Copy day ${state.selectedDay}", modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
        GoalSummary(state)
    }
}

/** E.g. 1,000 words × 100 days: the goal participants work towards. */
@Composable
private fun GoalSummary(state: CreateChallengeUiState) {
    val goals = state.draft.goals
    if (goals.isEmpty()) return
    goals.forEach { (unit, total) -> SummaryPill("Total goal: ${formatUnitAmount(total, unit)} in ${state.planDays} days") }
    Text(
        if (goals.keys.all { it == TIME_UNIT }) "Each day needs its own minutes; extra time only makes up other days with catch-up on."
        else "Participants log how much they did each day. Doing less one day can be made up later.",
        style = MaterialTheme.typography.bodySmall,
    )
}

/** The repeating tasks a day plan has on top of its per-day to-dos (every plan day or by rule). */
@Composable
private fun RepeatingTasks(state: CreateChallengeUiState, viewModel: CreateChallengeViewModel) {
    val tasks = state.repeatingTasks
    FormSection(
        number = null,
        title = "Repeating tasks",
        subtitle = "Optional: tasks that come back on several plan days, e.g. stretching 3× per week.",
        tone = SectionTone.ACCENT,
    ) {
        tasks.forEachIndexed { index, task ->
            TaskCard(
                key = null,
                index = index,
                count = tasks.size,
                task = task,
                viewModel = viewModel,
                hasCountedOptions = state.hasCountedOptions,
                repeating = true,
                move = TaskMove("Only on day ${state.selectedDay + 1}") { viewModel.moveTask(index, toRepeating = false) },
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AddTaskButton("Add repeating task") { viewModel.addTask(null) }
            UseExistingTaskButton(state, { viewModel.countedChoices(CountedSources()) }) { viewModel.addExistingTasks(null, it) }
        }
    }
}

@Composable
private fun DaySelector(state: CreateChallengeUiState, onSelect: (Int) -> Unit) {
    val fixedStart = (state.draft.timing as? Timing.Fixed)?.startDate
    FormSection(number = null, title = "To-dos of day ${state.selectedDay + 1}", subtitle = "Pick a day, then add its to-dos below. ✓ = has to-dos.", tone = SectionTone.LOW) {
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
}

@Composable
private fun AddTaskButton(label: String, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick) {
        Icon(PhosphorIcons.Regular.ListPlus, contentDescription = null)
        Text(label, modifier = Modifier.padding(start = 6.dp))
    }
}
