package tech.hookin.challengor.data.sync.auth

import kotlinx.coroutines.suspendCancellableCoroutine
import tech.hookin.challengor.data.provideSettings
import kotlin.coroutines.resume

/** localStorage, like the other settings (weaker than a keychain, see [SettingsSecretStore]). */
actual fun provideSecretStore(): SecretStore = SettingsSecretStore(provideSettings())

actual fun provideOAuthLauncher(): OAuthLauncher = WebOAuthLauncher

/**
 * Logins in a popup. The login redirects to "oauth-callback.html" next to the app (same origin), which
 * sends its URL back with postMessage (checked against this page's origin) or a BroadcastChannel and
 * closes. The popup must open right inside a tap, or the browser blocks it. Closing the popup = cancelled.
 */
object WebOAuthLauncher : OAuthLauncher {
    override val isSupported = true

    override suspend fun authorize(redirectUri: String, urlFor: (redirectUri: String) -> String): OAuthResponse? {
        val url = urlFor(redirectUri)
        return suspendCancellableCoroutine { cont ->
            openOAuthPopup(url) { redirect ->
                if (cont.isActive) cont.resume(redirect?.takeIf { it.startsWith(redirectUri) }?.let { OAuthResponse(redirectUri, queryOf(it)) })
            }
        }
    }
}

/** Opens [url] in a popup and calls [onDone] once with the callback page's URL, or `null` if it was closed or blocked. */
private fun openOAuthPopup(url: String, onDone: (String?) -> Unit): Unit = js(
    """(function () {
        var popup = window.open(url, 'challengor-oauth', 'popup=yes,width=520,height=700');
        if (!popup) { onDone(null); return; }
        var done = false;
        var channel = (typeof BroadcastChannel !== 'undefined') ? new BroadcastChannel('challengor-oauth') : null;
        var timer = null;
        function finish(value) {
            if (done) return;
            done = true;
            window.removeEventListener('message', onMessage);
            if (channel) channel.close();
            if (timer) clearInterval(timer);
            try { if (!popup.closed) popup.close(); } catch (e) {}
            onDone(value);
        }
        function accept(data) {
            if (data && data.type === 'challengor-oauth' && typeof data.url === 'string') finish(data.url);
        }
        function onMessage(event) {
            if (event.origin !== window.location.origin) return;
            accept(event.data);
        }
        window.addEventListener('message', onMessage);
        if (channel) channel.onmessage = function (event) { accept(event.data); };
        timer = setInterval(function () {
            var closed = true;
            try { closed = popup.closed; } catch (e) {}
            // A short grace time for a message sent just before closing.
            if (closed) setTimeout(function () { finish(null); }, 1000);
        }, 500);
    })()""",
)
