package tech.hookin.challengor.ui.screens.today

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.ui.components.label
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.ui.components.AmountTaskRow
import tech.hookin.challengor.ui.components.TaskCheckRow
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.components.TimedTaskRow
import tech.hookin.challengor.ui.components.worklapse.WorkLapseTarget
import tech.hookin.challengor.ui.components.worklapse.rememberWorkLapseStarter

/**
 * The tasks of one day: checkboxes for simple tasks, an amount field for measurable ones and
 * a timer for timed ones. Without [timer], timed tasks only show their logged time.
 * Starting a timer offers a work timelapse where the device can record one.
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
    val workLapse = rememberWorkLapseStarter()
    val recording by LocalAppContainer.current.workLapseCapture.state.collectAsStateWithLifecycle()
    tasks.forEach { dayTask ->
        val task = dayTask.task
        when {
            task.isMeasurable && task.timed -> TimedTaskRow(
                title = task.title,
                targetMinutes = task.target ?: 0,
                entries = dayTask.entries,
                runningSince = dayTask.runningSince,
                enabled = editable && timer != null,
                onStart = {
                    timer?.let {
                        it.start(task.id)
                        workLapse.offer(WorkLapseTarget(it.participationId, task.id, it.date))
                    }
                },
                onStop = { timer?.stop() },
                onAddMinutes = { timer?.addMinutes(task.id, it) },
                onDeleteEntry = { timer?.deleteEntry(it) },
                now = timer?.now ?: { 0L },
                onFocus = focus?.let { open -> timer?.let { { open(it.participationId, task.id, it.date) } } },
                onRecord = timer?.takeIf { workLapse.available && !recording.active }
                    ?.let { { workLapse.ask(WorkLapseTarget(it.participationId, task.id, it.date)) } },
            )
            task.isMeasurable -> AmountTaskRow(
                title = task.title,
                amount = dayTask.amount,
                target = task.target ?: 0,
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
        // Times-per-week or -month tasks show how far this period got, e.g. "2/3 this week".
        dayTask.period?.let { period ->
            Text(
                text = period.label(),
                style = MaterialTheme.typography.labelSmall,
                color = if (period.isReached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 48.dp),
            )
        }
    }
}

/** Opens focus mode for a timed task; provided by the app's navigation, `null` where focus isn't offered. */
val LocalFocusLauncher = staticCompositionLocalOf<((participationId: String, taskId: String, date: LocalDate) -> Unit)?> { null }
