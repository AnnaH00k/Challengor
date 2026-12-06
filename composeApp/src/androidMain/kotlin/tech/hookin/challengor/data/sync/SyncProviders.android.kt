package tech.hookin.challengor.data.sync

import androidx.compose.runtime.Composable
import tech.hookin.challengor.data.sync.cloud.CloudSync

// Sync on Android. Add providers and their connect buttons to the two lists below
// (e.g. OneDrive, Google Drive); the core needs no other change.

actual fun provideSyncProviders(): List<SyncProvider> = listOf(
    AndroidFolderProvider,
    // Add Android providers here.
    CloudSync.oneDrive,
    CloudSync.googleDrive,
)

@Composable
actual fun rememberSyncConnectors(): List<SyncConnector> = listOf(
    AndroidFolderConnector,
    // Add Android connectors here.
    CloudSync.oneDriveConnector,
    CloudSync.googleDriveConnector,
)

actual fun syncDeviceDefaults(): SyncDeviceDefaults = SyncDeviceDefaults(platform = "Android", name = "Android phone")
