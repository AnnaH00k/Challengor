package tech.hookin.challengor.data.sync.cloud

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.parameter
import io.ktor.client.request.url
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import tech.hookin.challengor.data.sync.NeedsUserGesture
import tech.hookin.challengor.data.sync.SyncBackend
import tech.hookin.challengor.data.sync.SyncConnector
import tech.hookin.challengor.data.sync.SyncException
import tech.hookin.challengor.data.sync.SyncLink
import tech.hookin.challengor.data.sync.SyncProvider
import tech.hookin.challengor.data.sync.SyncProviderKind
import tech.hookin.challengor.data.sync.auth.FixedTokenSource
import tech.hookin.challengor.data.sync.auth.StoredCloudAuth
import tech.hookin.challengor.data.sync.auth.TokenSource
import tech.hookin.challengor.data.sync.auth.TokenStore

/** The logged-in account: [key] is stable per account and goes into [SyncLink.token]; [label] is shown. */
data class CloudAccount(val key: String, val label: String, val loginHint: String?)

/** One cloud's API: who is logged in, and its [SyncBackend]. */
interface CloudApi {
    suspend fun account(http: CloudHttp): CloudAccount
    fun backend(http: CloudHttp, accountKey: String): SyncBackend

    /** [TokenStore] extras to delete on disconnect, besides the tokens. */
    val extras: List<String> get() = emptyList()
}

/**
 * A cloud [SyncProvider]: [SyncLink.token] is only an account key; the tokens live in the [TokenStore]
 * (a [tech.hookin.challengor.data.sync.auth.SecretStore]) under that key and are deleted on disconnect.
 * When the login can't be renewed without the user, the status asks for a tap and [requestAccess]
 * shows the login again for the same account.
 */
class CloudSyncProvider(
    override val kind: SyncProviderKind,
    override val displayName: String,
    private val auth: StoredCloudAuth,
    private val api: CloudApi,
    private val store: TokenStore,
    private val http: () -> HttpClient,
) : SyncProvider, NeedsUserGesture {

    override val isSupported: Boolean get() = auth.isSupported

    override suspend fun open(link: SyncLink): SyncBackend {
        if (!auth.hasTokens(link.token)) throw SyncException.NoPermission("Please log in again")
        auth.prepare()
        return api.backend(CloudHttp(http(), auth.tokens(link.token)), link.token)
    }

    /** Gets ready ahead of a tap (e.g. loads a login script). */
    suspend fun prepare() = auth.prepare()

    /** Shows the login and returns the new link, or `null` if the user cancelled. */
    suspend fun connect(): SyncLink? {
        val grant = auth.signIn() ?: return null
        val account = api.account(CloudHttp(http(), FixedTokenSource(grant.accessToken)))
        auth.save(account.key, grant, account.loginHint)
        return SyncLink(kind, account.key, account.label)
    }

    override val askOnlyWhenLost: Boolean get() = true

    override suspend fun requestAccess(link: SyncLink): Boolean {
        val grant = auth.signIn(auth.loginHint(link.token)) ?: return false
        val account = api.account(CloudHttp(http(), FixedTokenSource(grant.accessToken)))
        // Another account was picked: its data doesn't belong to this link.
        if (account.key != link.token) return false
        auth.save(account.key, grant, account.loginHint)
        return true
    }

    override suspend fun forget(link: SyncLink) {
        runCatching { store.remove(link.token, api.extras) }
    }

    /** The access tokens of [accountKey], e.g. for media sync. */
    fun tokens(accountKey: String): TokenSource = auth.tokens(accountKey)
}

/** "Connect OneDrive" / "Connect Google Drive": the cloud's login, then a [SyncLink] for the account. */
class CloudSyncConnector(private val provider: CloudSyncProvider, override val label: String) : SyncConnector {
    override val kind: SyncProviderKind get() = provider.kind
    override val isSupported: Boolean get() = provider.isSupported

    @Composable
    override fun rememberConnect(onLinked: (SyncLink?) -> Unit): () -> Unit {
        val currentOnLinked by rememberUpdatedState(onLinked)
        val scope = rememberCoroutineScope()
        LaunchedEffect(provider) { runCatching { provider.prepare() } }
        return remember(provider) {
            {
                // Undispatched: the login popup opens inside the tap, so browsers don't block it.
                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                    val link = try {
                        provider.connect()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    currentOnLinked(link)
                }
            }
        }
    }
}

/** OneDrive through Microsoft Graph. */
object OneDriveApi : CloudApi {
    override suspend fun account(http: CloudHttp): CloudAccount {
        val response = http.send {
            url("${OneDriveBackend.GRAPH}/me")
            parameter("\$select", "id,displayName,mail,userPrincipalName")
        }
        response.ensureOk("read the account")
        val user = response.body<GraphUser>()
        val email = user.mail ?: user.userPrincipalName
        return CloudAccount("onedrive-${user.id}", email ?: user.displayName ?: "OneDrive", email)
    }

    override fun backend(http: CloudHttp, accountKey: String): SyncBackend = OneDriveBackend(http)
}

/** Google Drive (API v3). */
class GoogleDriveApi(private val store: TokenStore) : CloudApi {
    override suspend fun account(http: CloudHttp): CloudAccount {
        val response = http.send {
            url(GoogleDriveBackend.ABOUT)
            parameter("fields", "user(displayName,emailAddress,permissionId)")
        }
        response.ensureOk("read the account")
        val user = response.body<DriveAbout>().user ?: throw SyncException.Other("Google sent no account")
        val id = user.permissionId ?: user.emailAddress ?: throw SyncException.Other("Google sent no account")
        return CloudAccount("gdrive-$id", user.emailAddress ?: user.displayName ?: "Google Drive", user.emailAddress)
    }

    override fun backend(http: CloudHttp, accountKey: String): SyncBackend = GoogleDriveBackend(http, store, accountKey)

    override val extras: List<String> = listOf(GoogleDriveBackend.ROOT_EXTRA)
}
