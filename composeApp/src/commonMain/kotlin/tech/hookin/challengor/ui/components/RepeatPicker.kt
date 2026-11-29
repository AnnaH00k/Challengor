package tech.hookin.challengor.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DayOfWeek
import tech.hookin.challengor.domain.MAX_EVERY_N_DAYS
import tech.hookin.challengor.domain.MAX_TIMES_PER_MONTH
import tech.hookin.challengor.domain.MAX_TIMES_PER_WEEK
import tech.hookin.challengor.domain.PeriodProgress
import tech.hookin.challengor.domain.RecurrencePeriod
import tech.hookin.challengor.domain.RecurrenceDraft
import tech.hookin.challengor.domain.RepeatKind
import tech.hookin.challengor.domain.shortName
import tech.hookin.challengor.ui.utils.keepsFocusOnTap

private val RepeatKind.label: String
    get() = when (this) {
        RepeatKind.DAILY -> "Every day"
        RepeatKind.WEEKDAYS -> "On weekdays"
        RepeatKind.TIMES_PER_WEEK -> "N× per week"
        RepeatKind.TIMES_PER_MONTH -> "N× per month"
        RepeatKind.EVERY_N_DAYS -> "Every N days"
    }

/**
 * "Repeats" picker for a repeating task: every day, on chosen weekdays, N times per week or month,
 * or every N days. Used when creating a challenge and for the everyday tasks on Today.
 * [kinds] limits the choices, e.g. for calendar events.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RepeatPicker(
    draft: RecurrenceDraft,
    onChange: (RecurrenceDraft) -> Unit,
    modifier: Modifier = Modifier,
    kinds: List<RepeatKind> = RepeatKind.entries,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Repeats", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            kinds.forEach { kind ->
                FilterChip(
                    selected = draft.kind == kind,
                    onClick = {
                        // Switching keeps what was typed; times per week can't stay above 7.
                        val count = if (kind == RepeatKind.TIMES_PER_WEEK && (draft.countValue ?: 0) > MAX_TIMES_PER_WEEK) "" else draft.count
                        onChange(draft.copy(kind = kind, count = count))
                    },
                    label = { Text(kind.label) },
                    colors = chipColors(),
                )
            }
        }
        when (draft.kind) {
            RepeatKind.DAILY -> Unit
            RepeatKind.WEEKDAYS -> FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DayOfWeek.entries.forEach { day ->
                    val selected = day in draft.days
                    FilterChip(
                        selected = selected,
                        onClick = { onChange(draft.copy(days = if (selected) draft.days - day else draft.days + day)) },
                        label = { Text(day.shortName) },
                        colors = chipColors(),
                    )
                }
            }
            RepeatKind.TIMES_PER_WEEK -> CountField(draft, onChange, "Times per week", "× per week", MAX_TIMES_PER_WEEK)
            RepeatKind.TIMES_PER_MONTH -> CountField(draft, onChange, "Times per month", "× per month", MAX_TIMES_PER_MONTH)
            RepeatKind.EVERY_N_DAYS -> CountField(draft, onChange, "Every", "days", MAX_EVERY_N_DAYS)
        }
    }
}

@Composable
private fun CountField(
    draft: RecurrenceDraft,
    onChange: (RecurrenceDraft) -> Unit,
    label: String,
    suffix: String,
    max: Int,
) {
    OutlinedTextField(
        value = draft.count,
        onValueChange = { text ->
            if (text.all(Char::isDigit) && text.length <= max.toString().length) onChange(draft.copy(count = text))
        },
        label = { Text(label) },
        placeholder = { Text("1–$max") },
        singleLine = true,
        suffix = { Text(suffix) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.width(200.dp).keepsFocusOnTap(),
    )
}

/** "2/3 this week" or "5/8 this month". */
fun PeriodProgress.label(): String {
    val span = when (period) {
        RecurrencePeriod.WEEK -> "this week"
        RecurrencePeriod.MONTH -> "this month"
    }
    return "$done/$target $span"
}
