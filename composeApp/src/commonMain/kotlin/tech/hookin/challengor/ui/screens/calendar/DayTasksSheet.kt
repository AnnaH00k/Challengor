@file:OptIn(ExperimentalMaterial3Api::class)

package tech.hookin.challengor.ui.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CalendarBlank
import com.adamglin.phosphoricons.regular.Play
import kotlinx.datetime.LocalDate

/** What a row of the day's task sheet can do. */
internal class DayTaskActions(
    val onToggle: (CalendarTask, Boolean) -> Unit,
    val onDetails: (CalendarTask) -> Unit,
    val onSchedule: (CalendarTask) -> Unit,
    /** Starts a timed task's timer and opens focus mode; `null` where focus isn't offered. */
    val onStartTimer: ((CalendarTask) -> Unit)?,
)

/**
 * The tasks due on [date], opened from the day's count badge: tick them off, plan them into the
 * calendar or start a timed one's timer.
 */
@Composable
internal fun DayTasksSheet(
    date: LocalDate,
    state: CalendarUiState,
    actions: DayTaskActions,
    onDismiss: () -> Unit,
) {
    val tasks = state.tasksOn(date)
    val count = state.taskCountOn(date)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(date.dayLabel(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                if (count.isEmpty) "No tasks on this day." else "${count.done} of ${count.total} tasks done",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (tasks.isNotEmpty() && tasks.none { it.editable }) {
                Text(
                    if (date > state.today) "Can be ticked off on the day." else "This day can't be changed anymore.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            tasks.forEach { task -> TaskItem(task, actions) }
        }
    }
}

/** A due task: checkbox, title with its challenge, "start timer" for timed ones and "plan in calendar". */
@Composable
private fun TaskItem(task: CalendarTask, actions: DayTaskActions) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(colors.background)
            .clickable { actions.onDetails(task) }
            .padding(start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = task.isComplete,
            onCheckedChange = if (task.checkable) ({ actions.onToggle(task, it) }) else null,
            enabled = task.checkable,
            colors = CheckboxDefaults.colors(
                checkedColor = colors.primary,
                uncheckedColor = colors.outline,
                checkmarkColor = colors.onPrimary,
                disabledCheckedColor = colors.primary.copy(alpha = 0.5f),
                disabledUncheckedColor = colors.outline.copy(alpha = 0.4f),
            ),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                task.title,
                style = MaterialTheme.typography.bodyMedium,
                textDecoration = if (task.isComplete) TextDecoration.LineThrough else null,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                task.challenge.title,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val startTimer = actions.onStartTimer
        if (startTimer != null && task.dayTask.task.timed && task.editable) {
            IconButton(onClick = { startTimer(task) }) {
                Icon(PhosphorIcons.Regular.Play, contentDescription = "Start timer for \"${task.title}\"")
            }
        }
        IconButton(onClick = { actions.onSchedule(task) }) {
            Icon(PhosphorIcons.Regular.CalendarBlank, contentDescription = "Plan \"${task.title}\" in the calendar")
        }
    }
}
