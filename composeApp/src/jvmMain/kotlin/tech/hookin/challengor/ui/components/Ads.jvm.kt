package tech.hookin.challengor.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier

// No AdMob here: the grey placeholders stay, and the real-ad functions are never called.

internal actual val platformAdMode: AdMode = AdMode.PLACEHOLDER

internal actual val adPlatform: AdPlatform? = null

internal actual val platformHasVideoAds: Boolean = true

internal actual val isDebugAdBuild: Boolean = true

@Composable
internal actual fun PlatformAdsStartup() = Unit

@Composable
internal actual fun PlatformBanner(unitId: String, format: AdFormat, onFailed: () -> Unit, modifier: Modifier) = Unit

internal actual fun platformPreloadRewarded(unitId: String, onDone: (loaded: Boolean) -> Unit) = onDone(false)

@Composable
internal actual fun PlatformRewardedAd(unitId: String, onShowing: () -> Unit, onResult: (RewardedOutcome) -> Unit) {
    LaunchedEffect(unitId) { onResult(RewardedOutcome.UNAVAILABLE) }
}

@Composable
internal actual fun rememberPrivacyOptionsOpener(): () -> Unit = {}
