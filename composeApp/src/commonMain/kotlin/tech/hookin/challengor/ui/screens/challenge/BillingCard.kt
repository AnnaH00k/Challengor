package tech.hookin.challengor.ui.screens.challenge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CalendarBlank
import com.adamglin.phosphoricons.regular.X
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.screens.calendar.DatePickDialog
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.utils.AppCurrency
import tech.hookin.challengor.ui.utils.long

/** The currency picked in Settings. */
@Composable
internal fun rememberCurrency(): AppCurrency =
    AppCurrency.of(LocalAppContainer.current.preferences.currency.collectAsStateWithLifecycle().value)

/**
 * Billing of the viewer's time on a challenge, Clockify-style: a "Billable" switch, the hourly rate and
 * its history. A raise is a new rate from a day on, so time before keeps the rate it had.
 */
@Composable
internal fun BillingCard(
    billing: ProjectBilling,
    today: LocalDate,
    onBillable: (Boolean) -> Unit,
    onSetRate: (centsPerHour: Long, from: LocalDate?, replaceAll: Boolean) -> Unit,
    onRemoveRate: (LocalDate?) -> Unit,
) {
    val currency = rememberCurrency()
    var editing by remember { mutableStateOf(false) }

    OnCard {
        Card(
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Billable", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (billing.billable) "Its time counts as billable. Single entries can be switched off."
                            else "Switch on to bill its time at an hourly rate.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = billing.billable, onCheckedChange = onBillable)
                }
                if (billing.billable) {
                    Text(
                        billing.currentCents?.let { "${currency.format(it)} / h" } ?: "No hourly rate yet",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    // The history only says something once there's more than one rate or one starts later.
                    if (billing.rates.size > 1 || billing.rates.any { it.from != null }) {
                        billing.rates.asReversed().forEach { rate ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${currency.format(rate.centsPerHour)} / h · " +
                                        (rate.from?.let { "from ${it.long()}" } ?: "since the start"),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { onRemoveRate(rate.from) }) {
                                    Icon(PhosphorIcons.Regular.X, contentDescription = "Remove this rate", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    OutlinedButton(onClick = { editing = true }) {
                        Text(if (billing.rates.isEmpty()) "Set hourly rate" else "Change rate")
                    }
                }
            }
        }
    }

    if (editing) {
        RateDialog(
            currency = currency,
            current = billing.currentCents ?: billing.rates.lastOrNull()?.centsPerHour,
            hasRates = billing.rates.isNotEmpty(),
            today = today,
            onSave = { cents, from, all ->
                onSetRate(cents, from, all)
                editing = false
            },
            onDismiss = { editing = false },
        )
    }
}

/** From when a new rate applies. */
private enum class RateStart(val label: String) {
    TODAY("From today on"),
    DATE("From a date on"),
    ALL("For all entries"),
}

@Composable
private fun RateDialog(
    currency: AppCurrency,
    current: Long?,
    hasRates: Boolean,
    today: LocalDate,
    onSave: (cents: Long, from: LocalDate?, replaceAll: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(current?.let(currency::toInput).orEmpty()) }
    // A first rate applies to all time; a change is usually a raise from today on.
    var start by remember { mutableStateOf(if (hasRates) RateStart.TODAY else RateStart.ALL) }
    var date by remember { mutableStateOf(today) }
    var pickingDate by remember { mutableStateOf(false) }
    val cents = AppCurrency.parseCents(text)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasRates) "Change hourly rate" else "Hourly rate") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(12) },
                    label = { Text("Rate") },
                    suffix = { Text("${currency.short} / h") },
                    singleLine = true,
                    isError = text.isNotBlank() && cents == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Column(modifier = Modifier.selectableGroup()) {
                    RateStart.entries.forEach { option ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(selected = start == option, role = Role.RadioButton, onClick = { start = option }),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = start == option, onClick = null)
                            Text(option.label, modifier = Modifier.padding(start = 8.dp, top = 6.dp, bottom = 6.dp))
                        }
                    }
                }
                if (start == RateStart.DATE) {
                    OutlinedButton(onClick = { pickingDate = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(PhosphorIcons.Regular.CalendarBlank, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("From ${date.long()}", modifier = Modifier.padding(start = 6.dp))
                    }
                }
                Text(
                    when (start) {
                        RateStart.ALL -> "All time of this project is billed at this rate, earlier rates are replaced."
                        else -> "Time before keeps the rate it had, so past earnings don't change."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = cents != null,
                onClick = {
                    val value = cents ?: return@TextButton
                    when (start) {
                        RateStart.TODAY -> onSave(value, today, false)
                        RateStart.DATE -> onSave(value, date, false)
                        RateStart.ALL -> onSave(value, null, true)
                    }
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (pickingDate) {
        DatePickDialog(initial = date, onPick = { date = it; pickingDate = false }, onDismiss = { pickingDate = false })
    }
}
