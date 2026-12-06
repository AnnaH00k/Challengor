package tech.hookin.challengor.data.sync

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.AppJson
import tech.hookin.challengor.data.EventInput
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.testContainer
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
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SyncEngineTest {
    private val clock = FakeClock()
    private val backend = FakeSyncBackend()

    private fun device(): AppContainer = testContainer(MapSettings(), clock, listOf(FakeSyncProvider(backend)))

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

    /** The synced parts of a state, without list order. */
    private fun LocalState.synced() = listOf(
        accounts.toSet(), challenges.toSet(), tasks.toSet(), participations.toSet(), completions.toSet(),
        timeEntries.toSet(), calendarEvents.toSet(), runningTimers.toSet(), timerUpdatedAt,
    )

    @Test
    fun threeDevicesConvergeAfterEditsOnEach() = runTest {
        val a = device()
        val anna = assertNotNull(a.auth.register("Anna", "anna@example.com", "secret1"))
        a.newChallenge("From A", anna)
        assertIs<SyncStatus.Idle>(a.sync.connect(fakeLink, ConnectChoice.MERGE))

        val b = device()
        assertIs<FirstConnect.HasData>(b.sync.inspect(fakeLink))
        b.sync.connect(fakeLink, ConnectChoice.MERGE)
        assertEquals(setOf("From A"), b.titles())

        b.newChallenge("From B", anna)
        val c = device()
        c.sync.connect(fakeLink, ConnectChoice.MERGE)
        assertNotNull(c.calendar.create(anna.id, EventInput("Meeting", clock.today())))
        clock.advanceMillis(1_000)
        assertTrue(a.challenges.renameChallenge(anna.id, a.store.current.challenges.single().id, "From A, renamed"))

        repeat(2) { listOf(a, b, c).forEach { it.sync.syncNow() } }

        assertEquals(setOf("From A, renamed", "From B"), a.titles())
        assertEquals(a.store.current.synced(), b.store.current.synced())
        assertEquals(a.store.current.synced(), c.store.current.synced())
        assertEquals(1, a.store.current.calendarEvents.size)
        assertEquals(3, a.sync.devices.value.size)
    }

    @Test
    fun nothingIsUploadedWhenNothingChanged() = runTest {
        val a = device()
        val anna = assertNotNull(a.auth.register("Anna", "anna@example.com", "secret1"))
        a.sync.connect(fakeLink, ConnectChoice.MERGE)
        val afterConnect = backend.writes
        assertTrue(backend.files.containsKey(SyncMarker.PATH))
        assertTrue(backend.files.containsKey(SyncPaths.device(a.sync.deviceId)))

        a.sync.syncNow()
        a.sync.syncNow()
        assertEquals(afterConnect, backend.writes)

        a.newChallenge("New", anna)
        a.sync.syncNow()
        assertEquals(afterConnect + 1, backend.writes)
    }

    @Test
    fun aNewerSnapshotVersionIsSkipped() = runTest {
        val a = device()
        assertNotNull(a.auth.register("Anna", "anna@example.com", "secret1"))
        a.sync.connect(fakeLink, ConnectChoice.MERGE)
        val before = a.store.current

        val future = device()
        val ben = assertNotNull(future.auth.register("Ben", "ben@example.com", "secret1"))
        future.newChallenge("From the future", ben)
        val snapshot = SyncSnapshot(
            version = SyncSnapshot.VERSION + 1,
            deviceId = "future",
            deviceName = "Future phone",
            platform = "Android",
            writtenAt = 1,
            state = future.store.current,
            theme = "DARK",
        )
        backend.write(SyncPaths.device("future"), AppJson.encodeToString(snapshot).encodeToByteArray())

        assertEquals(SyncStatus.DeviceTooNew("Future phone"), a.sync.syncNow())
        assertSame(before, a.store.current)
        assertTrue(a.sync.devices.value.single { it.deviceId == "future" }.tooNew)
    }

    @Test
    fun firstConnectCanMergeOrUseTheFolder() = runTest {
        val a = device()
        val anna = assertNotNull(a.auth.register("Anna", "anna@example.com", "secret1"))
        a.newChallenge("From A", anna)
        a.sync.connect(fakeLink, ConnectChoice.MERGE)

        val merging = device()
        val ben = assertNotNull(merging.auth.register("Ben", "ben@example.com", "secret1"))
        merging.newChallenge("From Ben", ben)
        val found = assertIs<FirstConnect.HasData>(merging.sync.inspect(fakeLink))
        assertEquals(listOf(a.sync.deviceId), found.devices.map { it.deviceId })
        merging.sync.connect(fakeLink, ConnectChoice.MERGE)
        assertEquals(setOf("From A", "From Ben"), merging.titles())
        assertEquals(ben.id, merging.store.current.currentUserId)

        val replacing = device()
        val cleo = assertNotNull(replacing.auth.register("Cleo", "cleo@example.com", "secret1"))
        replacing.newChallenge("From Cleo", cleo)
        replacing.sync.connect(fakeLink, ConnectChoice.USE_FOLDER)
        assertEquals(setOf("From A", "From Ben"), replacing.titles())
        assertFalse(replacing.store.current.accounts.any { it.id == cleo.id })
        assertTrue(replacing.store.current.currentUserId in setOf(anna.id, ben.id))
    }

    @Test
    fun usingTheFolderChangesNothingWhenItCantBeRead() = runTest {
        val a = device()
        val anna = assertNotNull(a.auth.register("Anna", "anna@example.com", "secret1"))
        a.newChallenge("Mine", anna)
        val before = a.store.current
        backend.failWith = SyncException.Offline()

        assertEquals(SyncStatus.Offline, a.sync.connect(fakeLink, ConnectChoice.USE_FOLDER))
        assertEquals(null, a.sync.link.value)
        assertSame(before, a.store.current)
    }

    @Test
    fun anEmptyFolderNeedsNoChoice() = runTest {
        val a = device()
        assertEquals(FirstConnect.Empty, a.sync.inspect(fakeLink))
        assertTrue(backend.files.isEmpty())
    }

    @Test
    fun beingOfflineKeepsLocalDataAndRecovers() = runTest {
        val a = device()
        val anna = assertNotNull(a.auth.register("Anna", "anna@example.com", "secret1"))
        a.sync.connect(fakeLink, ConnectChoice.MERGE)

        backend.failWith = SyncException.Offline()
        a.newChallenge("Offline edit", anna)
        assertEquals(SyncStatus.Offline, a.sync.syncNow())
        assertEquals(setOf("Offline edit"), a.titles())

        backend.failWith = null
        assertIs<SyncStatus.Idle>(a.sync.syncNow())
        assertTrue("Offline edit" in assertNotNull(backend.text(SyncPaths.device(a.sync.deviceId))))
    }

    @Test
    fun theOwnFileIsNeverReadBack() = runTest {
        val a = device()
        assertNotNull(a.auth.register("Anna", "anna@example.com", "secret1"))
        a.sync.connect(fakeLink, ConnectChoice.MERGE)
        val own = SyncPaths.device(a.sync.deviceId)

        // Someone put other data into this device's file; it must not come in.
        val other = device()
        val ben = assertNotNull(other.auth.register("Ben", "ben@example.com", "secret1"))
        other.newChallenge("Not mine", ben)
        val snapshot = SyncSnapshot(
            deviceId = a.sync.deviceId, deviceName = "Fake", platform = "Desktop", writtenAt = 1,
            state = other.store.current, theme = "DARK",
        )
        backend.write(own, AppJson.encodeToString(snapshot).encodeToByteArray())
        a.sync.syncNow()

        assertFalse(own in backend.reads)
        assertTrue(a.titles().isEmpty())
    }

    @Test
    fun disconnectKeepsDataAndCanDeleteTheOwnFile() = runTest {
        val a = device()
        val anna = assertNotNull(a.auth.register("Anna", "anna@example.com", "secret1"))
        a.newChallenge("Kept", anna)
        a.sync.connect(fakeLink, ConnectChoice.MERGE)
        a.sync.disconnect(deleteOwnFile = true)

        assertEquals(SyncStatus.Off, a.sync.status.value)
        assertEquals(null, a.sync.link.value)
        assertEquals(setOf("Kept"), a.titles())
        assertFalse(backend.files.containsKey(SyncPaths.device(a.sync.deviceId)))
    }

    @Test
    fun changesAreUploadedAfterTheDebounce() = runTest {
        val a = device()
        val anna = assertNotNull(a.auth.register("Anna", "anna@example.com", "secret1"))
        a.sync.start(backgroundScope)
        a.sync.connect(fakeLink, ConnectChoice.MERGE)
        val writes = backend.writes

        a.newChallenge("Pushed", anna)
        runCurrent()
        assertEquals(writes, backend.writes)
        advanceTimeBy(3_100)
        runCurrent()
        assertEquals(writes + 1, backend.writes)
        assertTrue("Pushed" in assertNotNull(backend.text(SyncPaths.device(a.sync.deviceId))))
    }

    @Test
    fun aTapAsksForAccessAgainBeforeSyncing() = runTest {
        // Like the browser folder: access is lost after a reload until the user taps.
        val provider = object : SyncProvider by FakeSyncProvider(backend), NeedsUserGesture {
            var asked = 0
            override suspend fun requestAccess(link: SyncLink): Boolean {
                asked++
                backend.failWith = null
                return true
            }
        }
        val a = testContainer(MapSettings(), clock, listOf(provider))
        a.sync.connect(fakeLink, ConnectChoice.MERGE)
        backend.failWith = SyncException.NoPermission()
        assertIs<SyncStatus.NeedsPermission>(a.sync.syncNow())

        a.sync.requestAccess()
        assertEquals(1, provider.asked)
        assertIs<SyncStatus.Idle>(a.sync.syncNow())
    }
}
