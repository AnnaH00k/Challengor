package tech.hookin.challengor.data.sync.cloud

import android.accounts.Account
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Base64
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.http.encodeURLParameter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import tech.hookin.challengor.data.SystemClock
import tech.hookin.challengor.data.appContext
import tech.hookin.challengor.data.sync.SyncException
import tech.hookin.challengor.data.sync.auth.CloudGrant
import tech.hookin.challengor.data.sync.auth.OAuthActivity
import tech.hookin.challengor.data.sync.auth.OAuthLauncher
import tech.hookin.challengor.data.sync.auth.StoredCloudAuth
import tech.hookin.challengor.data.sync.auth.StoredTokens
import tech.hookin.challengor.data.sync.auth.SyncCloudConfig
import tech.hookin.challengor.data.sync.auth.TokenStore
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// Android: Microsoft logs in in a Custom Tab with its msauth:// redirect; Google through Play services
// (Google doesn't allow custom schemes for new Android OAuth clients).

actual fun cloudHttpClient(): HttpClient = HttpClient(OkHttp) { cloudDefaults() }

/**
 * Entra's Android redirect: msauth://<package>/<signature hash>, registered with the package name and
 * the SHA-1 of the signing key (debug and release differ). Caught by OAuthRedirectActivity (AndroidManifest.xml).
 */
actual fun microsoftRedirectUri(): String {
    val context = appContext()
    return "msauth://${context.packageName}/${signatureHash(context).encodeURLParameter()}"
}

/** base64(SHA-1(signing certificate)), the "signature hash" Entra asks for. */
@Suppress("DEPRECATION")
private fun signatureHash(context: Context): String {
    val pm = context.packageManager
    val cert = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val info = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
        info?.apkContentsSigners?.firstOrNull()?.toByteArray()
    } else {
        pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()?.toByteArray()
    } ?: return ""
    return Base64.encodeToString(MessageDigest.getInstance("SHA-1").digest(cert), Base64.NO_WRAP)
}

actual fun platformGoogleAuth(store: TokenStore, http: () -> HttpClient, launcher: () -> OAuthLauncher): StoredCloudAuth =
    GoogleAndroidAuth(store)

/**
 * Google Drive on Android through Play services' AuthorizationClient (scope drive.file). It gives access
 * tokens only, no refresh token; an expired token is replaced by a silent authorize for the same account.
 * If Google wants the user again, that is [SyncException.NoPermission] and "Sync now" shows the sheet.
 * Google matches the app by package name and signing SHA-1, so no client id is needed here.
 */
class GoogleAndroidAuth(store: TokenStore) : StoredCloudAuth(store, SystemClock::nowMillis) {
    override val isSupported: Boolean get() = SyncCloudConfig.googleAndroidEnabled

    override suspend fun signIn(loginHint: String?): CloudGrant? {
        val client = Identity.getAuthorizationClient(appContext())
        val first = authorize(loginHint)
        val result = if (first.hasResolution()) {
            val sender = first.pendingIntent?.intentSender ?: return null
            val data = OAuthActivity.resolve(appContext(), sender) ?: return null
            try {
                client.getAuthorizationResultFromIntent(data)
            } catch (_: ApiException) {
                return null
            }
        } else {
            first
        }
        return result.toGrant()
    }

    override suspend fun renew(tokens: StoredTokens): CloudGrant {
        // Play services caches tokens; drop the old one so a fresh one comes back.
        withContext(Dispatchers.IO) { runCatching { GoogleAuthUtil.clearToken(appContext(), tokens.accessToken) } }
        val result = authorize(tokens.loginHint)
        if (result.hasResolution()) throw SyncException.NoPermission("Please allow Google Drive again")
        return result.toGrant() ?: throw SyncException.NoPermission("Please allow Google Drive again")
    }

    private suspend fun authorize(loginHint: String?): AuthorizationResult {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(GoogleLogin.SCOPE_DRIVE_FILE)))
            .apply { if (loginHint != null) setAccount(Account(loginHint, "com.google")) }
            .build()
        return try {
            Identity.getAuthorizationClient(appContext()).authorize(request).await()
        } catch (e: CancellationException) {
            throw e
        } catch (e: ApiException) {
            if (e.statusCode == CommonStatusCodes.NETWORK_ERROR) throw SyncException.Offline(e)
            throw SyncException.NoPermission("Please allow Google Drive again", e)
        }
    }

    private fun AuthorizationResult.toGrant(): CloudGrant? {
        val token = accessToken ?: return null
        // Google's access tokens last an hour; the result doesn't say, so renew a little early.
        return CloudGrant(token, null, nowMillis() + TOKEN_MILLIS)
    }

    private companion object {
        const val TOKEN_MILLIS = 50 * 60_000L
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnSuccessListener { cont.resume(it) }
    addOnFailureListener { cont.resumeWithException(it) }
    addOnCanceledListener { cont.cancel() }
}
