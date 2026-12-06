package tech.hookin.challengor.data.sync

import androidx.compose.runtime.Composable
import tech.hookin.challengor.data.sync.cloud.CloudSync

// Sync on desktop. Add providers and their connect buttons to the two lists below
// (e.g. OneDrive, Google Drive); the core needs no other change.

actual fun provideSyncProviders(): List<SyncProvider> = listOf(
    DesktopFolderProvider,
    CloudSync.oneDrive,
    CloudSync.googleDrive,
)

@Composable
actual fun rememberSyncConnectors(): List<SyncConnector> = listOf(
    DesktopFolderConnector,
    CloudSync.oneDriveConnector,
    CloudSync.googleDriveConnector,
)

actual fun syncDeviceDefaults(): SyncDeviceDefaults = SyncDeviceDefaults(platform = "Desktop", name = "Desktop")
