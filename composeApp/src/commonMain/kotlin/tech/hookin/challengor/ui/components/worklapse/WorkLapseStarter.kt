package tech.hookin.challengor.ui.components.worklapse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.model.CameraFacing
import tech.hookin.challengor.notifications.rememberNotificationPermission
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.worklapse.rememberCameraPermission

/** The timed task a work timelapse would be recorded for. */
data class WorkLapseTarget(val participationId: String, val taskId: String, val date: LocalDate)

/**
 * Starts work timelapses from a timed task: [offer] asks "Record a work timelapse?" when a timer
 * starts (unless the user said "Don't ask again"), [ask] always asks (the camera button).
 * Both do nothing while a recording runs or where recording isn't possible ([available]).
 */
@Stable
class WorkLapseStarter internal constructor(private val container: AppContainer, private val show: (WorkLapseTarget) -> Unit) {
    val available: Boolean get() = container.workLapses.isSupported && container.workLapseRecorder.isSupported

    private val recording: Boolean get() = container.workLapseCapture.state.value.active

    fun offer(target: WorkLapseTarget) {
        if (available && !recording && container.preferences.askToRecordWorkLapse.value) show(target)
    }

    fun ask(target: WorkLapseTarget) {
        if (available && !recording) show(target)
    }
}

@Composable
fun rememberWorkLapseStarter(): WorkLapseStarter {
    val container = LocalAppContainer.current
    var asking by remember { mutableStateOf<WorkLapseTarget?>(null) }
    val camera = rememberCameraPermission()
    val notifications = rememberNotificationPermission()

    asking?.let { target ->
        StartWorkLapseDialog(
            askAgain = container.preferences.askToRecordWorkLapse.collectAsStateWithLifecycle().value,
            onAskAgainChange = container.preferences::setAskToRecordWorkLapse,
            onStart = { facing ->
                asking = null
                camera.request { granted ->
                    if (!granted) return@request
                    val record = container.workLapses.create(target.participationId, target.taskId, target.date, facing)
                        ?: return@request
                    container.workLapseRecorder.start(record.id, facing)
                    // The ongoing notification has the Pause and Stop buttons; ask once if notifications are off.
                    if (notifications.supported && !notifications.granted) notifications.request { }
                }
            },
            onDismiss = { asking = null },
        )
    }
    return remember(container) { WorkLapseStarter(container) { asking = it } }
}

@Composable
private fun StartWorkLapseDialog(
    askAgain: Boolean,
    onAskAgainChange: (Boolean) -> Unit,
    onStart: (CameraFacing) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record a work timelapse?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "The camera films you while you work, until you tap Stop, and turns it into a 10–30 second video.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(onClick = { onStart(CameraFacing.FRONT) }, modifier = Modifier.weight(1f)) { Text("Front") }
                    OutlinedButton(onClick = { onStart(CameraFacing.BACK) }, modifier = Modifier.weight(1f)) { Text("Back") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Don't ask again", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Switch(checked = !askAgain, onCheckedChange = { onAskAgainChange(!it) })
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now") } },
    )
}
