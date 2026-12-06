package tech.hookin.challengor.data.sync

import androidx.compose.runtime.Composable

// Sync on desktop. Add providers and their connect buttons to the two lists below
// (e.g. OneDrive, Google Drive); the core needs no other change.

actual fun provideSyncProviders(): List<SyncProvider> = listOf(
    DesktopFolderProvider,
)

@Composable
actual fun rememberSyncConnectors(): List<SyncConnector> = listOf(
    DesktopFolderConnector,
)

actual fun syncDeviceDefaults(): SyncDeviceDefaults = SyncDeviceDefaults(platform = "Desktop", name = "Desktop")
