package tech.hookin.challengor.data.sync.auth

import io.ktor.client.HttpClient
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import tech.hookin.challengor.data.SystemClock
import tech.hookin.challengor.data.sync.SyncException

/** A fresh login: tokens straight from the login, before they are saved for an account. */
data class CloudGrant(val accessToken: String, val refreshToken: String?, val expiresAt: Long)

/** The tokens of one account, kept in the [SecretStore] as JSON. [loginHint] (an email) picks the account on a new login. */
@Serializable
data class StoredTokens(
    val accessToken: String,
    val refreshToken: String? = null,
    val expiresAt: Long = 0,
    val loginHint: String? = null,
)

/** Reads and writes [StoredTokens] and other per-account values in a [SecretStore]. */
class TokenStore(private val secrets: () -> SecretStore) {
    fun load(accountKey: String): StoredTokens? =
        secrets().get(tokensKey(accountKey))?.let { runCatching { json.decodeFromString<StoredTokens>(it) }.getOrNull() }

    fun save(accountKey: String, tokens: StoredTokens) = secrets().put(tokensKey(accountKey), json.encodeToString(tokens))

    /** Another value of the account, e.g. the Drive folder id. */
    fun extra(accountKey: String, name: String): String? = secrets().get("sync_${name}_$accountKey")

    fun putExtra(accountKey: String, name: String, value: String?) {
        val key = "sync_${name}_$accountKey"
        if (value == null) secrets().remove(key) else secrets().put(key, value)
    }

    /** Deletes the tokens and the given extras of the account. */
    fun remove(accountKey: String, extras: List<String> = emptyList()) {
        secrets().remove(tokensKey(accountKey))
        extras.forEach { secrets().remove("sync_${it}_$accountKey") }
    }

    private fun tokensKey(accountKey: String) = "sync_tokens_$accountKey"

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

/** Access tokens for API calls. */
interface TokenSource {
    /** A token that should still work; renewed first if it ran out. */
    suspend fun accessToken(): String

    /** The server refused [rejected]: get a new token (refresh or silent login). Throws a [SyncException] if it can't. */
    suspend fun refresh(rejected: String): String
}

/** One fixed token, e.g. right after the login; it can't be renewed. */
class FixedTokenSource(private val token: String) : TokenSource {
    override suspend fun accessToken(): String = token
    override suspend fun refresh(rejected: String): String = throw SyncException.AuthExpired()
}

/**
 * Tokens of a saved account, renewed with [renew] a minute before they run out or when the server
 * refuses them. One renewal at a time; the new tokens are saved right away (a refresh token can change).
 */
class StoredTokenSource(
    private val store: TokenStore,
    private val accountKey: String,
    private val nowMillis: () -> Long,
    private val renew: suspend (StoredTokens) -> CloudGrant,
) : TokenSource {
    private val mutex = Mutex()

    override suspend fun accessToken(): String = mutex.withLock {
        val tokens = store.load(accountKey) ?: throw notLoggedIn()
        if (tokens.expiresAt - EARLY_MILLIS > nowMillis()) tokens.accessToken else renewLocked(tokens)
    }

    override suspend fun refresh(rejected: String): String = mutex.withLock {
        val tokens = store.load(accountKey) ?: throw notLoggedIn()
        // Another call renewed it meanwhile.
        if (tokens.accessToken != rejected && tokens.expiresAt - EARLY_MILLIS > nowMillis()) tokens.accessToken
        else renewLocked(tokens)
    }

    private suspend fun renewLocked(tokens: StoredTokens): String {
        val grant = renew(tokens)
        store.save(
            accountKey,
            tokens.copy(
                accessToken = grant.accessToken,
                // Google keeps the old refresh token; Microsoft sends a new one each time.
                refreshToken = grant.refreshToken ?: tokens.refreshToken,
                expiresAt = grant.expiresAt,
            ),
        )
        return grant.accessToken
    }

    private fun notLoggedIn() = SyncException.NoPermission("Please log in again")

    private companion object {
        const val EARLY_MILLIS = 60_000L
    }
}

/**
 * How one cloud logs in on this platform: the browser login with PKCE ([PkceCloudAuth]), or a platform
 * sign-in (Google's AuthorizationClient on Android, Google Identity Services on the web).
 */
interface CloudAuth {
    /** `false` where this cloud isn't set up (no client id) or can't log in. */
    val isSupported: Boolean

    /** Gets ready ahead of a tap, e.g. loads a login script, so a later login popup isn't blocked. */
    suspend fun prepare() {}

    /** Shows the login (needs a tap). [loginHint] picks the account. `null` = cancelled. */
    suspend fun signIn(loginHint: String? = null): CloudGrant?

    /** The access tokens of a saved account. */
    fun tokens(accountKey: String): TokenSource
}

/** A [CloudAuth] that keeps tokens in a [TokenStore]; subclasses say how to renew them. */
abstract class StoredCloudAuth(protected val store: TokenStore, protected val nowMillis: () -> Long) : CloudAuth {

    fun save(accountKey: String, grant: CloudGrant, loginHint: String?) =
        store.save(accountKey, StoredTokens(grant.accessToken, grant.refreshToken, grant.expiresAt, loginHint))

    fun hasTokens(accountKey: String): Boolean = store.load(accountKey) != null

    fun loginHint(accountKey: String): String? = store.load(accountKey)?.loginHint

    override fun tokens(accountKey: String): TokenSource = StoredTokenSource(store, accountKey, nowMillis) { renew(it) }

    /** New tokens without the user: a refresh, or a silent login. Throws [SyncException.NoPermission] if a tap is needed. */
    protected abstract suspend fun renew(tokens: StoredTokens): CloudGrant
}

/**
 * The browser login with PKCE and refresh tokens: Microsoft everywhere, Google on iOS and desktop.
 * [client] is `null` when the cloud isn't set up on this platform.
 */
class PkceCloudAuth(
    private val endpoints: OAuthEndpoints,
    private val client: OAuthClient?,
    private val scopes: String,
    private val launcher: () -> OAuthLauncher,
    private val http: () -> HttpClient,
    store: TokenStore,
    /** Extra login page parameters, e.g. Google's "access_type=offline". */
    private val extraParams: Map<String, String> = emptyMap(),
    /** Microsoft wants the scopes again on refresh; Google doesn't. */
    private val scopesOnRefresh: Boolean = false,
    nowMillis: () -> Long = SystemClock::nowMillis,
) : StoredCloudAuth(store, nowMillis) {

    override val isSupported: Boolean get() = client != null && launcher().isSupported

    override suspend fun signIn(loginHint: String?): CloudGrant? {
        val client = client ?: return null
        val verifier = Pkce.newVerifier()
        val state = Pkce.newState()
        val response = launcher().authorize(client.redirectUri) { redirectUri ->
            buildUrl(
                endpoints.authorize,
                buildMap {
                    put("client_id", client.clientId)
                    put("response_type", "code")
                    put("redirect_uri", redirectUri)
                    put("scope", scopes)
                    put("state", state)
                    put("code_challenge", Pkce.challenge(verifier))
                    put("code_challenge_method", "S256")
                    if (loginHint != null) put("login_hint", loginHint) else put("prompt", "select_account")
                    putAll(extraParams)
                },
            )
        } ?: return null
        val code = codeFrom(response, state) ?: return null
        val tokens = tokenClient(client).exchange(code, verifier, response.redirectUri)
        return tokens.toGrant()
    }

    override suspend fun renew(tokens: StoredTokens): CloudGrant {
        val client = client ?: throw SyncException.NoPermission("Please log in again")
        val refreshToken = tokens.refreshToken ?: throw SyncException.NoPermission("Please log in again")
        return tokenClient(client).refresh(refreshToken, scopes.takeIf { scopesOnRefresh }).toGrant()
    }

    private fun tokenClient(client: OAuthClient) = OAuthTokenClient(http(), endpoints, client)

    private fun TokenResponse.toGrant() =
        CloudGrant(accessToken ?: throw SyncException.Other("The login failed"), refreshToken, nowMillis() + expiresIn * 1000)
}

/**
 * The code from a login redirect, after checking its state. `null` when the user said no;
 * other errors and a wrong state throw.
 */
fun codeFrom(response: OAuthResponse, expectedState: String): String? {
    val params = response.params
    if (params["state"] != expectedState) throw SyncException.Other("The login answer didn't match, please try again")
    params["error"]?.let { error ->
        if (error == "access_denied") return null
        throw SyncException.Other(params["error_description"] ?: "The login failed ($error)")
    }
    return params["code"]
}
