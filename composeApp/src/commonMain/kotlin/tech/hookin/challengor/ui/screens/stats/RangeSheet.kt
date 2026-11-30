package tech.hookin.challengor.ui.screens.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.RangePreset
import tech.hookin.challengor.ui.utils.fromEpochMillis
import tech.hookin.challengor.ui.utils.long
import tech.hookin.challengor.ui.utils.short
import tech.hookin.challengor.ui.utils.toEpochMillis

/** "Nov 3 – Nov 30, 2026", or just the day for a one-day range. */
internal fun rangeLabel(range: DateWindow): String = when {
    range.start == range.end -> range.start.long()
    range.start.year == range.end.year -> "${range.start.short()} – ${range.end.long()}"
    else -> "${range.start.long()} – ${range.end.long()}"
}

/** Picks the statistics' own range: a quick preset, or any start and end day in the calendar. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun RangeSheet(
    initial: DateWindow,
    onPreset: (RangePreset) -> Unit,
    onPick: (DateWindow) -> Unit,
    onDismiss: () -> Unit,
) {
    val pickerState = rememberDateRangePickerState(
        initialSelectedStartDateMillis = initial.start.toEpochMillis(),
        initialSelectedEndDateMillis = initial.end.toEpochMillis(),
        initialDisplayedMonthMillis = initial.end.toEpochMillis(),
    )
    val start = pickerState.selectedStartDateMillis?.let { LocalDate.fromEpochMillis(it) }
    // Picking only a start day means that one day.
    val end = pickerState.selectedEndDateMillis?.let { LocalDate.fromEpochMillis(it) } ?: start
    val pickerColors = DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surface)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Time range", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RangePreset.entries.forEach { preset ->
                    SuggestionChip(onClick = { onPreset(preset) }, label = { Text(preset.label) })
                }
            }
            DateRangePicker(
                state = pickerState,
                modifier = Modifier.fillMaxWidth().height(440.dp),
                title = null,
                showModeToggle = false,
                colors = pickerColors,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End),
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Button(
                    onClick = { if (start != null && end != null) onPick(DateWindow(start, maxOf(start, end))) },
                    enabled = start != null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ),
                ) {
                    Text("Apply")
                }
            }
        }
    }
}
