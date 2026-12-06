package tech.hookin.challengor.data.sync

import androidx.compose.runtime.Composable

// Sync on Android. Add providers and their connect buttons to the two lists below
// (e.g. OneDrive, Google Drive); the core needs no other change.

actual fun provideSyncProviders(): List<SyncProvider> = listOf(
    AndroidFolderProvider,
    // Add Android providers here.
)

@Composable
actual fun rememberSyncConnectors(): List<SyncConnector> = listOf(
    AndroidFolderConnector,
    // Add Android connectors here.
)

actual fun syncDeviceDefaults(): SyncDeviceDefaults = SyncDeviceDefaults(platform = "Android", name = "Android phone")
