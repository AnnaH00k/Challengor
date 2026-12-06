package tech.hookin.challengor.data.sync.cloud

import io.ktor.client.HttpClient
import tech.hookin.challengor.data.sync.SyncConnector
import tech.hookin.challengor.data.sync.SyncProviderKind
import tech.hookin.challengor.data.sync.auth.OAuthClient
import tech.hookin.challengor.data.sync.auth.OAuthEndpoints
import tech.hookin.challengor.data.sync.auth.OAuthLauncher
import tech.hookin.challengor.data.sync.auth.PkceCloudAuth
import tech.hookin.challengor.data.sync.auth.StoredCloudAuth
import tech.hookin.challengor.data.sync.auth.SyncCloudConfig
import tech.hookin.challengor.data.sync.auth.TokenStore
import tech.hookin.challengor.data.sync.auth.provideOAuthLauncher
import tech.hookin.challengor.data.sync.auth.provideSecretStore

/**
 * The OneDrive and Google Drive providers and connect buttons of this platform, built once and shared
 * by [tech.hookin.challengor.data.sync.provideSyncProviders] and
 * [tech.hookin.challengor.data.sync.rememberSyncConnectors]. Nothing touches the platform until first use.
 * A cloud without a client id in sync.properties reports `isSupported = false` and is hidden.
 */
object CloudSync {
    val http: HttpClient by lazy { cloudHttpClient() }
    private val secrets by lazy { provideSecretStore() }
    private val launcher by lazy { provideOAuthLauncher() }
    val store = TokenStore { secrets }

    val oneDrive: CloudSyncProvider by lazy {
        val auth = PkceCloudAuth(
            endpoints = MicrosoftLogin.endpoints,
            client = SyncCloudConfig.msClientId.ifBlank { null }?.let { OAuthClient(it, microsoftRedirectUri()) },
            scopes = MicrosoftLogin.SCOPES,
            launcher = { launcher },
            http = { http },
            store = store,
            scopesOnRefresh = true,
        )
        CloudSyncProvider(SyncProviderKind.ONEDRIVE, "OneDrive", auth, OneDriveApi, store) { http }
    }

    val googleDrive: CloudSyncProvider by lazy {
        val auth = platformGoogleAuth(store, { http }, { launcher })
        CloudSyncProvider(SyncProviderKind.GOOGLE_DRIVE, "Google Drive", auth, GoogleDriveApi(store), store) { http }
    }

    val oneDriveConnector: SyncConnector by lazy { CloudSyncConnector(oneDrive, "Connect OneDrive") }

    val googleDriveConnector: SyncConnector by lazy { CloudSyncConnector(googleDrive, "Connect Google Drive") }
}

/** Microsoft identity platform, "common": personal and work or school accounts. */
object MicrosoftLogin {
    val endpoints = OAuthEndpoints(
        authorize = "https://login.microsoftonline.com/common/oauth2/v2.0/authorize",
        token = "https://login.microsoftonline.com/common/oauth2/v2.0/token",
    )

    /** Only the app's own OneDrive folder, the user's name and email, and a refresh token. */
    const val SCOPES = "Files.ReadWrite.AppFolder User.Read offline_access"
}

/** Google OAuth 2.0. */
object GoogleLogin {
    val endpoints = OAuthEndpoints(
        authorize = "https://accounts.google.com/o/oauth2/v2/auth",
        token = "https://oauth2.googleapis.com/token",
    )

    /** Only files and folders the app made (non-sensitive scope). */
    const val SCOPE_DRIVE_FILE = "https://www.googleapis.com/auth/drive.file"

    /** The browser login with PKCE, for iOS and desktop. */
    fun pkceAuth(client: OAuthClient?, store: TokenStore, http: () -> HttpClient, launcher: () -> OAuthLauncher) =
        PkceCloudAuth(GoogleLogin.endpoints, client, SCOPE_DRIVE_FILE, launcher, http, store)
}

/** Microsoft's redirect URI on this platform (a custom scheme, a loopback, or the web callback page). */
expect fun microsoftRedirectUri(): String

/** How Google logs in on this platform: PKCE on iOS and desktop, AuthorizationClient on Android, GIS on the web. */
expect fun platformGoogleAuth(
    store: TokenStore,
    http: () -> HttpClient,
    launcher: () -> OAuthLauncher,
): StoredCloudAuth
