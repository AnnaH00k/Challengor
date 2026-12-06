package tech.hookin.challengor.data.sync

import com.russhwolf.settings.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.kotlincrypto.hash.sha2.SHA256
import tech.hookin.challengor.data.AppClock
import tech.hookin.challengor.data.AppJson
import tech.hookin.challengor.data.AppPreferences
import tech.hookin.challengor.data.AuthRepository
import tech.hookin.challengor.data.ImportLimits
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.LocalStore
import tech.hookin.challengor.data.cleanText
import tech.hookin.challengor.data.sanitizeBackupState
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.newId
import kotlin.concurrent.Volatile

/** What the sync is doing, for the status line. */
sealed interface SyncStatus {
    /** No sync folder connected. */
    data object Off : SyncStatus

    /** Up to date as of [lastSyncedAt]; `null` = not synced since the app started. */
    data class Idle(val lastSyncedAt: Long?) : SyncStatus

    /** [detail] is set by extensions, e.g. "Uploading photos 3/40". */
    data class Syncing(val detail: String? = null) : SyncStatus

    /** Access needs a tap again (e.g. the browser's folder permission); "Sync now" asks for it. */
    data object NeedsPermission : SyncStatus

    data object Offline : SyncStatus

    data class Error(val message: String) : SyncStatus

    /** [deviceName] runs a newer app version; its data is skipped until this app is updated. */
    data class DeviceTooNew(val deviceName: String) : SyncStatus
}

/** A device in the sync folder. */
data class SyncDeviceInfo(
    val deviceId: String,
    val name: String,
    val platform: String,
    /** When it last wrote its file; 0 = not yet (this device before its first upload). */
    val writtenAt: Long,
    val isThisDevice: Boolean = false,
    /** Runs a newer app version, so its data is skipped. */
    val tooNew: Boolean = false,
    /** The profile in use on that device ([LocalState.currentUserId] of its file); `null` = unknown or none. */
    val userId: String? = null,
)

/** The answer to "this folder already has data" on first connect. */
enum class ConnectChoice {
    /** Keep this device's data and add the folder's (recommended). */
    MERGE,

    /** Replace this device's data with the folder's; only the sample challenges stay. */
    USE_FOLDER,
}

/** What [SyncEngine.inspect] found in a folder before connecting. */
sealed interface FirstConnect {
    /** No other device's data yet: connecting just uploads this device's. */
    data object Empty : FirstConnect

    /** Other devices' data is there; the user picks a [ConnectChoice]. */
    data class HasData(val devices: List<SyncDeviceInfo>) : FirstConnect

    data class Failed(val message: String) : FirstConnect
}

/**
 * Runs after every successful sync, with the open backend; e.g. media sync uploads and downloads
 * photo files here. Registered in the [SyncEngine] constructor.
 */
interface SyncExtension {
    /** `true` for the media sync, so the "Text + photos & videos" option isn't shown as coming soon. */
    val handlesMedia: Boolean get() = false

    /** Throw a [SyncException] to report a problem; the engine shows it and tries again later. */
    suspend fun afterSync(context: SyncContext)
}

/** What a [SyncExtension] gets to work with. */
class SyncContext(
    val backend: SyncBackend,
    val link: SyncLink,
    val deviceId: String,
    /** The user chose "Text + photos & videos". */
    val mediaEnabled: Boolean,
    val store: LocalStore,
    val clock: AppClock,
    /**
     * The newest file of every other device in the folder was read and merged in this sync (none was
     * broken, too new or unreadable), so [store] knows every record any device has synced.
     */
    val allDevicesRead: Boolean = false,
    /** Shows progress in the status line, e.g. "Uploading photos 3/40"; `null` clears it. */
    val reportProgress: (String?) -> Unit,
)

/**
 * Keeps this device's data in sync with other devices through a shared folder (see [SyncSnapshot]).
 * Each device writes only its own file and merges everyone else's ([mergeStates]), so no write can
 * overwrite another device's. Local data always stays the truth: errors only show in [status].
 *
 * Push: changes are uploaded a few seconds after they happen, only if the file content changed.
 * Pull: on start, on [onAppResumed], on [syncNow] and every [SyncProvider.pullIntervalMillis].
 * One [Mutex] runs one sync at a time.
 */
class SyncEngine(
    private val store: LocalStore,
    private val settings: Settings,
    private val preferences: AppPreferences,
    private val clock: AppClock,
    private val providers: List<SyncProvider>,
    private val extensions: List<SyncExtension> = emptyList(),
    defaults: () -> SyncDeviceDefaults = ::syncDeviceDefaults,
    private val roleFor: (email: String) -> Role = AuthRepository::roleFor,
) {
    private val mutex = Mutex()

    private val _link = MutableStateFlow(readLink())

    /** The connected sync root, `null` = sync is off. */
    val link: StateFlow<SyncLink?> = _link.asStateFlow()

    private val _status = MutableStateFlow<SyncStatus>(if (_link.value == null) SyncStatus.Off else SyncStatus.Idle(null))
    val status: StateFlow<SyncStatus> = _status.asStateFlow()

    private val _devices = MutableStateFlow<List<SyncDeviceInfo>>(emptyList())

    /** This device and the others in the folder, as of the last sync. */
    val devices: StateFlow<List<SyncDeviceInfo>> = _devices.asStateFlow()

    private val _mediaEnabled = MutableStateFlow(settings.getBoolean(KEY_MEDIA, false))

    /** "Text + photos & videos" instead of "Text only". Stored here; used by the media extension. */
    val mediaEnabled: StateFlow<Boolean> = _mediaEnabled.asStateFlow()

    /** Whether an extension syncs photos and videos; without one the media option is "coming soon". */
    val hasMediaSync: Boolean = extensions.any { it.handlesMedia }

    /** The kinds this platform can connect to. */
    val supportedKinds: Set<SyncProviderKind> = providers.filter { it.isSupported }.mapTo(LinkedHashSet()) { it.kind }

    /** This device's id in the sync folder; made once and kept in Settings, never in the synced data. */
    val deviceId: String by lazy {
        settings.getStringOrNull(KEY_DEVICE_ID) ?: newId().also { settings.putString(KEY_DEVICE_ID, it) }
    }

    /** Read on first use, so building the engine never touches platform APIs. */
    private val deviceDefaults: SyncDeviceDefaults by lazy(defaults)

    private val _deviceName by lazy { MutableStateFlow(settings.getStringOrNull(KEY_DEVICE_NAME) ?: deviceDefaults.name) }

    /** How this device is shown to the others, e.g. "Desktop". */
    val deviceName: StateFlow<String> get() = _deviceName

    private var scope: CoroutineScope? = null
    private var loop: Job? = null
    private val wake = Channel<Unit>(Channel.CONFLATED)

    // Session state, cleared when the link changes. Only touched while holding the mutex.
    private var backend: SyncBackend? = null
    private var backendLink: SyncLink? = null
    private var markerChecked = false
    private val seenVersions = HashMap<String, String>()
    private val remotes = HashMap<String, RemoteDevice>()
    private val tooNew = HashMap<String, SyncDeviceInfo>()
    /** Devices whose newest file couldn't be used. */
    private val broken = HashSet<String>()
    /** Set by [pull]: every other device's newest data is in [remotes]. */
    private var allDevicesRead = false
    @Volatile
    private var pushedState: LocalState? = null
    private var pushedName: String? = null
    private var ownWrittenAt = 0L
    private var lastSyncedAt: Long? = null
    private var failures = 0
    @Volatile
    private var mergeAll = false

    /** Starts syncing in [scope] for the app's lifetime, if a folder is connected. Call once. */
    fun start(scope: CoroutineScope) {
        this.scope = scope
        restartLoop(syncFirst = true)
    }

    /** The app came to the front: look for changes of other devices now. */
    fun onAppResumed() {
        if (_link.value != null) wake.trySend(Unit)
    }

    /**
     * Call from a user tap, before [syncNow]: providers that need one ([NeedsUserGesture]) ask for
     * access again here. Does nothing for the others.
     */
    suspend fun requestAccess() {
        val link = _link.value ?: return
        val provider = providerFor(link) as? NeedsUserGesture ?: return
        // E.g. a cloud login page: only when access is really gone, not on every tap.
        if (provider.askOnlyWhenLost && _status.value !is SyncStatus.NeedsPermission) return
        try {
            // The next sync opens the backend again with the new access.
            if (provider.requestAccess(link)) mutex.withLock { backend = null }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The sync that follows reports what is still wrong.
        }
    }

    /** Runs one sync (pull, merge, push, extensions) now and returns the resulting status. */
    suspend fun syncNow(): SyncStatus = mutex.withLock { syncLocked() }

    fun setMediaEnabled(enabled: Boolean) {
        settings.putBoolean(KEY_MEDIA, enabled)
        _mediaEnabled.value = enabled
        onAppResumed()
    }

    /**
     * Renames this device for the others: trimmed, at most [MAX_DEVICE_NAME_LENGTH] characters; blank
     * names fall back to the platform default.
     */
    fun setDeviceName(name: String) {
        val cleaned = cleanText(name.trim(), MAX_DEVICE_NAME_LENGTH).trim()
        if (cleaned.isEmpty()) settings.remove(KEY_DEVICE_NAME) else settings.putString(KEY_DEVICE_NAME, cleaned)
        _deviceName.value = cleaned.ifEmpty { deviceDefaults.name }
        onAppResumed()
    }

    /**
     * Merges all other devices' data in again at the next sync, even if their files didn't change; e.g.
     * after a restored backup replaced this device's data ("Restore and sync").
     */
    fun mergeAgain() {
        mergeAll = true
        onAppResumed()
    }

    /** Looks into [link]'s folder before connecting, so the user can choose how to start. Changes nothing. */
    suspend fun inspect(link: SyncLink): FirstConnect = try {
        val backend = openBackend(link)
        val others = backend.list(SyncPaths.DEVICES).filter { it.isSnapshot() && it.deviceId() != deviceId }
        if (others.isEmpty()) {
            FirstConnect.Empty
        } else {
            FirstConnect.HasData(
                others.map { entry ->
                    val header = backend.read(SyncPaths.device(entry.deviceId()))?.let(::readHeader)
                    SyncDeviceInfo(
                        deviceId = entry.deviceId(),
                        name = header?.deviceName?.ifBlank { null } ?: "Unknown device",
                        platform = header?.platform.orEmpty(),
                        writtenAt = header?.writtenAt ?: 0L,
                        tooNew = header != null && header.isTooNew(),
                    )
                },
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        FirstConnect.Failed(e.message ?: "The folder can't be read")
    }

    /**
     * Connects [link] and syncs right away. [ConnectChoice.MERGE] keeps this device's data and adds the
     * folder's; [ConnectChoice.USE_FOLDER] replaces it with the folder's (see [stateFromRemotes]). If the
     * folder can't be read for [ConnectChoice.USE_FOLDER], nothing is connected or changed.
     */
    suspend fun connect(link: SyncLink, choice: ConnectChoice): SyncStatus {
        loop?.cancel()
        val status = mutex.withLock {
            resetSession()
            settings.putString(KEY_LINK, AppJson.encodeToString(link))
            settings.remove(KEY_LAST_HASH)
            _link.value = link
            if (choice == ConnectChoice.USE_FOLDER) {
                val failed = runSync {
                    pull(openSession(link), merge = false)
                    val newestFirst = remotes.values.sortedByDescending { it.info.writtenAt }.map { it.state }
                    if (newestFirst.isNotEmpty()) store.update { stateFromRemotes(it, newestFirst) }
                }
                if (failed != null) {
                    // Not connected after all: a later sync must never merge what the user wanted replaced.
                    settings.remove(KEY_LINK)
                    resetSession()
                    _link.value = null
                    _status.value = SyncStatus.Off
                    return@withLock failed
                }
            }
            syncLocked()
        }
        restartLoop(syncFirst = false)
        return status
    }

    /** Stops syncing. Local data stays. [deleteOwnFile] also removes this device's file from the folder. */
    suspend fun disconnect(deleteOwnFile: Boolean) {
        loop?.cancel()
        loop = null
        mutex.withLock {
            val link = _link.value
            if (deleteOwnFile && link != null) {
                try {
                    openSession(link).delete(SyncPaths.device(deviceId))
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Best effort: the folder may be gone already.
                }
            }
            // E.g. deletes the cloud login tokens.
            if (link != null) providerFor(link)?.forget(link)
            settings.remove(KEY_LINK)
            settings.remove(KEY_LAST_HASH)
            resetSession()
            _link.value = null
            _devices.value = emptyList()
            _status.value = SyncStatus.Off
        }
    }

    @OptIn(FlowPreview::class)
    private fun restartLoop(syncFirst: Boolean) {
        loop?.cancel()
        val scope = scope ?: return
        val link = _link.value ?: return
        val provider = providerFor(link)
        if (provider == null) {
            _status.value = SyncStatus.Error("${link.kind.label} sync isn't available on this device")
            return
        }
        loop = scope.launch {
            launch {
                // Only a hint read without the lock: a missed or extra wake-up just syncs at the next tick.
                store.state.debounce(provider.pushDebounceMillis).collect { if (it !== pushedState) wake.trySend(Unit) }
            }
            if (syncFirst) wake.trySend(Unit)
            while (isActive) {
                // Waits for a change, a resume or the next tick; longer after errors, up to 10 minutes.
                val wait = (provider.pullIntervalMillis shl failures.coerceAtMost(4)).coerceAtMost(MAX_WAIT_MILLIS)
                withTimeoutOrNull(wait) { wake.receive() }
                syncNow()
            }
        }
    }

    private suspend fun syncLocked(): SyncStatus {
        val link = _link.value ?: return SyncStatus.Off.also { _status.value = it }
        _status.value = SyncStatus.Syncing()
        val failed = runSync {
            val backend = openSession(link)
            val ownFileThere = pull(backend, merge = true)
            push(backend, ownFileThere)
            if (extensions.isNotEmpty()) {
                val context = SyncContext(backend, link, deviceId, _mediaEnabled.value, store, clock, allDevicesRead) { detail ->
                    _status.value = SyncStatus.Syncing(detail)
                }
                extensions.forEach { it.afterSync(context) }
            }
        }
        val status = failed ?: run {
            failures = 0
            lastSyncedAt = clock.nowMillis()
            tooNew.values.firstOrNull()?.let { SyncStatus.DeviceTooNew(it.name) } ?: SyncStatus.Idle(lastSyncedAt)
        }
        _status.value = status
        return status
    }

    /** Runs [block]; returns `null` on success, else the status that describes the failure. */
    private suspend fun runSync(block: suspend () -> Unit): SyncStatus? = try {
        block()
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: SyncException) {
        failures++
        // A lost permission, login or folder needs a fresh open next time.
        if (e !is SyncException.Offline && e !is SyncException.Other) backend = null
        when (e) {
            is SyncException.Offline -> SyncStatus.Offline
            is SyncException.NoPermission, is SyncException.AuthExpired -> SyncStatus.NeedsPermission
            else -> SyncStatus.Error(e.message ?: "Sync failed")
        }
    } catch (e: Exception) {
        failures++
        SyncStatus.Error(e.message ?: "Sync failed")
    }

    /** The backend of [link], opened once per session; checks the folder's "sync.json" marker. */
    private suspend fun openSession(link: SyncLink): SyncBackend {
        val open = backend?.takeIf { backendLink == link } ?: openBackend(link).also {
            backend = it
            backendLink = link
        }
        if (!markerChecked) {
            val marker = open.read(SyncMarker.PATH)?.let { bytes ->
                runCatching { AppJson.decodeFromString<SyncMarker>(bytes.decodeToString()) }.getOrNull()
            }
            when {
                marker == null -> open.write(SyncMarker.PATH, AppJson.encodeToString(SyncMarker()).encodeToByteArray())
                marker.format != SyncMarker.FORMAT -> throw SyncException.Other("This folder holds other files, not Challengor sync data")
                marker.version > SyncMarker.VERSION -> throw SyncException.Other("This folder was set up by a newer app version")
            }
            markerChecked = true
        }
        return open
    }

    private suspend fun openBackend(link: SyncLink): SyncBackend {
        val provider = providerFor(link) ?: throw SyncException.Other("${link.kind.label} sync isn't available on this device")
        return provider.open(link)
    }

    private fun providerFor(link: SyncLink): SyncProvider? = providers.find { it.kind == link.kind && it.isSupported }

    /**
     * Reads the other devices' files that changed since the last time and, with [merge], merges them
     * into the store in one update (none if nothing changed). Returns whether this device's own file is there.
     */
    private suspend fun pull(backend: SyncBackend, merge: Boolean): Boolean {
        val entries = backend.list(SyncPaths.DEVICES).filter { it.isSnapshot() }
        val names = entries.mapTo(HashSet()) { it.name }
        seenVersions.keys.retainAll(names)
        remotes.keys.retainAll { it + SyncPaths.SNAPSHOT_SUFFIX in names }
        tooNew.keys.retainAll { it + SyncPaths.SNAPSHOT_SUFFIX in names }
        broken.retainAll { it + SyncPaths.SNAPSHOT_SUFFIX in names }
        var changed = false
        for (entry in entries) {
            val id = entry.deviceId()
            // The own file is only ever written, never merged back in.
            if (id == deviceId || seenVersions[entry.name] == entry.version) continue
            val bytes = backend.read(SyncPaths.device(id)) ?: continue
            seenVersions[entry.name] = entry.version
            when (val read = readSnapshot(id, bytes)) {
                is SnapshotRead.Usable -> {
                    remotes[id] = read.device
                    tooNew.remove(id)
                    broken.remove(id)
                    changed = true
                }
                is SnapshotRead.TooNew -> {
                    remotes.remove(id)
                    tooNew[id] = read.info
                }
                // A broken file is skipped; that device's last good data stays in use.
                SnapshotRead.Broken -> broken += id
            }
        }
        if (merge && mergeAll) {
            mergeAll = false
            changed = true
        }
        allDevicesRead = tooNew.isEmpty() && broken.isEmpty() &&
            entries.all { it.deviceId() == deviceId || it.deviceId() in remotes }
        if (merge && changed) {
            val states = remotes.values.sortedBy { it.info.deviceId }.map { it.state }
            val base = store.current
            val merged = mergeStates(base, states)
            if (merged !== base) store.update { current -> if (current === base) merged else mergeStates(current, states) }
        }
        publishDevices()
        return deviceId + SyncPaths.SNAPSHOT_SUFFIX in names
    }

    /** Uploads this device's file if its content changed since the last upload (or the file is gone). */
    private suspend fun push(backend: SyncBackend, ownFileThere: Boolean) {
        val state = store.current
        val name = _deviceName.value
        if (ownFileThere && state === pushedState && name == pushedName) return
        val snapshot = SyncSnapshot(
            deviceId = deviceId,
            deviceName = name,
            platform = deviceDefaults.platform,
            writtenAt = 0L,
            state = state.withoutDeviceLocalFields(),
            theme = preferences.theme.value.name,
            customTheme = preferences.customTheme.value,
        )
        val hash = sha256(AppJson.encodeToString(snapshot))
        if (!ownFileThere || hash != settings.getStringOrNull(KEY_LAST_HASH)) {
            val now = clock.nowMillis()
            backend.write(SyncPaths.device(deviceId), AppJson.encodeToString(snapshot.copy(writtenAt = now)).encodeToByteArray())
            settings.putString(KEY_LAST_HASH, hash)
            ownWrittenAt = now
        }
        pushedState = state
        pushedName = name
        publishDevices()
    }

    private fun publishDevices() {
        val own = SyncDeviceInfo(deviceId, _deviceName.value, deviceDefaults.platform, ownWrittenAt, isThisDevice = true)
        val others = (remotes.values.map { it.info } + tooNew.values).sortedByDescending { it.writtenAt }
        _devices.value = listOf(own) + others
    }

    private fun readSnapshot(id: String, bytes: ByteArray): SnapshotRead {
        if (bytes.size > ImportLimits.MAX_FILE_BYTES) return SnapshotRead.Broken
        val text = bytes.decodeToString()
        val header = readHeader(bytes) ?: return SnapshotRead.Broken
        if (header.format != SyncSnapshot.FORMAT || header.deviceId == deviceId) return SnapshotRead.Broken
        val info = SyncDeviceInfo(id, header.deviceName.ifBlank { "Unknown device" }, header.platform, header.writtenAt)
        if (header.isTooNew()) return SnapshotRead.TooNew(info.copy(tooNew = true))
        val snapshot = runCatching { AppJson.decodeFromString<SyncSnapshot>(text) }.getOrNull() ?: return SnapshotRead.Broken
        // Checked and upgraded like a backup import, so a bad file can't break this device's data.
        val sanitized = sanitizeBackupState(snapshot.state, roleFor, mutableListOf()) ?: return SnapshotRead.Broken
        val state = LocalStore.migrate(sanitized.state, clock.today(), clock.nowMillis())
        // snapshot.theme and snapshot.customTheme are deliberately not used: each device keeps its own look,
        // and only the state is merged. Applying them needs an explicit user choice (not built yet).
        return SnapshotRead.Usable(RemoteDevice(info.copy(userId = state.currentUserId), state))
    }

    private fun readHeader(bytes: ByteArray): SyncSnapshotHeader? =
        runCatching { AppJson.decodeFromString<SyncSnapshotHeader>(bytes.decodeToString()) }.getOrNull()

    private fun SyncSnapshotHeader.isTooNew() = version > SyncSnapshot.VERSION || schemaVersion > LocalState.SCHEMA_VERSION

    private fun resetSession() {
        backend = null
        backendLink = null
        markerChecked = false
        seenVersions.clear()
        remotes.clear()
        tooNew.clear()
        broken.clear()
        allDevicesRead = false
        pushedState = null
        pushedName = null
        ownWrittenAt = 0L
        lastSyncedAt = null
        failures = 0
        mergeAll = false
    }

    private fun readLink(): SyncLink? =
        settings.getStringOrNull(KEY_LINK)?.let { runCatching { AppJson.decodeFromString<SyncLink>(it) }.getOrNull() }

    private class RemoteDevice(val info: SyncDeviceInfo, val state: LocalState)

    private sealed interface SnapshotRead {
        class Usable(val device: RemoteDevice) : SnapshotRead
        class TooNew(val info: SyncDeviceInfo) : SnapshotRead
        data object Broken : SnapshotRead
    }

    companion object {
        const val KEY_LINK = "sync_link"
        const val KEY_DEVICE_ID = "sync_device_id"
        const val KEY_DEVICE_NAME = "sync_device_name"
        const val KEY_MEDIA = "sync_media"
        const val KEY_LAST_HASH = "sync_last_hash"

        /** Longest device name, see [setDeviceName]. */
        const val MAX_DEVICE_NAME_LENGTH = 40
        private const val MAX_WAIT_MILLIS = 10 * 60_000L
    }
}

private fun RemoteEntry.isSnapshot() = name.endsWith(SyncPaths.SNAPSHOT_SUFFIX)

private fun RemoteEntry.deviceId() = name.removeSuffix(SyncPaths.SNAPSHOT_SUFFIX)

/** E.g. "OneDrive", for messages. */
val SyncProviderKind.label: String
    get() = when (this) {
        SyncProviderKind.FOLDER -> "Folder"
        SyncProviderKind.ONEDRIVE -> "OneDrive"
        SyncProviderKind.GOOGLE_DRIVE -> "Google Drive"
    }

private fun sha256(text: String): String =
    SHA256().digest(text.encodeToByteArray()).joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
