package tech.hookin.challengor.ui.screens.focus

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Pause
import com.adamglin.phosphoricons.regular.Play
import com.adamglin.phosphoricons.regular.X
import kotlinx.coroutines.delay
import tech.hookin.challengor.focus.FocusController
import tech.hookin.challengor.focus.rememberFocusController
import tech.hookin.challengor.ui.components.focus.SplitFlapDisplay
import tech.hookin.challengor.ui.components.worklapse.rememberWorkLapseStarter
import tech.hookin.challengor.ui.utils.formatDuration

private val Board = Color(0xFF0E0E0E)
private val Ink = Color(0xFFF2F0E6)
private val Dim = Ink.copy(alpha = 0.6f)
private val Accent = Color(0xFFF5B83D)

/**
 * A distraction-free timer for one timed task: a split-flap clock counting down to the daily
 * target (then counting the time beyond it), with the device kept awake and, where possible,
 * notifications silenced and the screen pinned. The timer starts when the screen opens and
 * keeps running in the background like any task timer; leaving only ends the focus.
 */
@Composable
fun FocusScreen(viewModel: FocusViewModel, onExit: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val silence by viewModel.preferences.silence.collectAsStateWithLifecycle()
    val pin by viewModel.preferences.pin.collectAsStateWithLifecycle()
    val controller = rememberFocusController()
    val running = state.runningSince != null
    val workLapse = rememberWorkLapseStarter()

    // Opening focus starts the timer once; after that, pausing is the user's choice.
    // A timer started here also offers a work timelapse, like the Play button does.
    LaunchedEffect(state.found) {
        if (state.found && state.editable && !running) {
            viewModel.start()
            workLapse.offer(viewModel.workLapseTarget)
        }
    }

    // The device side follows the timer: focused while it runs, back to normal during a break.
    val currentState by rememberUpdatedState(state)
    LaunchedEffect(controller, running, silence, pin) {
        if (running) {
            controller.enter(currentState.taskTitle, currentState.runningSince ?: viewModel.now(), silence, pin)
        } else {
            controller.exit()
        }
    }
    DisposableEffect(controller) { onDispose { controller.exit() } }

    val now by produceState(viewModel.now(), running) {
        value = viewModel.now()
        while (running) {
            delay(TICK_MILLIS)
            value = viewModel.now()
        }
    }

    Box(Modifier.fillMaxSize().background(Board).safeDrawingPadding()) {
        if (!state.found) {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("This task can't be focused on right now.", color = Ink, textAlign = TextAlign.Center)
                TextButton(onClick = onExit) { Text("Back", color = Accent) }
            }
            return@Box
        }
        Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    state.challengeTitle.uppercase(),
                    color = Dim,
                    fontSize = 12.sp,
                    letterSpacing = 2.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onExit) { Icon(PhosphorIcons.Regular.X, contentDescription = "Leave focus", tint = Ink) }
            }
            Spacer(Modifier.height(24.dp))
            Text(state.taskTitle, color = Ink, fontSize = 26.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(40.dp))

            val remaining = state.remainingMillis(now)
            val over = remaining < 0
            // Counting down, round up: the full target shows as 00:30:00, not 00:29:59.
            SplitFlapDisplay(clockText(if (over) -remaining else remaining + 999), Modifier.fillMaxWidth().widthIn(max = 640.dp))
            Spacer(Modifier.height(16.dp))
            Text(
                when {
                    over -> "beyond your ${formatDuration(state.targetMillis)} for today"
                    running -> "left of ${formatDuration(state.targetMillis)}"
                    else -> "paused · ${formatDuration(state.doneMillis(now))} done"
                },
                color = if (over) Accent else Dim,
                fontSize = 15.sp,
            )
            Spacer(Modifier.height(20.dp))
            LinearProgressIndicator(
                progress = { if (state.targetMillis == 0L) 1f else (state.doneMillis(now).toFloat() / state.targetMillis).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().widthIn(max = 640.dp).height(6.dp),
                color = Accent,
                trackColor = Ink.copy(alpha = 0.12f),
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
                drawStopIndicator = {},
            )
            Spacer(Modifier.height(36.dp))

            if (state.editable) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = { if (running) viewModel.pause() else viewModel.start() },
                        colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Board),
                    ) {
                        Icon(if (running) PhosphorIcons.Regular.Pause else PhosphorIcons.Regular.Play, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(if (running) "Take a break" else "Continue", modifier = Modifier.padding(start = 8.dp))
                    }
                    OutlinedButton(onClick = { viewModel.pause(); onExit() }) {
                        Text("Finish", color = Ink)
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
            FocusOptions(controller, silence, pin, viewModel)
        }
    }
}

/** The switches for what focus does besides the clock, or a hint where the user has to do it. */
@Composable
private fun FocusOptions(controller: FocusController, silence: Boolean, pin: Boolean, viewModel: FocusViewModel) {
    Column(Modifier.fillMaxWidth().widthIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (controller.canSilence || controller.silenceNeedsAccess) {
            OptionRow(
                title = "Silence notifications",
                subtitle = if (controller.canSilence) "Do Not Disturb while the timer runs; alarms still ring." else "Needs your permission once.",
                checked = silence && controller.canSilence,
                onChange = { on ->
                    if (on && !controller.canSilence) controller.requestSilenceAccess()
                    viewModel.preferences.setSilence(on)
                },
            )
        }
        if (controller.canPin) {
            OptionRow(
                title = "Pin the screen",
                subtitle = "Other apps stay closed until you unpin.",
                checked = pin,
                onChange = viewModel.preferences::setPin,
            )
        }
        controller.manualHint?.let { Text(it, color = Dim, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun OptionRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Ink, fontSize = 15.sp)
            Text(subtitle, color = Dim, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(checkedTrackColor = Accent, checkedThumbColor = Board),
        )
    }
}

/** "00:24:07"; always hours, minutes and seconds, so the cards don't jump. */
internal fun clockText(millis: Long): String {
    val seconds = (millis / 1000).coerceAtMost(99 * 3600 + 59 * 60 + 59)
    fun two(n: Long) = n.toString().padStart(2, '0')
    return "${two(seconds / 3600)}:${two(seconds % 3600 / 60)}:${two(seconds % 60)}"
}

private const val TICK_MILLIS = 250L
