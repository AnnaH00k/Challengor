package tech.hookin.challengor.data.sync

import androidx.compose.runtime.Composable
import platform.UIKit.UIDevice
import tech.hookin.challengor.data.sync.cloud.CloudSync

// Sync on iOS. Add providers and their connect buttons to the two lists below
// (e.g. OneDrive, Google Drive); the core needs no other change.

actual fun provideSyncProviders(): List<SyncProvider> = listOf(
    IosFolderProvider,
    // Add iOS providers here.
    CloudSync.oneDrive,
    CloudSync.googleDrive,
)

@Composable
actual fun rememberSyncConnectors(): List<SyncConnector> = listOf(
    IosFolderConnector,
    // Add iOS connectors here.
    CloudSync.oneDriveConnector,
    CloudSync.googleDriveConnector,
)

/** "iPhone" or "iPad". */
actual fun syncDeviceDefaults(): SyncDeviceDefaults =
    SyncDeviceDefaults(platform = "iOS", name = UIDevice.currentDevice.model.ifBlank { "iPhone" })
