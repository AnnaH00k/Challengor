package tech.hookin.challengor.ui.screens.today

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.ui.components.AmountTaskRow
import tech.hookin.challengor.ui.components.TaskCheckRow
import tech.hookin.challengor.ui.components.TimedTaskRow

/**
 * The tasks of one day: checkboxes for simple tasks, an amount field for measurable ones and
 * a timer for timed ones. Without [timer], timed tasks only show their logged time.
 */
@Composable
fun DayTaskList(
    tasks: List<DayTask>,
    editable: Boolean,
    onToggle: (taskId: String, done: Boolean) -> Unit,
    onLogAmount: (taskId: String, amount: Int) -> Unit,
    timer: TimerActions? = null,
) {
    val focus = LocalFocusLauncher.current
    tasks.forEach { dayTask ->
        val task = dayTask.task
        when {
            task.isMeasurable && task.timed -> TimedTaskRow(
                title = task.title,
                targetMinutes = task.target!!,
                entries = dayTask.entries,
                runningSince = dayTask.runningSince,
                enabled = editable && timer != null,
                onStart = { timer?.start(task.id) },
                onStop = { timer?.stop() },
                onAddMinutes = { timer?.addMinutes(task.id, it) },
                onDeleteEntry = { timer?.deleteEntry(it) },
                now = timer?.now ?: { 0L },
                onFocus = focus?.let { open -> timer?.let { { open(it.participationId, task.id, it.date) } } },
            )
            task.isMeasurable -> AmountTaskRow(
                title = task.title,
                amount = dayTask.amount,
                target = task.target!!,
                unit = task.unit.orEmpty(),
                enabled = editable,
                onLog = { onLogAmount(task.id, it) },
                catchUp = dayTask.catchUp,
            )
            else -> TaskCheckRow(
                title = task.title,
                checked = dayTask.done,
                enabled = editable,
                onCheckedChange = { onToggle(task.id, it) },
            )
        }
    }
}

/** Opens focus mode for a timed task; provided by the app's navigation, `null` where focus isn't offered. */
val LocalFocusLauncher = staticCompositionLocalOf<((participationId: String, taskId: String, date: LocalDate) -> Unit)?> { null }
