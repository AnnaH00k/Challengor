package tech.hookin.challengor.data.sync.auth

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AuthenticationServices.ASPresentationAnchor
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.UIKit.UIApplication
import platform.UIKit.UIWindow
import platform.darwin.NSObject
import kotlin.coroutines.resume

actual fun provideSecretStore(): SecretStore = KeychainSecretStore()

actual fun provideOAuthLauncher(): OAuthLauncher = IosOAuthLauncher

/**
 * Secrets in the iOS Keychain (generic passwords of service "tech.hookin.challengor.sync"), readable
 * after the first unlock and never moved to another device.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class KeychainSecretStore(private val service: String = "tech.hookin.challengor.sync") : SecretStore {

    override fun get(key: String): String? = memScoped {
        val query = query(key)
        CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
        CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
        val result = alloc<CFTypeRefVar>()
        val status = SecItemCopyMatching(query, result.ptr)
        CFRelease(query)
        if (status != errSecSuccess) return@memScoped null
        val data = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
        NSString.create(data = data, encoding = NSUTF8StringEncoding)?.toString()
    }

    override fun put(key: String, value: String) {
        remove(key)
        val data = value.toNSData() ?: return
        val query = query(key)
        val dataRef = CFBridgingRetain(data)
        CFDictionaryAddValue(query, kSecValueData, dataRef)
        CFDictionaryAddValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
        SecItemAdd(query, null)
        CFRelease(dataRef)
        CFRelease(query)
    }

    override fun remove(key: String) {
        val query = query(key)
        SecItemDelete(query)
        CFRelease(query)
    }

    /** A new dictionary {class: generic password, service, account: [key]}; the caller releases it. */
    private fun query(key: String): CFMutableDictionaryRef? {
        val dict = CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        CFDictionaryAddValue(dict, kSecClass, kSecClassGenericPassword)
        val serviceRef: CFTypeRef? = CFBridgingRetain(NSString.create(string = service))
        val accountRef: CFTypeRef? = CFBridgingRetain(NSString.create(string = key))
        CFDictionaryAddValue(dict, kSecAttrService, serviceRef)
        CFDictionaryAddValue(dict, kSecAttrAccount, accountRef)
        // The dictionary retains its values.
        CFRelease(serviceRef)
        CFRelease(accountRef)
        return dict
    }

    private fun String.toNSData(): NSData? = NSString.create(string = this).dataUsingEncoding(NSUTF8StringEncoding)
}

/** Logins in ASWebAuthenticationSession, which catches the custom-scheme redirect itself. */
object IosOAuthLauncher : OAuthLauncher {
    override val isSupported = true

    /** Kept while a login runs; the session only holds it weakly. */
    private var anchor: AnchorProvider? = null

    override suspend fun authorize(redirectUri: String, urlFor: (redirectUri: String) -> String): OAuthResponse? =
        withContext(Dispatchers.Main) {
            val url = NSURL.URLWithString(urlFor(redirectUri)) ?: return@withContext null
            val scheme = redirectUri.substringBefore(':')
            suspendCancellableCoroutine { cont ->
                val session = ASWebAuthenticationSession(uRL = url, callbackURLScheme = scheme) { callback, _ ->
                    anchor = null
                    val answer = callback?.absoluteString?.let { OAuthResponse(redirectUri, queryOf(it)) }
                    if (cont.isActive) cont.resume(answer)
                }
                val provider = AnchorProvider()
                anchor = provider
                session.presentationContextProvider = provider
                session.prefersEphemeralWebBrowserSession = false
                if (!session.start()) {
                    anchor = null
                    cont.resume(null)
                }
                cont.invokeOnCancellation { session.cancel() }
            }
        }

    private class AnchorProvider : NSObject(), ASWebAuthenticationPresentationContextProvidingProtocol {
        override fun presentationAnchorForWebAuthenticationSession(session: ASWebAuthenticationSession): ASPresentationAnchor =
            UIApplication.sharedApplication.keyWindow ?: UIWindow()
    }
}
