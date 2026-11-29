package tech.hookin.challengor.ui.screens.focus

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.DotsThree
import com.adamglin.phosphoricons.regular.Pause
import com.adamglin.phosphoricons.regular.Play
import com.adamglin.phosphoricons.regular.X
import kotlinx.coroutines.delay
import tech.hookin.challengor.focus.FocusController
import tech.hookin.challengor.focus.rememberFocusController
import tech.hookin.challengor.ui.components.focus.SplitFlapColors
import tech.hookin.challengor.ui.components.focus.SplitFlapDisplay
import tech.hookin.challengor.ui.components.worklapse.rememberWorkLapseStarter
import tech.hookin.challengor.ui.utils.formatDuration

// Black and white only: white for what matters, one grey for the rest.
private val Board = Color.Black
private val Ink = Color.White
private val Dim = Ink.copy(alpha = 0.55f)
private val Hairline = Ink.copy(alpha = 0.15f)
private val Raised = Color(0xFF111111)

private val FlapColors = SplitFlapColors(card = Raised, text = Ink, hinge = Color.Black)

/** Material colours for what this screen draws through Material defaults (e.g. the timelapse offer dialog). */
private val MonochromeScheme = darkColorScheme(
    primary = Ink,
    onPrimary = Board,
    primaryContainer = Ink,
    onPrimaryContainer = Board,
    inversePrimary = Board,
    secondary = Ink,
    onSecondary = Board,
    secondaryContainer = Raised,
    onSecondaryContainer = Ink,
    tertiary = Ink,
    onTertiary = Board,
    tertiaryContainer = Raised,
    onTertiaryContainer = Ink,
    background = Board,
    onBackground = Ink,
    surface = Board,
    onSurface = Ink,
    surfaceVariant = Raised,
    onSurfaceVariant = Dim,
    surfaceTint = Board,
    surfaceContainerLowest = Board,
    surfaceContainerLow = Board,
    surfaceContainer = Raised,
    surfaceContainerHigh = Raised,
    surfaceContainerHighest = Raised,
    outline = Ink,
    outlineVariant = Hairline,
)

/** Vertical room the clock leaves for the corner icons, task title, status, progress and controls. */
private val ChromeHeight = 272.dp

/** Diameter of the round Pause/Play and Finish buttons. */
private val ControlSize = 56.dp

/** The clock's width and largest card width on a screen area of [width] × [height]. */
internal data class FocusClockBounds(val width: Dp, val maxCardWidth: Dp)

/** The clock spans ~90% of the width; in landscape the height decides, so everything fits. */
internal fun focusClockBounds(width: Dp, height: Dp) = FocusClockBounds(
    width = width * 0.9f,
    maxCardWidth = ((height - ChromeHeight) / 1.45f).coerceIn(24.dp, 240.dp),
)

/**
 * A distraction-free timer for one timed task: a split-flap clock counting down to the daily
 * target (then counting the time beyond it), with the device kept awake and, where possible,
 * notifications silenced and the screen pinned. The timer starts when the screen opens and
 * keeps running in the background like any task timer; leaving only ends the focus.
 * Black and white only, with the clock as large as the screen allows.
 */
@Composable
fun FocusScreen(viewModel: FocusViewModel, onExit: () -> Unit) {
    // Everything shown from here, the timelapse offer dialog included, is black and white.
    MaterialTheme(colorScheme = MonochromeScheme, typography = MaterialTheme.typography, shapes = MaterialTheme.shapes) {
        FocusContent(viewModel, onExit)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FocusContent(viewModel: FocusViewModel, onExit: () -> Unit) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val silence by viewModel.preferences.silence.collectAsStateWithLifecycle()
    val pin by viewModel.preferences.pin.collectAsStateWithLifecycle()
    val controller = rememberFocusController()
    val running = state.runningSince != null
    val workLapse = rememberWorkLapseStarter()
    var showMore by remember { mutableStateOf(false) }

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
                TextButton(onClick = onExit) { Text("Back", color = Ink) }
            }
            return@Box
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            val (clockWidth, maxCardWidth) = focusClockBounds(maxWidth, maxHeight)
            Column(
                // Scrolls only as a fallback (e.g. a huge font scale); normally everything fits.
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight)
                    .padding(vertical = 44.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    state.taskTitle,
                    color = Dim,
                    fontSize = 14.sp,
                    letterSpacing = 0.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(clockWidth),
                )
                Spacer(Modifier.height(16.dp))

                val remaining = state.remainingMillis(now)
                val over = remaining < 0
                // Counting down, round up: the full target shows as 00:30:00, not 00:29:59.
                SplitFlapDisplay(
                    clockText(if (over) -remaining else remaining + 999),
                    Modifier.width(clockWidth),
                    colors = FlapColors,
                    maxCardWidth = maxCardWidth,
                )
                Spacer(Modifier.height(20.dp))
                Text(
                    when {
                        over -> "beyond your ${formatDuration(state.targetMillis)} for today"
                        running -> "left of ${formatDuration(state.targetMillis)}"
                        else -> "paused · ${formatDuration(state.doneMillis(now))} done"
                    },
                    color = if (over) Ink else Dim,
                    fontStyle = if (over) FontStyle.Italic else FontStyle.Normal,
                    fontSize = 14.sp,
                )
                Spacer(Modifier.height(12.dp))
                LinearProgressIndicator(
                    progress = { if (state.targetMillis == 0L) 1f else (state.doneMillis(now).toFloat() / state.targetMillis).coerceIn(0f, 1f) },
                    modifier = Modifier.width(clockWidth).height(2.dp),
                    color = Ink,
                    trackColor = Hairline,
                    strokeCap = StrokeCap.Butt,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
                if (state.editable) {
                    Spacer(Modifier.height(28.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                        RoundButton(
                            onClick = { if (running) viewModel.pause() else viewModel.start() },
                            icon = if (running) PhosphorIcons.Regular.Pause else PhosphorIcons.Regular.Play,
                            description = if (running) "Take a break" else "Continue",
                        )
                        RoundButton(
                            onClick = { viewModel.pause(); onExit() },
                            icon = PhosphorIcons.Regular.Check,
                            description = "Finish",
                        )
                    }
                }
            }
        }
        Row(Modifier.align(Alignment.TopEnd).padding(4.dp)) {
            IconButton(onClick = { showMore = true }) {
                Icon(PhosphorIcons.Regular.DotsThree, contentDescription = "More", tint = Dim, modifier = Modifier.size(22.dp))
            }
            IconButton(onClick = onExit) {
                Icon(PhosphorIcons.Regular.X, contentDescription = "Leave focus", tint = Dim, modifier = Modifier.size(20.dp))
            }
        }
    }

    if (showMore && state.found) {
        ModalBottomSheet(
            onDismissRequest = { showMore = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = Board,
            contentColor = Ink,
            tonalElevation = 0.dp,
            dragHandle = { BottomSheetDefaults.DragHandle(color = Dim) },
        ) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Column {
                    Text(
                        state.challengeTitle.uppercase(),
                        color = Dim,
                        fontSize = 12.sp,
                        letterSpacing = 2.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(state.taskTitle, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                }
                FocusOptions(controller, silence, pin, viewModel)
            }
        }
    }
}

/** A white outlined circle with an icon and no fill or label: the only kind of control on this screen. */
@Composable
private fun RoundButton(onClick: () -> Unit, icon: ImageVector, description: String) {
    OutlinedIconButton(
        onClick = onClick,
        modifier = Modifier.size(ControlSize),
        shape = CircleShape,
        border = BorderStroke(1.dp, Ink),
        colors = IconButtonDefaults.outlinedIconButtonColors(containerColor = Color.Transparent, contentColor = Ink),
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(24.dp))
    }
}

/** The switches for what focus does besides the clock, or a hint where the user has to do it. */
@Composable
private fun FocusOptions(controller: FocusController, silence: Boolean, pin: Boolean, viewModel: FocusViewModel) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
        controller.manualHint?.let { Text(it, color = Dim, fontSize = 13.sp) }
    }
}

@Composable
private fun OptionRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, color = Ink, fontSize = 15.sp)
            Text(subtitle, color = Dim, fontSize = 12.sp)
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Board,
                checkedTrackColor = Ink,
                checkedBorderColor = Ink,
                checkedIconColor = Ink,
                uncheckedThumbColor = Dim,
                uncheckedTrackColor = Board,
                uncheckedBorderColor = Dim,
                uncheckedIconColor = Board,
            ),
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
