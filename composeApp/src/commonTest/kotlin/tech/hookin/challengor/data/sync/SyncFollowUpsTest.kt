package tech.hookin.challengor.data.sync

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.AppTheme
import tech.hookin.challengor.data.BackupImport
import tech.hookin.challengor.data.CustomThemeColors
import tech.hookin.challengor.data.EventInput
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.SampleData
import tech.hookin.challengor.data.activeAccounts
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.data.withAccountMerged
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.UserProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Merging the same person's profiles, deleting and restoring while synced, theme and device name. */
class SyncFollowUpsTest {
    private val clock = FakeClock()
    private val backend = FakeSyncBackend()

    private fun device(settings: MapSettings = MapSettings()): AppContainer =
        testContainer(settings, clock, listOf(FakeSyncProvider(backend)))

    private fun AppContainer.newChallenge(title: String, creator: UserProfile): Challenge = assertNotNull(
        challenges.create(
            ChallengeDraft(
                title = title,
                topicsInput = "sync",
                timing = Timing.Relative(10),
                tasks = mapOf(null to listOf(TaskDraft("Step"))),
            ),
            creator.id,
        ),
    )

    private fun AppContainer.titles() = store.current.challenges.filter { !it.deleted }.map { it.title }.toSet()

    private fun LocalState.synced() = listOf(
        accounts.toSet(), challenges.toSet(), tasks.toSet(), participations.toSet(), completions.toSet(),
        timeEntries.toSet(), calendarEvents.toSet(), runningTimers.toSet(), timerUpdatedAt, streakFreezes.toSet(),
    )

    private suspend fun syncAll(vararg devices: AppContainer) = repeat(2) { devices.forEach { it.sync.syncNow() } }

    /** Device A with Anna and device B with its own "Anna", both with a challenge, connected to one folder. */
    private suspend fun twoAnnas(): Triple<AppContainer, AppContainer, Pair<UserProfile, UserProfile>> {
        val a = device()
        val annaA = assertNotNull(a.auth.createLocalProfile("Anna"))
        a.newChallenge("From A", annaA)
        a.sync.connect(fakeLink, ConnectChoice.MERGE)
        clock.advanceMillis(1_000)
        val b = device()
        val annaB = assertNotNull(b.auth.createLocalProfile("Anna"))
        b.newChallenge("From B", annaB)
        b.sync.connect(fakeLink, ConnectChoice.MERGE)
        a.sync.syncNow()
        return Triple(a, b, annaA to annaB)
    }

    @Test
    fun theOtherDevicesProfileIsOfferedAndMergedEverywhere() = runTest {
        val (a, b, annas) = twoAnnas()
        val (annaA, annaB) = annas

        val offer = assertNotNull(b.profileMerge.currentOffer())
        assertEquals(annaB.id, offer.local.id)
        assertEquals(annaA.id, offer.remote.id)
        assertTrue(offer.askTarget, "both profiles hold data")
        assertEquals(annaA.id, offer.suggestedTargetId, "same amount of data, so the older profile stays")
        assertNotNull(a.profileMerge.currentOffer())

        clock.advanceMillis(1_000)
        assertTrue(b.profileMerge.merge(offer, offer.suggestedTargetId))
        syncAll(b, a)

        assertEquals(annaA.id, b.store.current.currentUserId)
        assertEquals(annaA.id, a.store.current.currentUserId)
        assertEquals(a.store.current.synced(), b.store.current.synced())
        assertEquals(listOf(annaA.id), a.store.current.activeAccounts().map { it.id })
        assertTrue(a.store.current.challenges.all { it.creatorId == annaA.id })
        assertNull(a.profileMerge.currentOffer())
        assertNull(b.profileMerge.currentOffer())
    }

    @Test
    fun twoDevicesMergingTheOtherWayRoundConverge() = runTest {
        val (a, b, annas) = twoAnnas()
        val (annaA, annaB) = annas

        // Both answer before seeing the other's answer, each keeping its own profile.
        clock.advanceMillis(1_000)
        a.store.update { it.withAccountMerged(annaB.id, annaA.id, clock.nowMillis()) }
        clock.advanceMillis(1_000)
        b.store.update { it.withAccountMerged(annaA.id, annaB.id, clock.nowMillis()) }
        syncAll(a, b)

        assertEquals(a.store.current.synced(), b.store.current.synced())
        // B's choice (Anna A into Anna B) was the newer one, so it holds on both.
        assertEquals(listOf(annaB.id), a.store.current.activeAccounts().map { it.id })
        assertEquals(annaB.id, a.store.current.currentUserId)
        assertEquals(annaB.id, b.store.current.currentUserId)
        assertTrue(b.store.current.participations.all { it.userId == annaB.id })
        assertEquals(setOf("From A", "From B"), b.titles())
    }

    @Test
    fun twoDevicesDoingTheSameMergeConverge() = runTest {
        val (a, b, annas) = twoAnnas()
        val (annaA, annaB) = annas

        clock.advanceMillis(1_000)
        a.store.update { it.withAccountMerged(annaB.id, annaA.id, clock.nowMillis()) }
        clock.advanceMillis(1_000)
        b.store.update { it.withAccountMerged(annaB.id, annaA.id, clock.nowMillis()) }
        syncAll(a, b)

        assertEquals(a.store.current.synced(), b.store.current.synced())
        assertEquals(listOf(annaA.id), b.store.current.activeAccounts().map { it.id })
    }

    @Test
    fun aDeviceThatWasOfflineDuringTheMergeMovesItsNewRecords() = runTest {
        val (a, b, annas) = twoAnnas()
        val (annaA, annaB) = annas
        // C uses the folder's data, logged in as Anna B, and then goes offline.
        val c = device()
        c.sync.connect(fakeLink, ConnectChoice.USE_FOLDER)
        c.store.update { it.copy(currentUserId = annaB.id) }

        clock.advanceMillis(1_000)
        b.store.update { it.withAccountMerged(annaB.id, annaA.id, clock.nowMillis()) }
        syncAll(b, a)
        clock.advanceMillis(1_000)
        c.newChallenge("Written offline", UserProfile(annaB.id, "Anna", 0))
        assertNotNull(c.calendar.create(annaB.id, EventInput("Offline event", clock.today())))

        syncAll(c, a, b)

        assertEquals(annaA.id, c.store.current.currentUserId)
        for (device in listOf(a, b, c)) {
            val state = device.store.current
            assertEquals(annaA.id, state.challenges.single { it.title == "Written offline" }.creatorId)
            assertEquals(annaA.id, state.calendarEvents.single().ownerId)
            assertTrue(state.participations.all { it.userId == annaA.id })
        }
        assertEquals(a.store.current.synced(), c.store.current.synced())
        assertEquals(a.store.current.synced(), b.store.current.synced())
    }

    @Test
    fun keepSeparateIsRememberedAndNotNowAsksAgainAfterARestart() = runTest {
        val (_, b, annas) = twoAnnas()
        val remote = annas.first.id
        val settings = MapSettings()
        // B again, with its data and link in fresh settings, so it can be "restarted".
        val restartable = { device(settings) }
        val first = restartable()
        first.store.update { b.store.current }
        first.sync.connect(fakeLink, ConnectChoice.MERGE)
        assertNotNull(first.profileMerge.currentOffer())

        first.profileMerge.notNow(remote)
        assertNull(first.profileMerge.currentOffer())

        val second = restartable()
        second.sync.syncNow()
        assertEquals(remote, second.profileMerge.currentOffer()?.remote?.id)
        second.profileMerge.keepSeparate(remote)
        assertNull(second.profileMerge.currentOffer())

        val third = restartable()
        third.sync.syncNow()
        assertNull(third.profileMerge.currentOffer())
        assertEquals(2, third.store.current.activeAccounts().size)
    }

    @Test
    fun deletingEverywhereReachesTheOtherDevicesAndKeepsSamples() = runTest {
        val a = device()
        val anna = assertNotNull(a.auth.createLocalProfile("Anna"))
        a.store.update { SampleData.seed(it, clock.today(), clock.nowMillis()) }
        a.newChallenge("Mine", anna)
        assertNotNull(a.calendar.create(anna.id, EventInput("Meeting", clock.today())))
        assertTrue(a.challenges.startUnassignedTimer(anna.id, "Emails"))
        a.sync.connect(fakeLink, ConnectChoice.MERGE)
        val b = device()
        b.store.update { SampleData.seed(it, clock.today(), clock.nowMillis()) }
        b.sync.connect(fakeLink, ConnectChoice.MERGE)
        val samples = b.titles() - "Mine"
        assertTrue(samples.isNotEmpty())
        assertTrue("Mine" in b.titles())
        assertEquals(1, b.store.current.runningTimers.size)

        clock.advanceMillis(1_000)
        a.deleteAllDataEverywhere()
        syncAll(a, b)

        assertEquals(samples, b.titles())
        assertEquals(samples, a.titles())
        assertTrue(b.store.current.calendarEvents.all { it.deleted })
        assertTrue(b.store.current.runningTimers.isEmpty())
        assertTrue(b.store.current.participations.filter { it.userId == anna.id }.all { it.left })
        assertEquals(anna.id, a.store.current.currentUserId, "the profile stays")
    }

    @Test
    fun disconnectingBeforeDeletingLeavesTheOtherDevicesAlone() = runTest {
        val a = device()
        val anna = assertNotNull(a.auth.createLocalProfile("Anna"))
        a.newChallenge("Mine", anna)
        a.sync.connect(fakeLink, ConnectChoice.MERGE)
        val b = device()
        b.sync.connect(fakeLink, ConnectChoice.MERGE)
        val before = b.store.current

        a.disconnectSyncAndDeleteAllData()
        b.sync.syncNow()

        assertNull(a.sync.link.value)
        assertFalse(backend.files.containsKey(SyncPaths.device(a.sync.deviceId)))
        assertFalse("Mine" in a.titles())
        assertEquals(before.synced(), b.store.current.synced())
        assertTrue("Mine" in b.titles())
    }

    @Test
    fun restoringWhileSyncedMergesTheOthersBackOrDisconnectsFirst() = runTest {
        val a = device()
        val anna = assertNotNull(a.auth.createLocalProfile("Anna"))
        a.newChallenge("In the backup", anna)
        val backup = a.transfer.exportBackup()
        a.sync.connect(fakeLink, ConnectChoice.MERGE)
        val b = device()
        b.sync.connect(fakeLink, ConnectChoice.MERGE)
        b.newChallenge("From B", anna)
        syncAll(b, a)
        a.newChallenge("Made after the backup", anna)

        // Restore and sync: the backup replaces this device's data, then the others' data comes back.
        assertIs<BackupImport.Restored>(a.importBackup(backup))
        assertEquals(setOf("In the backup"), a.titles())
        a.sync.syncNow()
        assertEquals(setOf("In the backup", "From B"), a.titles())

        // A broken backup changes nothing, not even the connection.
        assertIs<BackupImport.Invalid>(a.disconnectSyncAndImportBackup("{}"))
        assertNotNull(a.sync.link.value)

        // Disconnect and restore: only the backup stays, and the folder forgets this device.
        assertIs<BackupImport.Restored>(a.disconnectSyncAndImportBackup(backup))
        assertNull(a.sync.link.value)
        assertEquals(setOf("In the backup"), a.titles())
        assertFalse(backend.files.containsKey(SyncPaths.device(a.sync.deviceId)))
    }

    @Test
    fun anotherDevicesThemeIsNeverApplied() = runTest {
        val a = device()
        assertNotNull(a.auth.createLocalProfile("Anna"))
        a.preferences.setTheme(AppTheme.LIGHT)
        a.preferences.setCustomTheme(CustomThemeColors(accent = 0xFF112233.toInt()))
        a.sync.connect(fakeLink, ConnectChoice.MERGE)
        assertTrue("LIGHT" in assertNotNull(backend.text(SyncPaths.device(a.sync.deviceId))))

        val b = device()
        val theme = b.preferences.theme.value
        val custom = b.preferences.customTheme.value
        b.sync.connect(fakeLink, ConnectChoice.USE_FOLDER)
        syncAll(a, b)

        assertEquals(theme, b.preferences.theme.value)
        assertEquals(custom, b.preferences.customTheme.value)
    }

    @Test
    fun theDeviceNameIsTrimmedAndLimited() = runTest {
        val a = device()
        val defaultName = a.sync.deviceName.value

        a.sync.setDeviceName("  Anna's laptop  ")
        assertEquals("Anna's laptop", a.sync.deviceName.value)
        a.sync.setDeviceName("x".repeat(60))
        assertEquals("x".repeat(SyncEngine.MAX_DEVICE_NAME_LENGTH), a.sync.deviceName.value)
        a.sync.setDeviceName("   ")
        assertEquals(defaultName, a.sync.deviceName.value)

        a.sync.setDeviceName("Work PC")
        a.sync.connect(fakeLink, ConnectChoice.MERGE)
        val b = device()
        b.sync.connect(fakeLink, ConnectChoice.MERGE)
        assertEquals("Work PC", b.sync.devices.value.single { !it.isThisDevice }.name)
    }
}
