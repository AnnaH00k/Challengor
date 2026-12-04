package tech.hookin.challengor.ui.screens.create

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CalendarBlank
import com.adamglin.phosphoricons.regular.CalendarCheck
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.MAX_CHALLENGE_DAYS
import tech.hookin.challengor.domain.validate
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.ui.utils.fromEpochMillis
import tech.hookin.challengor.ui.utils.long
import tech.hookin.challengor.ui.utils.toEpochMillis

private val TimingKind.label: String
    get() = when (this) {
        TimingKind.RELATIVE -> "On join"
        TimingKind.FIXED -> "Fixed dates"
        TimingKind.ONGOING -> "No end"
    }

/** Step 3: when it runs, as a segmented choice with the fitting inputs and a one-line summary. */
@Composable
internal fun TimingSection(state: CreateChallengeUiState, viewModel: CreateChallengeViewModel, number: Int) {
    val draft = state.draft
    val dayPlan = draft.scheduleMode == ScheduleMode.DAY_PLAN
    FormSection(number, "When does it run?", tone = SectionTone.LOW) {
        if (draft.trackingOnly) {
            DateButton("Start", state.fixedStart, onPick = viewModel::setFixedStart)
        } else {
            SegmentedChoice(
                options = TimingKind.entries,
                selected = state.timingKind,
                label = { it.label },
                onSelect = viewModel::setTimingKind,
                // A day plan needs a known number of days.
                enabled = { it != TimingKind.ONGOING || !dayPlan },
            )
            Text(
                when (state.timingKind) {
                    TimingKind.RELATIVE -> "Everyone gets the same number of days from their own start."
                    TimingKind.FIXED -> "Everyone takes part in the same calendar window."
                    TimingKind.ONGOING -> "Runs from its start day on, as long as you like. For habits."
                } + if (dayPlan && state.timingKind != TimingKind.ONGOING) " A day plan always needs an end." else "",
                style = MaterialTheme.typography.bodySmall,
            )
            when (state.timingKind) {
                TimingKind.RELATIVE -> FormField(
                    value = state.durationText,
                    onValueChange = viewModel::setDuration,
                    label = "Number of days (1–$MAX_CHALLENGE_DAYS)",
                    keyboardType = KeyboardType.Number,
                )
                TimingKind.FIXED -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DateButton("Start", state.fixedStart, onPick = viewModel::setFixedStart, Modifier.weight(1f))
                    DateButton("End", state.fixedEnd, onPick = viewModel::setFixedEnd, Modifier.weight(1f))
                }
                TimingKind.ONGOING -> DateButton("Start", state.fixedStart, onPick = viewModel::setFixedStart)
            }
        }
        timingSummary(draft.timing, valid = draft.timing.validate() == null)?.let { SummaryPill(it) }
    }
}

/** A highlighted line that sums up a choice, e.g. the time window. */
@Composable
internal fun SummaryPill(text: String, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = colors.primaryContainer,
        contentColor = colors.onPrimaryContainer,
    ) {
        Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PhosphorIcons.Regular.CalendarCheck, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(text, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DateButton(
    label: String,
    date: LocalDate,
    onPick: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }, modifier = modifier.fillMaxWidth()) {
        Icon(PhosphorIcons.Regular.CalendarBlank, contentDescription = null)
        Text("$label: ${date.long()}", modifier = Modifier.padding(start = 6.dp))
    }
    if (!open) return

    val pickerState = rememberDatePickerState(initialSelectedDateMillis = date.toEpochMillis())
    DatePickerDialog(
        onDismissRequest = { open = false },
        confirmButton = {
            TextButton(onClick = {
                pickerState.selectedDateMillis?.let { onPick(LocalDate.fromEpochMillis(it)) }
                open = false
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text("Cancel") } },
        colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        DatePicker(state = pickerState, colors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface))
    }
}
