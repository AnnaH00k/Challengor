package tech.hookin.challengor.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * The "Billable" switch of a single time entry, saved right away like a colour. Entries of a billed
 * project are billable by default; switching one off keeps it out of the earnings.
 */
@Composable
fun EntryBillableRow(initial: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    // Kept here, as the sheet showing it may hold an older copy of the entry.
    var billable by remember { mutableStateOf(initial) }
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Billable", style = MaterialTheme.typography.bodyLarge)
            Text(
                if (billable) "Counts in the earnings of its project." else "Not billed, its time still counts.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Switch(
            checked = billable,
            onCheckedChange = {
                billable = it
                onChange(it)
            },
        )
    }
}
