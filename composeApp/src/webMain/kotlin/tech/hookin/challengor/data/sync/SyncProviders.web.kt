package tech.hookin.challengor.data.sync

import androidx.compose.runtime.Composable
import kotlinx.browser.window
import tech.hookin.challengor.data.sync.cloud.CloudSync

// Sync in the browser. Add providers and their connect buttons to the two lists below
// (e.g. OneDrive, Google Drive); the core needs no other change.

actual fun provideSyncProviders(): List<SyncProvider> = listOf(
    WebFolderProvider,
    // Add web providers here.
    CloudSync.oneDrive,
    CloudSync.googleDrive,
)

@Composable
actual fun rememberSyncConnectors(): List<SyncConnector> = listOf(
    WebFolderConnector,
    // Add web connectors here.
    CloudSync.oneDriveConnector,
    CloudSync.googleDriveConnector,
)

/** "Web (Chrome)", "Web (Edge)" and so on, from the browser's user agent. */
actual fun syncDeviceDefaults(): SyncDeviceDefaults =
    SyncDeviceDefaults(platform = "Web", name = "Web (${browserName(window.navigator.userAgent)})")

internal fun browserName(userAgent: String): String = when {
    "Edg/" in userAgent -> "Edge"
    "OPR/" in userAgent -> "Opera"
    "Firefox/" in userAgent -> "Firefox"
    "Chrome/" in userAgent || "CriOS/" in userAgent -> "Chrome"
    "Safari/" in userAgent -> "Safari"
    else -> "Browser"
}
