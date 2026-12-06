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
import tech.hookin.challengor.data.sync.ProfileMergeOffer
import tech.hookin.challengor.data.sync.ProfileSide
import tech.hookin.challengor.ui.LocalAppContainer

/**
 * Asks "Is <name> you?" when another synced device uses a different profile than this one (see
 * `ProfileMergeRepository`). Shown over the whole app while someone is logged in; nothing merges without
 * the user's choice.
 */
@Composable
internal fun ProfileMergePrompt() {
    val repository = LocalAppContainer.current.profileMerge
    val offer by repository.offer.collectAsStateWithLifecycle(repository.currentOffer())
    val current = offer ?: return
    ProfileMergeDialog(
        offer = current,
        onMerge = { targetId -> repository.merge(current, targetId) },
        onKeepSeparate = { repository.keepSeparate(current.remote.id) },
        onNotNow = { repository.notNow(current.remote.id) },
    )
}

@Composable
private fun ProfileMergeDialog(
    offer: ProfileMergeOffer,
    onMerge: (targetId: String) -> Unit,
    onKeepSeparate: () -> Unit,
    onNotNow: () -> Unit,
) {
    var targetId by remember(offer) { mutableStateOf(offer.suggestedTargetId) }
    val stays = if (targetId == offer.remote.id) offer.remote else offer.local
    AlertDialog(
        onDismissRequest = onNotNow,
        title = { Text("Is ${offer.remote.name} you?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "${offer.remote.name} uses Challengor on ${offer.deviceName}. If that's you, " +
                        "both profiles can become one, with all the data of both.",
                )
                if (offer.askTarget) {
                    Text("Which profile should stay?", style = MaterialTheme.typography.labelLarge)
                    Column(modifier = Modifier.selectableGroup()) {
                        TargetOption(offer.local, "this device", targetId == offer.local.id) { targetId = offer.local.id }
                        TargetOption(offer.remote, offer.deviceName, targetId == offer.remote.id) { targetId = offer.remote.id }
                    }
                } else {
                    Text("You'll go on as ${stays.name}.")
                }
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { onMerge(targetId) }) { Text("Merge into one profile") }
                TextButton(onClick = onKeepSeparate) { Text("Keep separate") }
                TextButton(onClick = onNotNow) { Text("Not now") }
            }
        },
    )
}

@Composable
private fun TargetOption(side: ProfileSide, where: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(
            "${side.name} ($where) · ${side.items} " + if (side.items == 1) "item" else "items",
            modifier = Modifier.padding(start = 8.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}
