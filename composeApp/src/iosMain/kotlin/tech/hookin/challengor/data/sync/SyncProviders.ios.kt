package tech.hookin.challengor.data.sync

import androidx.compose.runtime.Composable
import platform.UIKit.UIDevice

// Sync on iOS. Add providers and their connect buttons to the two lists below
// (e.g. a bookmarked folder provider, OneDrive, Google Drive); the core needs no other change.

actual fun provideSyncProviders(): List<SyncProvider> = listOf(
    // Add iOS providers here.
)

@Composable
actual fun rememberSyncConnectors(): List<SyncConnector> = listOf(
    // Add iOS connectors here.
)

/** "iPhone" or "iPad". */
actual fun syncDeviceDefaults(): SyncDeviceDefaults =
    SyncDeviceDefaults(platform = "iOS", name = UIDevice.currentDevice.model.ifBlank { "iPhone" })
