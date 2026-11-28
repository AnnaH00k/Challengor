package tech.hookin.challengor.ui.components.notifications

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Bell
import com.adamglin.phosphoricons.regular.Plus
import tech.hookin.challengor.model.ReminderSettings
import tech.hookin.challengor.notifications.NotificationSettings
import tech.hookin.challengor.notifications.rememberNotificationPermission
import tech.hookin.challengor.ui.LocalAppContainer

/** "08:05" for 8 * 60 + 5. */
fun formatMinuteOfDay(minute: Int): String {
    val h = (minute / 60).toString().padStart(2, '0')
    val m = (minute % 60).toString().padStart(2, '0')
    return "$h:$m"
}

private val WEEKDAY_LETTERS = listOf("M", "T", "W", "T", "F", "S", "S")

/** Settings section: the good-morning overview, the end-of-day countdown, and whether notifications are allowed. */
@Composable
fun NotificationSettingsSection(modifier: Modifier = Modifier) {
    val preferences = LocalAppContainer.current.preferences
    val settings by preferences.notifications.collectAsStateWithLifecycle()
    val permission = rememberNotificationPermission()
    if (!permission.supported) return
    val update = { value: NotificationSettings -> preferences.setNotifications(value) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!permission.granted) NotificationPermissionHint()
        SwitchRow(
            title = "Good-morning overview",
            subtitle = "Your tasks of the day, to tick off right from the notification.",
            checked = settings.morningEnabled,
            onCheckedChange = { on ->
                if (on) permission.request()
                update(settings.copy(morningEnabled = on))
            },
        )
        if (settings.morningEnabled) {
            TimeChip(settings.morningMinute, label = "At") { update(settings.copy(morningMinute = it)) }
        }
        SwitchRow(
            title = "End-of-day countdown",
            subtitle = "Counts down to midnight while tasks are still open.",
            checked = settings.countdownEnabled,
            onCheckedChange = { on ->
                if (on) permission.request()
                update(settings.copy(countdownEnabled = on))
            },
        )
        if (settings.countdownEnabled) {
            var clamped by remember { mutableStateOf(false) }
            TimeChip(settings.countdownMinute, label = "From") { picked ->
                val next = settings.copy(countdownMinute = picked).normalized()
                clamped = next.countdownMinute != picked
                update(next)
            }
            Text(
                if (clamped) {
                    "The countdown can start between ${formatMinuteOfDay(NotificationSettings.EARLIEST_COUNTDOWN_MINUTE)} " +
                        "and ${formatMinuteOfDay(NotificationSettings.LATEST_COUNTDOWN_MINUTE)}."
                } else {
                    "Counts down to midnight from ${formatMinuteOfDay(settings.countdownMinute)}."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            )
        }
    }
}

/** Explains that notifications are off, with a button to allow them. Nothing where they're allowed. */
@Composable
fun NotificationPermissionHint(modifier: Modifier = Modifier, onDismiss: (() -> Unit)? = null) {
    val permission = rememberNotificationPermission()
    if (!permission.supported || permission.granted) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Notifications are off, so reminders and the countdown can't reach you.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { permission.request() }) {
                Icon(PhosphorIcons.Regular.Bell, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("Allow notifications", modifier = Modifier.padding(start = 8.dp))
            }
            if (onDismiss != null) TextButton(onClick = onDismiss) { Text("Not now") }
        }
    }
}

/** A challenge's own reminders: on/off, up to four times a day, and on which weekdays. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChallengeRemindersSetting(
    reminders: ReminderSettings,
    onChange: (ReminderSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    val permission = rememberNotificationPermission()
    if (!permission.supported) return
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SwitchRow(
            title = "Remind me",
            subtitle = "Only on days with tasks still open.",
            checked = reminders.enabled,
            onCheckedChange = { on ->
                if (on) permission.request()
                onChange(reminders.copy(enabled = on))
            },
        )
        if (!reminders.enabled) return@Column
        if (!permission.granted) NotificationPermissionHint()
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            reminders.minutesOfDay.forEachIndexed { index, minute ->
                var editing by remember { mutableStateOf(false) }
                InputChip(
                    selected = false,
                    onClick = { editing = true },
                    label = { Text(formatMinuteOfDay(minute)) },
                )
                if (editing) {
                    TimePickerDialog(
                        initialMinute = minute,
                        onPick = { picked ->
                            editing = false
                            onChange(reminders.copy(minutesOfDay = reminders.minutesOfDay.toMutableList().also { it[index] = picked }))
                        },
                        onRemove = if (reminders.minutesOfDay.size > 1) {
                            {
                                editing = false
                                onChange(reminders.copy(minutesOfDay = reminders.minutesOfDay.filterIndexed { i, _ -> i != index }))
                            }
                        } else {
                            null
                        },
                        onDismiss = { editing = false },
                    )
                }
            }
            if (reminders.minutesOfDay.size < ReminderSettings.MAX_REMINDERS_PER_DAY) {
                var adding by remember { mutableStateOf(false) }
                AssistChip(
                    onClick = { adding = true },
                    label = { Text("Add time") },
                    leadingIcon = { Icon(PhosphorIcons.Regular.Plus, contentDescription = null, modifier = Modifier.size(16.dp)) },
                )
                if (adding) {
                    TimePickerDialog(
                        initialMinute = ReminderSettings.DEFAULT_REMINDER_MINUTE,
                        onPick = { picked ->
                            adding = false
                            onChange(reminders.copy(minutesOfDay = reminders.minutesOfDay + picked))
                        },
                        onDismiss = { adding = false },
                    )
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (1..7).forEach { day ->
                val selected = day in reminders.weekdays
                FilterChip(
                    selected = selected,
                    onClick = {
                        val days = if (selected) reminders.weekdays - day else reminders.weekdays + day
                        // At least one day, or the reminder would never come.
                        if (days.isNotEmpty()) onChange(reminders.copy(weekdays = days))
                    },
                    label = { Text(WEEKDAY_LETTERS[day - 1]) },
                )
            }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

/** A chip showing a time of day; tapping it opens a time picker. */
@Composable
fun TimeChip(minute: Int, label: String, onChange: (Int) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        AssistChip(onClick = { editing = true }, label = { Text(formatMinuteOfDay(minute)) })
    }
    if (editing) {
        TimePickerDialog(
            initialMinute = minute,
            onPick = {
                editing = false
                onChange(it)
            },
            onDismiss = { editing = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimePickerDialog(
    initialMinute: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    val state = rememberTimePickerState(initialHour = initialMinute / 60, initialMinute = initialMinute % 60, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        text = { TimePicker(state = state) },
        confirmButton = { TextButton(onClick = { onPick(state.hour * 60 + state.minute) }) { Text("Set") } },
        dismissButton = {
            Row {
                if (onRemove != null) TextButton(onClick = onRemove) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
