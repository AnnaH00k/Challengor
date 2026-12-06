package tech.hookin.challengor.data.sync.cloud

import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.sync.ConnectChoice
import tech.hookin.challengor.data.sync.FakeSyncBackend
import tech.hookin.challengor.data.sync.SyncBackend
import tech.hookin.challengor.data.sync.SyncException
import tech.hookin.challengor.data.sync.SyncProviderKind
import tech.hookin.challengor.data.sync.SyncStatus
import tech.hookin.challengor.data.sync.auth.CloudGrant
import tech.hookin.challengor.data.sync.auth.MemorySecretStore
import tech.hookin.challengor.data.sync.auth.StoredCloudAuth
import tech.hookin.challengor.data.sync.auth.StoredTokens
import tech.hookin.challengor.data.sync.auth.TokenStore
import tech.hookin.challengor.data.testContainer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CloudSyncProviderTest {
    private val secrets = MemorySecretStore()
    private val store = TokenStore { secrets }
    private val backend = FakeSyncBackend()
    private val auth = FakeAuth(store)
    private val provider = CloudSyncProvider(
        SyncProviderKind.ONEDRIVE, "OneDrive", auth, FakeApi(backend), store, http = { MockCloud { status(500) }.client },
    )

    @Test
    fun connectKeepsTheTokensOutOfTheLink() = runTest {
        val link = assertNotNull(provider.connect())
        assertEquals("acc-1", link.token)
        assertEquals("me@example.test", link.label)
        assertEquals("access-1", store.load("acc-1")?.accessToken)
    }

    @Test
    fun disconnectDeletesTheTokensAndExtras() = runTest {
        val container = testContainer(MapSettings(), FakeClock(), listOf(provider))
        val link = assertNotNull(provider.connect())
        store.putExtra("acc-1", "drive_root", "root1")
        container.sync.connect(link, ConnectChoice.MERGE)

        container.sync.disconnect(deleteOwnFile = false)
        assertNull(store.load("acc-1"))
        assertNull(store.extra("acc-1", "drive_root"))
    }

    @Test
    fun theLoginShowsAgainOnlyWhenAccessIsLost() = runTest {
        val container = testContainer(MapSettings(), FakeClock(), listOf(provider))
        container.sync.connect(assertNotNull(provider.connect()), ConnectChoice.MERGE)
        assertEquals(1, auth.logins)

        // All fine: a tap on "Sync now" doesn't open the login.
        container.sync.requestAccess()
        assertEquals(1, auth.logins)

        backend.failWith = SyncException.AuthExpired()
        assertIs<SyncStatus.NeedsPermission>(container.sync.syncNow())
        backend.failWith = null
        container.sync.requestAccess()
        assertEquals(2, auth.logins)
        assertIs<SyncStatus.Idle>(container.sync.syncNow())
    }

    private class FakeAuth(store: TokenStore) : StoredCloudAuth(store, { 0L }) {
        var logins = 0
        override val isSupported = true
        override suspend fun signIn(loginHint: String?): CloudGrant {
            logins++
            return CloudGrant("access-$logins", "refresh", 3_600_000)
        }

        override suspend fun renew(tokens: StoredTokens): CloudGrant = throw SyncException.NoPermission()
    }

    private class FakeApi(private val backend: SyncBackend) : CloudApi {
        override suspend fun account(http: CloudHttp) = CloudAccount("acc-1", "me@example.test", "me@example.test")
        override fun backend(http: CloudHttp, accountKey: String): SyncBackend = backend
        override val extras = listOf("drive_root")
    }
}
