package tech.hookin.challengor.data.sync.cloud

import io.ktor.client.HttpClient
import io.ktor.client.engine.java.Java
import tech.hookin.challengor.data.sync.auth.OAuthClient
import tech.hookin.challengor.data.sync.auth.OAuthLauncher
import tech.hookin.challengor.data.sync.auth.StoredCloudAuth
import tech.hookin.challengor.data.sync.auth.SyncCloudConfig
import tech.hookin.challengor.data.sync.auth.TokenStore

// Desktop: both clouds log in in the system browser and redirect to a one-shot server on this computer.

actual fun cloudHttpClient(): HttpClient = HttpClient(Java) { cloudDefaults() }

/** Entra's "Mobile and desktop" platform allows any port on http://localhost. */
actual fun microsoftRedirectUri(): String = "http://localhost"

/** Google's desktop client: PKCE plus its non-secret "client secret", loopback redirect. */
actual fun platformGoogleAuth(store: TokenStore, http: () -> HttpClient, launcher: () -> OAuthLauncher): StoredCloudAuth =
    GoogleLogin.pkceAuth(
        client = SyncCloudConfig.googleDesktopClientId.ifBlank { null }?.let {
            OAuthClient(it, "http://127.0.0.1", SyncCloudConfig.googleDesktopClientSecret.ifBlank { null })
        },
        store = store,
        http = http,
        launcher = launcher,
    )
