package tech.hookin.challengor.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.navigation.DemoLaunch

/** Id of the newest "What's new" pop-up. Change it when a new feature gets its own pop-up. */
internal const val WHATS_NEW_SYNC = "sync-2026-12"

/**
 * Tells existing users once about sync. Not shown when:
 * - the user already closed it on this device,
 * - this is the first start (the intro runs then; it shows on the next start instead),
 * - sync can't be used on this device, or it is already connected,
 * - a screenshot demo is running.
 */
@Composable
internal fun WhatsNewPrompt(onOpenSync: () -> Unit) {
    val container = LocalAppContainer.current
    val seen by container.preferences.whatsNewSeen.collectAsStateWithLifecycle()
    val link by container.sync.link.collectAsStateWithLifecycle()
    // Read once per launch, so a brand-new user isn't greeted with "New" right after the intro.
    val introDoneBefore = remember { container.preferences.tutorialSeen.value }
    val show = seen != WHATS_NEW_SYNC && introDoneBefore && link == null &&
        container.sync.supportedKinds.isNotEmpty() && DemoLaunch.route == null
    if (!show) return

    val close = { container.preferences.markWhatsNewSeen(WHATS_NEW_SYNC) }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("New: sync your devices") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Your challenges, tasks, times and diary can now stay the same on your phone, " +
                        "computer and the web.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "No new account needed. Sync uses a folder or cloud storage you already have, " +
                        "for example a OneDrive, Google Drive or Dropbox folder.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "You choose: text only, or text with photos and videos.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Text(
                    "You can turn it on or off any time in Settings → Sync.",
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { close(); onOpenSync() }) { Text("Set up sync") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Not now") } },
    )
}
