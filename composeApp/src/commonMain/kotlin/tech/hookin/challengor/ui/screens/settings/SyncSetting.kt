package tech.hookin.challengor.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ArrowsClockwise
import com.adamglin.phosphoricons.regular.FolderOpen
import com.adamglin.phosphoricons.regular.LinkBreak
import tech.hookin.challengor.data.sync.ConnectChoice
import tech.hookin.challengor.data.sync.SyncEngine
import tech.hookin.challengor.data.sync.rememberSyncConnectors
import tech.hookin.challengor.ui.LocalAppContainer

/**
 * Sync with the user's other devices through a folder or cloud storage: connect, choose text only or
 * text with photos and videos, see the status and the devices, sync now and disconnect.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SyncSetting() {
    val container = LocalAppContainer.current
    val viewModel = viewModel { SyncViewModel(container) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val deviceName by viewModel.deviceName.collectAsStateWithLifecycle()
    val connectors = rememberSyncConnectors().filter { it.isSupported && it.kind in container.sync.supportedKinds }
    // Each connector remembers its picker or login once, in a fixed order.
    val connects = connectors.map { it to it.rememberConnect(viewModel::onLinked) }
    var confirmDisconnect by remember { mutableStateOf(false) }

    state.pending?.let { pending ->
        FirstConnectDialog(
            deviceNames = pending.devices.map { it.name },
            onChoose = viewModel::choose,
        )
    }
    if (confirmDisconnect) {
        DisconnectDialog(
            onConfirm = { deleteOwnFile ->
                confirmDisconnect = false
                viewModel.disconnect(deleteOwnFile)
            },
            onDismiss = { confirmDisconnect = false },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Keep your data the same on all your devices, through a folder or cloud storage you choose.",
            style = MaterialTheme.typography.bodyMedium,
        )
        if (!state.connected) {
            if (connects.isEmpty()) {
                Text("Sync isn't available on this device yet.", style = MaterialTheme.typography.labelMedium)
            } else {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    connects.forEach { (connector, connect) ->
                        OutlinedButton(onClick = connect, enabled = !state.busy) {
                            Icon(PhosphorIcons.Regular.FolderOpen, contentDescription = null)
                            Text(connector.label, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        } else {
            state.connectedTo?.let { Text(it, style = MaterialTheme.typography.labelLarge) }
            Text(
                state.statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = viewModel::syncNow, enabled = !state.busy) {
                    Icon(PhosphorIcons.Regular.ArrowsClockwise, contentDescription = null)
                    Text("Sync now", modifier = Modifier.padding(start = 8.dp))
                }
                OutlinedButton(onClick = { confirmDisconnect = true }, enabled = !state.busy) {
                    Icon(PhosphorIcons.Regular.LinkBreak, contentDescription = null)
                    Text("Disconnect", modifier = Modifier.padding(start = 8.dp))
                }
            }
            ContentChoice(state.mediaEnabled, state.mediaComingSoon, viewModel::setMediaEnabled)
            DeviceNameField(deviceName, viewModel::setDeviceName)
            if (state.devices.isNotEmpty()) {
                Text("Devices", style = MaterialTheme.typography.labelLarge)
                state.devices.forEach { device ->
                    Column {
                        Text(device.name, style = MaterialTheme.typography.bodyMedium)
                        if (device.detail.isNotEmpty()) {
                            Text(
                                device.detail,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (device.tooNew) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
        state.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error) }
        Text(
            "Synced files contain all your data, including password hashes, in the folder or cloud you choose.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Renames this device for the other devices' lists; at most [SyncEngine.MAX_DEVICE_NAME_LENGTH] characters. */
@Composable
private fun DeviceNameField(current: String, onSave: (String) -> Unit) {
    var name by remember(current) { mutableStateOf(current) }
    val save = { onSave(name) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(SyncEngine.MAX_DEVICE_NAME_LENGTH) },
            label = { Text("This device's name") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = save, enabled = name.trim() != current) { Text("Save") }
    }
}

/** "Text only" or "Text + photos & videos". */
@Composable
private fun ContentChoice(mediaEnabled: Boolean, comingSoon: Boolean, onChange: (Boolean) -> Unit) {
    val mediaLabel = if (comingSoon) "Text + photos & videos (coming soon)" else "Text + photos & videos"
    Column(modifier = Modifier.selectableGroup()) {
        listOf(false to "Text only", true to mediaLabel).forEach { (media, label) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectable(selected = mediaEnabled == media, role = Role.RadioButton, onClick = { onChange(media) }),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = mediaEnabled == media, onClick = null)
                Text(label, modifier = Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Text(
            "Photos and videos use more space in your cloud. Work recordings sync between phones only.",
            modifier = Modifier.padding(start = 8.dp, top = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The folder already has other devices' data: merge it in, use it instead, or cancel. Never a silent replace. */
@Composable
private fun FirstConnectDialog(deviceNames: List<String>, onChoose: (ConnectChoice?) -> Unit) {
    AlertDialog(
        onDismissRequest = { onChoose(null) },
        title = { Text("This folder already has data") },
        text = {
            Text(
                "Data from ${deviceNames.joinToString(", ")} is in this folder.\n\n" +
                    "Merge keeps everything on this device and adds the folder's data.\n" +
                    "Use the folder's data replaces the data on this device with it.",
            )
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { onChoose(ConnectChoice.MERGE) }) { Text("Merge (recommended)") }
                TextButton(onClick = { onChoose(ConnectChoice.USE_FOLDER) }) {
                    Text("Use the folder's data", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = { onChoose(null) }) { Text("Cancel") }
            }
        },
    )
}

@Composable
private fun DisconnectDialog(onConfirm: (deleteOwnFile: Boolean) -> Unit, onDismiss: () -> Unit) {
    var deleteOwnFile by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Stop syncing?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Your data stays on this device. Other devices keep their data too.")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = deleteOwnFile, role = Role.Checkbox, onValueChange = { deleteOwnFile = it }),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = deleteOwnFile, onCheckedChange = null)
                    Text("Also delete this device's file", modifier = Modifier.padding(start = 8.dp))
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(deleteOwnFile) }) { Text("Disconnect") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
