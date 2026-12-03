@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.ui.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import tech.hookin.challengor.ui.components.EntryBillableRow
import tech.hookin.challengor.ui.screens.stats.NO_CHALLENGE_TITLE
import tech.hookin.challengor.ui.theme.NoChallengeColor
import tech.hookin.challengor.ui.theme.SheetSystemBarsEffect
import tech.hookin.challengor.ui.theme.challengeColor
import tech.hookin.challengor.ui.utils.formatDuration
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * Tracked time that can't be edited: the running timer (with a Stop button, [onStop]) or an entry of a
 * day that is locked now.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun TrackedEntrySheet(
    block: TrackedBlock,
    nowMillis: Long,
    timeZone: TimeZone,
    onStop: (() -> Unit)?,
    onDismiss: () -> Unit,
    /** Deletes the entry; offered for locked days too. */
    onDelete: (() -> Unit)? = null,
    /** The entry's "Billable" switch, also on locked days; `null` hides it (its project isn't billed). */
    billable: Boolean? = null,
    onBillable: (Boolean) -> Unit = {},
) {
    val end = block.endMillis(nowMillis)
    val from = Instant.fromEpochMilliseconds(block.startMillis).toLocalDateTime(timeZone)
    val to = Instant.fromEpochMilliseconds(end).toLocalDateTime(timeZone)
    val color = block.colorIndex?.let { challengeColor(it) } ?: NoChallengeColor

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        SheetSystemBarsEffect()
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(block.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(12.dp).background(color, CircleShape))
                Text(block.challengeTitle ?: NO_CHALLENGE_TITLE, style = MaterialTheme.typography.bodyMedium)
            }
            Text(block.entry.date.dayLabel(), style = MaterialTheme.typography.bodyMedium)
            val endText = if (block.running) "now" else to.time.hhmm()
            val nextDay = if (!block.running && to.date != from.date) " (${to.date.dayLabel()})" else ""
            Text(
                "${from.time.hhmm()} – $endText$nextDay · ${formatDuration(end - block.startMillis)}",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
            )
            when {
                block.running -> Text("The timer is still running.", style = MaterialTheme.typography.labelMedium)
                block.entry.manual -> Text("Added by hand · this day can't be changed anymore.", style = MaterialTheme.typography.labelMedium)
                else -> Text("This day can't be changed anymore.", style = MaterialTheme.typography.labelMedium)
            }
            if (billable != null && !block.running) EntryBillableRow(billable, onBillable)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                    Spacer(Modifier.weight(1f))
                }
                TextButton(onClick = onDismiss) { Text("Close") }
                if (onStop != null) {
                    Button(
                        onClick = onStop,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    ) { Text("Stop timer") }
                }
            }
        }
    }
}
