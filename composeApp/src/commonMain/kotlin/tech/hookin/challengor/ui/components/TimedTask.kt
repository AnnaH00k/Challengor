package tech.hookin.challengor.ui.components

import tech.hookin.challengor.ui.utils.keepsFocusOnTap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretDown
import com.adamglin.phosphoricons.regular.CaretUp
import com.adamglin.phosphoricons.regular.CheckCircle
import com.adamglin.phosphoricons.regular.Play
import com.adamglin.phosphoricons.regular.Stop
import com.adamglin.phosphoricons.regular.Target
import com.adamglin.phosphoricons.regular.Trash
import com.adamglin.phosphoricons.regular.VideoCamera
import kotlinx.coroutines.delay
import tech.hookin.challengor.model.MILLIS_PER_MINUTE
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.ui.utils.formatClockTime
import tech.hookin.challengor.ui.utils.formatDuration
import tech.hookin.challengor.ui.utils.formatElapsed
import tech.hookin.challengor.ui.utils.plural

private const val MAX_MANUAL_MINUTE_DIGITS = 4
private const val MAX_MANUAL_HOUR_DIGITS = 2

/**
 * A task done in time segments, e.g. "Journal 10 min a day". Start and stop the timer as often
 * as you like; each run becomes an entry. Entries can be removed, and time can be added by hand.
 * [onFocus] opens focus mode and [onRecord] starts a work timelapse; each button only shows when set.
 */
@Composable
fun TimedTaskRow(
    title: String,
    targetMinutes: Int,
    entries: List<TimeEntry>,
    runningSince: Long?,
    enabled: Boolean,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onAddMinutes: (Int) -> Unit,
    onDeleteEntry: (String) -> Unit,
    now: () -> Long,
    modifier: Modifier = Modifier,
    onFocus: (() -> Unit)? = null,
    onRecord: (() -> Unit)? = null,
) {
    val colors = MaterialTheme.colorScheme
    // Ticks once a second while the timer runs.
    val currentTime by produceState(now(), runningSince) {
        while (runningSince != null) {
            value = now()
            delay(1000)
        }
    }
    val runningMillis = runningSince?.let { (currentTime - it).coerceAtLeast(0) } ?: 0L
    val loggedMillis = entries.sumOf { it.durationMillis }
    val totalMillis = loggedMillis + runningMillis
    val targetMillis = targetMinutes * MILLIS_PER_MINUTE
    var expanded by rememberSaveable { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title)
                Text(
                    "${formatDuration(totalMillis)} / ${formatDuration(targetMillis)}",
                    style = MaterialTheme.typography.labelSmall,
                )
            }
            if (totalMillis >= targetMillis) {
                Icon(PhosphorIcons.Regular.CheckCircle, contentDescription = "Daily target reached", tint = colors.primary)
            }
            if (onRecord != null && enabled) {
                IconButton(onClick = onRecord) { Icon(PhosphorIcons.Regular.VideoCamera, contentDescription = "Record a work timelapse") }
            }
            if (onFocus != null && enabled) {
                IconButton(onClick = onFocus) { Icon(PhosphorIcons.Regular.Target, contentDescription = "Focus mode") }
            }
            if (runningSince != null) {
                Text(formatElapsed(runningMillis), fontWeight = FontWeight.SemiBold, color = colors.primary)
                FilledIconButton(
                    onClick = onStop,
                    enabled = enabled,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.error, contentColor = colors.onError),
                ) { Icon(PhosphorIcons.Regular.Stop, contentDescription = "Stop timer") }
            } else {
                FilledIconButton(
                    onClick = onStart,
                    enabled = enabled,
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                ) { Icon(PhosphorIcons.Regular.Play, contentDescription = "Start timer") }
            }
        }
        LinearProgressIndicator(
            progress = { if (targetMillis == 0L) 0f else (totalMillis.toFloat() / targetMillis).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth(),
            color = colors.primary,
            trackColor = colors.outlineVariant,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
        if (entries.isNotEmpty() || enabled) {
            Row(
                modifier = Modifier.clickable { expanded = !expanded }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    if (entries.isEmpty()) "Add time by hand" else plural(entries.size, "entry", "entries"),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.primary,
                )
                Icon(
                    if (expanded) PhosphorIcons.Regular.CaretUp else PhosphorIcons.Regular.CaretDown,
                    contentDescription = if (expanded) "Hide entries" else "Show entries",
                    tint = colors.primary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        if (expanded) {
            entries.forEach { entry ->
                TimeEntryRow(entry, enabled = enabled, onDelete = { onDeleteEntry(entry.id) })
            }
            if (enabled) AddMinutesRow(onAddMinutes)
        }
    }
}

/** One segment: "07:10 · 5 min", with a delete button. */
@Composable
fun TimeEntryRow(entry: TimeEntry, enabled: Boolean, onDelete: () -> Unit, label: String? = null) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                buildString {
                    append(if (entry.manual) "Added by hand" else formatClockTime(entry.startedAt))
                    append(" · ")
                    append(formatDuration(entry.durationMillis))
                },
                style = MaterialTheme.typography.bodySmall,
            )
            if (label != null) Text(label, style = MaterialTheme.typography.labelSmall)
        }
        if (enabled) {
            IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                Icon(PhosphorIcons.Regular.Trash, contentDescription = "Delete entry", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun AddMinutesRow(onAdd: (Int) -> Unit) {
    val focusManager = LocalFocusManager.current
    var hours by remember { mutableStateOf("") }
    var minutes by remember { mutableStateOf("") }
    var hoursFocused by remember { mutableStateOf(false) }
    var minutesFocused by remember { mutableStateOf(false) }
    val total = (hours.toIntOrNull() ?: 0) * 60 + (minutes.toIntOrNull() ?: 0)
    fun commit() {
        if (total > 0) onAdd(total)
        hours = ""
        minutes = ""
        focusManager.clearFocus()
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = hours,
            onValueChange = { input -> if (input.all(Char::isDigit) && input.length <= MAX_MANUAL_HOUR_DIGITS) hours = input },
            singleLine = true,
            // While typing, the check takes the unit's place; the placeholder still says what goes in.
            placeholder = { Text(if (hoursFocused) "h" else "0") },
            suffix = if (hoursFocused) null else ({ Text("h", style = MaterialTheme.typography.labelSmall) }),
            trailingIcon = if (hoursFocused) ({ DoneKeyButton(::commit) }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit() }),
            modifier = Modifier.width(90.dp).keepsFocusOnTap().onFocusChanged { hoursFocused = it.isFocused },
        )
        OutlinedTextField(
            value = minutes,
            onValueChange = { input -> if (input.all(Char::isDigit) && input.length <= MAX_MANUAL_MINUTE_DIGITS) minutes = input },
            singleLine = true,
            placeholder = { Text(if (minutesFocused) "min" else "0") },
            suffix = if (minutesFocused) null else ({ Text("min", style = MaterialTheme.typography.labelSmall) }),
            trailingIcon = if (minutesFocused) ({ DoneKeyButton(::commit) }) else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { commit() }),
            modifier = Modifier.width(100.dp).keepsFocusOnTap().onFocusChanged { minutesFocused = it.isFocused },
        )
        TextButton(onClick = ::commit, enabled = total > 0) { Text("Add time") }
    }
}
