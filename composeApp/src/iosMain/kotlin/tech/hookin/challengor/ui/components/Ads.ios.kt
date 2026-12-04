package tech.hookin.challengor.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.UIKitInteropProperties
import androidx.compose.ui.viewinterop.UIKitView
import kotlin.experimental.ExperimentalNativeApi
import platform.Foundation.NSProcessInfo

internal actual val platformAdMode: AdMode = AdMode.REAL

internal actual val adPlatform: AdPlatform? = AdPlatform.IOS

internal actual val platformHasVideoAds: Boolean = true

@OptIn(ExperimentalNativeApi::class)
internal actual val isDebugAdBuild: Boolean = Platform.isDebugBinary

private var consentRequested = false

private fun publishConsent(ads: AdsBridge) {
    AdsConsent.update(canRequestAds = ads.canRequestAds(), privacyOptionsRequired = ads.privacyOptionsRequired())
}

@Composable
internal actual fun PlatformAdsStartup() {
    LaunchedEffect(Unit) {
        val ads = iosAdsBridge ?: return@LaunchedEffect
        if (consentRequested) return@LaunchedEffect
        consentRequested = true
        // Debug builds: launch with the argument `-adsDebugEEA` to see the EEA consent form.
        val eea = isDebugAdBuild && NSProcessInfo.processInfo.arguments.contains("-adsDebugEEA")
        // Consent from an earlier start is enough to show ads while the update runs.
        publishConsent(ads)
        ads.gatherConsent(eea) { publishConsent(ads) }
    }
}

@Composable
internal actual fun PlatformBanner(unitId: String, format: AdFormat, onFailed: () -> Unit, modifier: Modifier) {
    val failed by rememberUpdatedState(onFailed)
    val ads = iosAdsBridge
    if (ads == null) {
        // No Swift bridge: report it, so the slot collapses instead of keeping an empty gap.
        LaunchedEffect(Unit) { failed() }
        return
    }
    UIKitView(
        factory = {
            ads.makeBanner(unitId, format.width.value.toDouble(), format.height.value.toDouble()) { failed() }
        },
        modifier = modifier,
        properties = UIKitInteropProperties(isInteractive = true, isNativeAccessibilityEnabled = true),
    )
}

/**
 * The unit whose ad the Swift bridge holds right now. The bridge keeps only one rewarded ad, so a
 * later load (of another unit) replaces it; then the show below loads again.
 */
private var heldRewardedUnit: String? = null

internal actual fun platformPreloadRewarded(unitId: String, onDone: (loaded: Boolean) -> Unit) {
    val ads = iosAdsBridge ?: return onDone(false)
    ads.loadRewarded(
        unitId = unitId,
        onLoaded = {
            heldRewardedUnit = unitId
            onDone(true)
        },
        onFailed = { onDone(false) },
    )
}

@Composable
internal actual fun PlatformRewardedAd(unitId: String, onShowing: () -> Unit, onResult: (RewardedOutcome) -> Unit) {
    val showing by rememberUpdatedState(onShowing)
    val result by rememberUpdatedState(onResult)
    DisposableEffect(unitId) {
        var active = true
        fun finish(outcome: RewardedOutcome) {
            if (active) {
                active = false
                result(outcome)
            }
        }
        val ads = iosAdsBridge
        fun present() {
            heldRewardedUnit = null
            showing()
            ads?.presentRewarded(
                onRewarded = { finish(RewardedOutcome.REWARDED) },
                onDismissed = { finish(RewardedOutcome.DISMISSED) },
                onFailed = { finish(RewardedOutcome.UNAVAILABLE) },
            )
        }
        when {
            ads == null -> finish(RewardedOutcome.UNAVAILABLE)
            // Preloaded: show it right away.
            heldRewardedUnit == unitId -> present()
            else -> ads.loadRewarded(
                unitId = unitId,
                onLoaded = {
                    if (!active) {
                        heldRewardedUnit = null
                        ads.discardRewarded()
                    } else {
                        present()
                    }
                },
                onFailed = { finish(RewardedOutcome.UNAVAILABLE) },
            )
        }
        onDispose { active = false }
    }
}

@Composable
internal actual fun rememberPrivacyOptionsOpener(): () -> Unit = remember {
    { iosAdsBridge?.let { ads -> ads.showPrivacyOptions { publishConsent(ads) } } }
}
