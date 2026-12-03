package tech.hookin.challengor.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.utils.AppCurrency

/** The currency that earnings of billable time are shown in, one for the whole app. */
@Composable
internal fun CurrencySetting() {
    val preferences = LocalAppContainer.current.preferences
    val current = AppCurrency.of(preferences.currency.collectAsStateWithLifecycle().value)
    var picking by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Currency of hourly rates and earnings", style = MaterialTheme.typography.labelLarge)
        OutlinedButton(onClick = { picking = true }) { Text(current.label) }
    }

    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("Currency") },
            text = {
                Column(modifier = Modifier.selectableGroup()) {
                    AppCurrency.entries.forEach { currency ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = currency == current,
                                    role = Role.RadioButton,
                                    onClick = {
                                        preferences.setCurrency(currency.code)
                                        picking = false
                                    },
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = currency == current, onClick = null)
                            Text(currency.label, modifier = Modifier.weight(1f).padding(start = 8.dp))
                            Text(currency.format(123_450), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text("Close") } },
        )
    }
}
