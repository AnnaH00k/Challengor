package tech.hookin.challengor.ui.components

import platform.UIKit.UIView

/**
 * Implemented in Swift (`iosApp/iosApp/Ads.swift`), since the Google Mobile Ads and UMP SDKs come
 * as Swift packages Kotlin can't link against. Registered with [setUpAds] at app start.
 * Calls come from the main thread; callbacks must be called on the main thread.
 */
interface AdsBridge {
    /**
     * Requests consent info (UMP), shows the consent form if needed, then asks for tracking
     * permission and starts the Mobile Ads SDK if ads may be requested. Calls [onDone] at the end.
     * [debugGeographyEea] pretends the device is in the EEA (debug builds only).
     */
    fun gatherConsent(debugGeographyEea: Boolean, onDone: () -> Unit)

    fun canRequestAds(): Boolean

    fun privacyOptionsRequired(): Boolean

    /** Shows UMP's privacy options form; [onDone] once it's closed. */
    fun showPrivacyOptions(onDone: () -> Unit)

    /** A banner view of [width] × [height] points that loads itself once it's on screen. */
    fun makeBanner(unitId: String, width: Double, height: Double, onFailed: () -> Unit): UIView

    /** Loads a rewarded ad and keeps it until [presentRewarded]. */
    fun loadRewarded(unitId: String, onLoaded: () -> Unit, onFailed: () -> Unit)

    /** Shows the loaded rewarded ad; exactly one of the three callbacks follows. */
    fun presentRewarded(onRewarded: () -> Unit, onDismissed: () -> Unit, onFailed: () -> Unit)

    /** Drops a loaded rewarded ad that won't be shown. */
    fun discardRewarded()
}

internal var iosAdsBridge: AdsBridge? = null
    private set

/** Called from `iOSApp.init`. Without it there are no ads, and rewarded gates just let the user through. */
fun setUpAds(adsBridge: AdsBridge) {
    iosAdsBridge = adsBridge
}
