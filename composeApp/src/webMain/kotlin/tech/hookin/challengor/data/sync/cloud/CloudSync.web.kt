package tech.hookin.challengor.data.sync.cloud

import io.ktor.client.HttpClient
import io.ktor.client.engine.js.Js
import kotlinx.browser.window
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import tech.hookin.challengor.data.SystemClock
import tech.hookin.challengor.data.sync.SyncException
import tech.hookin.challengor.data.sync.auth.CloudGrant
import tech.hookin.challengor.data.sync.auth.OAuthLauncher
import tech.hookin.challengor.data.sync.auth.StoredCloudAuth
import tech.hookin.challengor.data.sync.auth.StoredTokens
import tech.hookin.challengor.data.sync.auth.SyncCloudConfig
import tech.hookin.challengor.data.sync.auth.TokenStore
import kotlin.coroutines.resume

// Web: Microsoft logs in in a popup (SPA redirect to oauth-callback.html, PKCE); Google through
// Google Identity Services, which gives access tokens only.

actual fun cloudHttpClient(): HttpClient = HttpClient(Js) { cloudDefaults() }

/** "oauth-callback.html" next to the app, e.g. https://example.com/app/oauth-callback.html; registered in Entra as an SPA redirect. */
actual fun microsoftRedirectUri(): String {
    val location = window.location
    return location.origin + location.pathname.substringBeforeLast('/') + "/oauth-callback.html"
}

actual fun platformGoogleAuth(store: TokenStore, http: () -> HttpClient, launcher: () -> OAuthLauncher): StoredCloudAuth =
    GoogleWebAuth(store)

/**
 * Google Drive in the browser through Google Identity Services' token client (scope drive.file). There
 * is no refresh token: when the hour-long token runs out, the status asks for a tap and "Sync now"
 * shows Google's popup again (usually it closes by itself). Browsers block that popup without a tap.
 */
class GoogleWebAuth(store: TokenStore) : StoredCloudAuth(store, SystemClock::nowMillis) {
    override val isSupported: Boolean get() = SyncCloudConfig.googleWebClientId.isNotBlank()

    override suspend fun prepare() {
        loadGoogleScript()
    }

    override suspend fun signIn(loginHint: String?): CloudGrant? {
        // Loaded ahead by prepare(); loading it here would make the browser block the popup.
        if (!loadGoogleScript()) throw SyncException.Offline()
        return suspendCancellableCoroutine { cont ->
            requestGoogleToken(SyncCloudConfig.googleWebClientId, GoogleLogin.SCOPE_DRIVE_FILE, loginHint.orEmpty()) { token, seconds, _ ->
                if (!cont.isActive) return@requestGoogleToken
                cont.resume(token?.let { CloudGrant(it, null, nowMillis() + seconds.toLong() * 1000 - EARLY_MILLIS) })
            }
        }
    }

    override suspend fun renew(tokens: StoredTokens): CloudGrant =
        throw SyncException.NoPermission("Tap Sync now to allow Google Drive again")

    private companion object {
        const val EARLY_MILLIS = 5 * 60_000L
    }
}

private var googleScript: CompletableDeferred<Boolean>? = null

/** Loads https://accounts.google.com/gsi/client once; `false` if it can't be loaded (offline, blocked). */
private suspend fun loadGoogleScript(): Boolean {
    googleScript?.let { return it.await() }
    val loading = CompletableDeferred<Boolean>()
    googleScript = loading
    loadScript("https://accounts.google.com/gsi/client") { ok ->
        if (!ok) googleScript = null
        loading.complete(ok)
    }
    return loading.await()
}

private fun loadScript(src: String, onDone: (Boolean) -> Unit): Unit = js(
    """(function () {
        if (window.google && window.google.accounts && window.google.accounts.oauth2) { onDone(true); return; }
        var script = document.createElement('script');
        script.src = src;
        script.async = true;
        script.onload = function () { onDone(!!(window.google && window.google.accounts && window.google.accounts.oauth2)); };
        script.onerror = function () { script.remove(); onDone(false); };
        document.head.appendChild(script);
    })()""",
)

/**
 * Asks Google for an access token in its popup. [onDone] gets the token and its lifetime in seconds,
 * or `null` and an error ("popup_closed", "popup_failed_to_open", "scope" if drive.file wasn't granted).
 */
private fun requestGoogleToken(clientId: String, scope: String, hint: String, onDone: (String?, Int, String?) -> Unit): Unit = js(
    """(function () {
        try {
            var client = google.accounts.oauth2.initTokenClient({
                client_id: clientId,
                scope: scope,
                login_hint: hint || undefined,
                prompt: '',
                callback: function (response) {
                    if (!response || !response.access_token) { onDone(null, 0, (response && response.error) || 'failed'); return; }
                    if (!google.accounts.oauth2.hasGrantedAllScopes(response, scope)) { onDone(null, 0, 'scope'); return; }
                    onDone(response.access_token, Number(response.expires_in) || 3600, null);
                },
                error_callback: function (error) { onDone(null, 0, (error && error.type) || 'failed'); }
            });
            client.requestAccessToken();
        } catch (e) {
            onDone(null, 0, 'unavailable');
        }
    })()""",
)
