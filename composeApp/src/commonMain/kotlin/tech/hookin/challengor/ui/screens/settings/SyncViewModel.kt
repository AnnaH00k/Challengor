package tech.hookin.challengor.ui.screens.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.sync.ConnectChoice
import tech.hookin.challengor.data.sync.FirstConnect
import tech.hookin.challengor.data.sync.SyncDeviceInfo
import tech.hookin.challengor.data.sync.SyncEngine
import tech.hookin.challengor.data.sync.SyncLink
import tech.hookin.challengor.data.sync.SyncStatus
import tech.hookin.challengor.data.sync.label
import tech.hookin.challengor.ui.uiStateOf
import tech.hookin.challengor.ui.utils.formatClockTime
import tech.hookin.challengor.ui.utils.formatDate
import tech.hookin.challengor.ui.utils.fromEpochMillis

/** A folder that already holds other devices' data; the user picks how to start. */
data class PendingConnect(val link: SyncLink, val devices: List<SyncDeviceInfo>)

/** What only the Sync setting knows: a running action, a message, an open first-connect question. */
data class SyncScreenInput(
    val busy: Boolean = false,
    val message: String? = null,
    val pending: PendingConnect? = null,
)

/** One line of the device list. */
data class SyncDeviceRow(val name: String, val detail: String, val isThisDevice: Boolean, val tooNew: Boolean)

data class SyncUiState(
    val connected: Boolean,
    /** E.g. "Folder: OneDrive/Challengor". */
    val connectedTo: String?,
    val statusText: String,
    val isProblem: Boolean,
    val mediaEnabled: Boolean,
    /** No media sync yet, so "Text + photos & videos" is only stored for later. */
    val mediaComingSoon: Boolean,
    val devices: List<SyncDeviceRow>,
    val busy: Boolean,
    val message: String?,
    val pending: PendingConnect?,
)

/** The Sync setting's state; pure, so it is unit-tested. [nowMillis] decides whether times show a date. */
fun syncUiState(
    link: SyncLink?,
    status: SyncStatus,
    devices: List<SyncDeviceInfo>,
    mediaEnabled: Boolean,
    hasMediaSync: Boolean,
    nowMillis: Long,
    input: SyncScreenInput = SyncScreenInput(),
): SyncUiState = SyncUiState(
    connected = link != null,
    connectedTo = link?.let { "${it.kind.label}: ${it.label}" },
    statusText = status.describe(nowMillis),
    isProblem = status is SyncStatus.Error || status is SyncStatus.Offline ||
        status is SyncStatus.NeedsPermission || status is SyncStatus.DeviceTooNew,
    mediaEnabled = mediaEnabled,
    mediaComingSoon = !hasMediaSync,
    devices = if (link == null) emptyList() else devices.map { device ->
        val written = when {
            device.tooNew -> "needs a newer app version"
            device.writtenAt > 0 -> "synced ${syncTime(device.writtenAt, nowMillis)}"
            device.isThisDevice -> "not synced yet"
            else -> ""
        }
        SyncDeviceRow(
            name = if (device.isThisDevice) "${device.name} (this device)" else device.name,
            detail = listOf(device.platform, written).filter { it.isNotEmpty() }.joinToString(" · "),
            isThisDevice = device.isThisDevice,
            tooNew = device.tooNew,
        )
    },
    busy = input.busy,
    message = input.message,
    pending = input.pending,
)

/** The status line, e.g. "Synced 12:04". */
fun SyncStatus.describe(nowMillis: Long): String = when (this) {
    SyncStatus.Off -> "Not connected"
    is SyncStatus.Idle -> lastSyncedAt?.let { "Synced ${syncTime(it, nowMillis)}" } ?: "Connected"
    is SyncStatus.Syncing -> detail ?: "Syncing…"
    SyncStatus.NeedsPermission -> "Access to the folder or login is needed again. Tap Sync now."
    SyncStatus.Offline -> "Offline. Changes stay on this device and sync later."
    is SyncStatus.Error -> "Sync problem: $message"
    is SyncStatus.DeviceTooNew -> "Update the app to sync with $deviceName"
}

/** "12:04" today, "Dec 5, 2026, 12:04" on other days. */
private fun syncTime(at: Long, nowMillis: Long): String =
    if (LocalDate.fromEpochMillis(at) == LocalDate.fromEpochMillis(nowMillis)) formatClockTime(at)
    else "${formatDate(at)}, ${formatClockTime(at)}"

/** Drives the Sync setting: connecting, the first-connect question, status, devices and disconnecting. */
class SyncViewModel(private val container: AppContainer) : ViewModel() {
    private val engine = container.sync
    private val input = MutableStateFlow(SyncScreenInput())

    val uiState = uiStateOf(
        combine(engine.link, engine.status, engine.devices, engine.mediaEnabled, input) { link, status, devices, media, input ->
            syncUiState(link, status, devices, media, engine.hasMediaSync, container.clock.nowMillis(), input)
        },
        syncUiState(
            engine.link.value, engine.status.value, engine.devices.value, engine.mediaEnabled.value,
            engine.hasMediaSync, container.clock.nowMillis(), input.value,
        ),
    )

    /** A connector picked a folder or logged in. An empty folder connects at once; one with data asks first. */
    fun onLinked(link: SyncLink?) {
        if (link == null) return
        launchAction {
            when (val found = engine.inspect(link)) {
                FirstConnect.Empty -> connect(link, ConnectChoice.MERGE)
                is FirstConnect.HasData -> input.update { it.copy(pending = PendingConnect(link, found.devices)) }
                is FirstConnect.Failed -> input.update { it.copy(message = found.message) }
            }
        }
    }

    /** The answer to the first-connect question; `null` = Cancel, nothing changes. */
    fun choose(choice: ConnectChoice?) {
        val pending = input.value.pending ?: return
        input.update { it.copy(pending = null) }
        if (choice != null) launchAction { connect(pending.link, choice) }
    }

    /** Connects; if that failed before anything was connected, says why. */
    private suspend fun connect(link: SyncLink, choice: ConnectChoice) {
        val result = engine.connect(link, choice)
        if (engine.link.value == null) input.update { it.copy(message = result.describe(container.clock.nowMillis())) }
    }

    /** Called from the button tap, so a provider can ask for access again first (e.g. the browser folder). */
    fun syncNow() = launchAction {
        engine.requestAccess()
        engine.syncNow()
    }

    fun setMediaEnabled(enabled: Boolean) = engine.setMediaEnabled(enabled)

    /** How this device is shown to the others. */
    val deviceName = engine.deviceName

    /** Renames this device: trimmed, at most [SyncEngine.MAX_DEVICE_NAME_LENGTH] characters. */
    fun setDeviceName(name: String) = engine.setDeviceName(name)

    fun disconnect(deleteOwnFile: Boolean) = launchAction { engine.disconnect(deleteOwnFile) }

    private fun launchAction(action: suspend () -> Unit) {
        input.update { it.copy(busy = true, message = null) }
        // Undispatched: runs inside the tap until it first waits, so browsers allow a login popup.
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                action()
            } finally {
                input.update { it.copy(busy = false) }
            }
        }
    }
}
