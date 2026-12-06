package tech.hookin.challengor.data.sync

import androidx.compose.runtime.Composable
import kotlinx.serialization.Serializable

/** Where the sync files live. */
enum class SyncProviderKind { FOLDER, ONEDRIVE, GOOGLE_DRIVE }

/**
 * A connected sync root, stored in Settings. [token] is whatever the provider needs to open it again
 * (a path, a content URI, a bookmark, an IndexedDB key, an account id); only the provider reads it.
 * [label] is shown to the user, e.g. the folder name or the account's email.
 */
@Serializable
data class SyncLink(val kind: SyncProviderKind, val token: String, val label: String)

/**
 * One kind of sync storage on this platform. Platforms list theirs in [provideSyncProviders]; the
 * engine picks the one whose [kind] matches the stored [SyncLink].
 */
interface SyncProvider {
    val kind: SyncProviderKind

    /** `false` where it can't work, e.g. a browser without folder access. */
    val isSupported: Boolean

    /** Shown to the user, e.g. "Folder" or "OneDrive". */
    val displayName: String

    /** Opens the sync root of [link]. Throws a [SyncException] if it can't. */
    suspend fun open(link: SyncLink): SyncBackend

    /** How long the engine waits after a change before it uploads. */
    val pushDebounceMillis: Long get() = if (kind == SyncProviderKind.FOLDER) 3_000L else 15_000L

    /** How often the engine looks for changes of other devices while the app is open. */
    val pullIntervalMillis: Long get() = if (kind == SyncProviderKind.FOLDER) 30_000L else 60_000L

    /** Called on disconnect: drops what [link] keeps on this device, e.g. cloud login tokens. Must not throw. */
    suspend fun forget(link: SyncLink) {}
}

/**
 * Optional, for a [SyncProvider] whose access can only be given again from a user tap, e.g. the
 * browser's folder permission after a reload. The Sync setting calls it from the "Sync now" click.
 */
interface NeedsUserGesture {
    /** Asks for access to [link] again (may show a prompt). Returns whether access is granted now. */
    suspend fun requestAccess(link: SyncLink): Boolean

    /** `true`: ask only when the status is [SyncStatus.NeedsPermission] (e.g. a cloud login page), not on every tap. */
    val askOnlyWhenLost: Boolean get() = false
}

/**
 * The UI side of connecting a [SyncProvider]: a folder picker, an OAuth login. Platforms list theirs
 * in [rememberSyncConnectors]; the Sync setting shows one button per supported connector.
 */
interface SyncConnector {
    val kind: SyncProviderKind

    /** The button text, e.g. "Choose folder". */
    val label: String

    /** `false` hides the button, e.g. in a browser without folder access. */
    val isSupported: Boolean get() = true

    /**
     * Returns the function the button calls. It starts the picker or login and then calls [onLinked]
     * with the new link, or with `null` if the user cancelled or it failed.
     */
    @Composable
    fun rememberConnect(onLinked: (SyncLink?) -> Unit): () -> Unit
}

/** What this device is called in the sync folder until the user renames it. */
data class SyncDeviceDefaults(
    /** Short platform name, e.g. "Android", "iOS", "Web", "Desktop". */
    val platform: String,
    /** E.g. "Android phone", "iPhone", "Web (Chrome)", "Desktop". */
    val name: String,
)

/** The sync storages of this platform; empty where there is none yet. */
expect fun provideSyncProviders(): List<SyncProvider>

/** The connect buttons of this platform, matching [provideSyncProviders]; empty where there is none yet. */
@Composable
expect fun rememberSyncConnectors(): List<SyncConnector>

/** Default platform and device name for the sync folder. */
expect fun syncDeviceDefaults(): SyncDeviceDefaults
