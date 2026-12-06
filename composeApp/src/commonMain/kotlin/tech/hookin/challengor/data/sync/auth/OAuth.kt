package tech.hookin.challengor.data.sync.auth

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.submitForm
import io.ktor.http.Parameters
import io.ktor.http.decodeURLQueryComponent
import io.ktor.http.encodeURLParameter
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import tech.hookin.challengor.data.sync.SyncException

/** Where a login provider's OAuth pages live. */
data class OAuthEndpoints(val authorize: String, val token: String)

/**
 * One registered OAuth client on this platform. Public clients only (no real secret): [clientSecret] is
 * only set for Google's desktop clients, where Google calls it a secret but it isn't one.
 * A loopback [redirectUri] ("http://localhost" or "http://127.0.0.1") gets a free port from the launcher.
 */
data class OAuthClient(val clientId: String, val redirectUri: String, val clientSecret: String? = null)

/** The redirect the login page sent back: the redirect URI that was used and its query parameters. */
data class OAuthResponse(val redirectUri: String, val params: Map<String, String>)

/**
 * Opens a login page and waits for its redirect: a Custom Tab on Android, ASWebAuthenticationSession on
 * iOS, the browser plus a loopback server on desktop, a popup on the web.
 */
interface OAuthLauncher {
    /** `false` where no login page can be opened. */
    val isSupported: Boolean

    /**
     * Opens the page that [urlFor] builds for the final redirect URI (for a loopback [redirectUri], with
     * the port added) and returns the redirect's parameters, or `null` if the user closed the page.
     */
    suspend fun authorize(redirectUri: String, urlFor: (redirectUri: String) -> String): OAuthResponse?
}

/** Where no login page can be opened. */
object NoOAuthLauncher : OAuthLauncher {
    override val isSupported = false
    override suspend fun authorize(redirectUri: String, urlFor: (redirectUri: String) -> String): OAuthResponse? = null
}

/** This platform's login page opener; none of them needs the composition (Android uses the app context). */
expect fun provideOAuthLauncher(): OAuthLauncher

/** [provideOAuthLauncher], for composables. */
@Composable
fun rememberOAuthLauncher(): OAuthLauncher = remember { provideOAuthLauncher() }

/** Is [uri] a loopback redirect that needs a port? */
fun isLoopback(uri: String): Boolean = uri.startsWith("http://localhost") || uri.startsWith("http://127.0.0.1")

/** [base] plus the URL-encoded [params]. */
fun buildUrl(base: String, params: Map<String, String>): String =
    base + (if ('?' in base) "&" else "?") +
        params.entries.joinToString("&") { (key, value) -> "${key.encodeURLParameter()}=${value.encodeURLParameter()}" }

/** The parameters of a query string ("a=1&b=2", with or without a leading "?"). */
fun parseQuery(query: String): Map<String, String> =
    query.removePrefix("?").split('&').filter { it.isNotEmpty() }.associate { part ->
        val key = part.substringBefore('=')
        val value = part.substringAfter('=', "")
        decodeQueryPart(key) to decodeQueryPart(value)
    }

/** The query parameters of a full redirect URL; the fragment is ignored. */
fun queryOf(url: String): Map<String, String> = parseQuery(url.substringBefore('#').substringAfter('?', ""))

private fun decodeQueryPart(text: String): String =
    runCatching { text.decodeURLQueryComponent(plusIsSpace = true) }.getOrDefault(text)

/** A token endpoint answer (RFC 6749 §5). */
@Serializable
data class TokenResponse(
    @SerialName("access_token") val accessToken: String? = null,
    @SerialName("refresh_token") val refreshToken: String? = null,
    @SerialName("expires_in") val expiresIn: Long = 3600,
    val error: String? = null,
    @SerialName("error_description") val errorDescription: String? = null,
)

/**
 * The code exchange and token refresh: plain form POSTs to the token endpoint, no secret (PKCE).
 * A refused refresh (e.g. "invalid_grant": the login was revoked or ran out) is a
 * [SyncException.NoPermission], since logging in again with a tap fixes it.
 */
class OAuthTokenClient(
    private val http: HttpClient,
    private val endpoints: OAuthEndpoints,
    private val client: OAuthClient,
) {
    suspend fun exchange(code: String, codeVerifier: String, redirectUri: String): TokenResponse = post(
        mapOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "redirect_uri" to redirectUri,
            "code_verifier" to codeVerifier,
        ),
        refresh = false,
    )

    suspend fun refresh(refreshToken: String, scope: String? = null): TokenResponse = post(
        buildMap {
            put("grant_type", "refresh_token")
            put("refresh_token", refreshToken)
            if (scope != null) put("scope", scope)
        },
        refresh = true,
    )

    private suspend fun post(fields: Map<String, String>, refresh: Boolean): TokenResponse {
        val response = try {
            http.submitForm(
                url = endpoints.token,
                formParameters = Parameters.build {
                    append("client_id", client.clientId)
                    client.clientSecret?.takeIf { it.isNotEmpty() }?.let { append("client_secret", it) }
                    fields.forEach { (key, value) -> append(key, value) }
                },
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw SyncException.Offline(e)
        }
        val body = try {
            response.body<TokenResponse>()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            TokenResponse(error = "bad_response")
        }
        if (response.status.isSuccess() && body.accessToken != null) return body
        val code = response.status.value
        if (code == 429 || code >= 500) throw SyncException.Other("The login server is busy, trying again later")
        if (refresh) throw SyncException.NoPermission("Please log in again")
        throw SyncException.Other(body.errorDescription ?: body.error ?: "The login failed")
    }
}
