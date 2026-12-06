package tech.hookin.challengor.ui.screens.settings

import tech.hookin.challengor.data.sync.SyncDeviceInfo
import tech.hookin.challengor.data.sync.SyncLink
import tech.hookin.challengor.data.sync.SyncProviderKind
import tech.hookin.challengor.data.sync.SyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SyncUiStateTest {
    private val link = SyncLink(SyncProviderKind.FOLDER, "/x", "OneDrive/Challengor")

    @Test
    fun offShowsNoDevices() {
        val state = syncUiState(null, SyncStatus.Off, listOf(SyncDeviceInfo("a", "Desktop", "Desktop", 0, isThisDevice = true)), false, false, 0)
        assertFalse(state.connected)
        assertNull(state.connectedTo)
        assertTrue(state.devices.isEmpty())
        assertEquals("Not connected", state.statusText)
        assertTrue(state.mediaComingSoon)
    }

    @Test
    fun connectedListsDevicesAndProblems() {
        val devices = listOf(
            SyncDeviceInfo("a", "Desktop", "Desktop", 0, isThisDevice = true),
            SyncDeviceInfo("b", "Pixel", "Android", 0, tooNew = true),
        )
        val state = syncUiState(link, SyncStatus.DeviceTooNew("Pixel"), devices, true, true, 0)
        assertEquals("Folder: OneDrive/Challengor", state.connectedTo)
        assertEquals("Update the app to sync with Pixel", state.statusText)
        assertTrue(state.isProblem)
        assertFalse(state.mediaComingSoon)
        assertEquals("Desktop (this device)", state.devices[0].name)
        assertEquals("Desktop · not synced yet", state.devices[0].detail)
        assertEquals("Android · needs a newer app version", state.devices[1].detail)
    }

    @Test
    fun idleShowsTheTime() {
        assertEquals("Connected", syncUiState(link, SyncStatus.Idle(null), emptyList(), false, false, 0).statusText)
        assertTrue(syncUiState(link, SyncStatus.Idle(1_000), emptyList(), false, false, 2_000).statusText.startsWith("Synced "))
        assertFalse(syncUiState(link, SyncStatus.Idle(1_000), emptyList(), false, false, 2_000).isProblem)
    }
}
