package tech.hookin.challengor.data.sync.cloud

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import tech.hookin.challengor.data.sync.auth.OAuthClient
import tech.hookin.challengor.data.sync.auth.OAuthLauncher
import tech.hookin.challengor.data.sync.auth.StoredCloudAuth
import tech.hookin.challengor.data.sync.auth.SyncCloudConfig
import tech.hookin.challengor.data.sync.auth.TokenStore

// iOS: both clouds log in in ASWebAuthenticationSession with a custom-scheme redirect.

actual fun cloudHttpClient(): HttpClient = HttpClient(Darwin) { cloudDefaults() }

/** Registered in Entra as the iOS/macOS redirect (bundle id tech.hookin.challengor). */
actual fun microsoftRedirectUri(): String = "msauth.tech.hookin.challengor://auth"

/** Google's iOS client: PKCE, redirect to the reversed client id scheme. */
actual fun platformGoogleAuth(store: TokenStore, http: () -> HttpClient, launcher: () -> OAuthLauncher): StoredCloudAuth =
    GoogleLogin.pkceAuth(
        client = SyncCloudConfig.googleIosClientId.ifBlank { null }?.let { OAuthClient(it, "${reversedClientId(it)}:/oauth2redirect") },
        store = store,
        http = http,
        launcher = launcher,
    )

/** "123-abc.apps.googleusercontent.com" → "com.googleusercontent.apps.123-abc". */
internal fun reversedClientId(clientId: String): String = clientId.split('.').reversed().joinToString(".")
