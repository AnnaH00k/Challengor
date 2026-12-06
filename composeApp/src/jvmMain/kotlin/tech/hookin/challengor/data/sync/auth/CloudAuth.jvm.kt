package tech.hookin.challengor.data.sync.auth

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import tech.hookin.challengor.data.provideSettings
import java.awt.Desktop
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI

/** Desktop secrets in java.util.prefs, like the other settings (weaker than a keychain, see [SettingsSecretStore]). */
actual fun provideSecretStore(): SecretStore = SettingsSecretStore(provideSettings())

actual fun provideOAuthLauncher(): OAuthLauncher = DesktopOAuthLauncher

/**
 * Opens the login in the system browser and waits for the redirect on a one-shot HTTP server on
 * 127.0.0.1 with a free port (RFC 8252 loopback redirect). Gives up after 10 minutes, since closing
 * the browser tab can't be noticed.
 */
object DesktopOAuthLauncher : OAuthLauncher {
    override val isSupported: Boolean by lazy {
        runCatching { Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE) }.getOrDefault(false)
    }

    override suspend fun authorize(redirectUri: String, urlFor: (redirectUri: String) -> String): OAuthResponse? {
        val answer = CompletableDeferred<Map<String, String>>()
        val server = withContext(Dispatchers.IO) {
            HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0)
        }
        val finalUri = "${redirectUri.trimEnd('/')}:${server.address.port}/"
        server.createContext("/") { exchange ->
            val params = parseQuery(exchange.requestURI.rawQuery.orEmpty())
            if ("code" in params || "error" in params) {
                exchange.reply(200, "You are logged in. You can close this tab and go back to Challengor.")
                answer.complete(params)
            } else {
                exchange.reply(404, "Not found")
            }
        }
        server.start()
        return try {
            withContext(Dispatchers.IO) { Desktop.getDesktop().browse(URI(urlFor(finalUri))) }
            withTimeoutOrNull(TIMEOUT_MILLIS) { answer.await() }?.let { OAuthResponse(finalUri, it) }
        } finally {
            server.stop(0)
        }
    }

    private fun HttpExchange.reply(code: Int, text: String) {
        val html = "<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>Challengor</title></head>" +
            "<body style=\"font-family:sans-serif;padding:2em\"><p>$text</p></body></html>"
        val bytes = html.encodeToByteArray()
        responseHeaders.add("Content-Type", "text/html; charset=utf-8")
        sendResponseHeaders(code, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    private const val TIMEOUT_MILLIS = 10 * 60_000L
}
