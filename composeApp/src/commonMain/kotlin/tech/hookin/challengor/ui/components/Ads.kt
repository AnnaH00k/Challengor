package tech.hookin.challengor.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/*
 * Real AdMob ads. Common code decides what to show; the platform files (Ads.android.kt, Ads.ios.kt)
 * talk to the SDKs. Desktop keeps the placeholders and the web has no ads; neither gets here.
 *
 * Order at start ([AdsStartup]): Google's consent form (UMP) first, if the user needs one; only when
 * it says ads may be requested is the Mobile Ads SDK started (on iOS after the tracking prompt).
 */

/** What this platform shows when ads are on. */
internal expect val platformAdMode: AdMode

/** The platform whose ad unit IDs are used; `null` where there are no real ads. */
internal expect val adPlatform: AdPlatform?

/** Debug builds always use Google's test ad units, see [AdUnit.id]. */
internal expect val isDebugAdBuild: Boolean

/** Runs the consent flow once and then starts the ads SDK; updates [AdsConsent]. */
@Composable
internal expect fun PlatformAdsStartup()

/** A loaded banner of the given size; calls [onFailed] if no ad could be loaded. */
@Composable
internal expect fun PlatformBanner(unitId: String, format: AdFormat, onFailed: () -> Unit, modifier: Modifier)

/**
 * Loads a rewarded ad and shows it full screen. [onShowing] once it's on screen, then [onResult]
 * exactly once, unless this leaves the composition first (then nothing more happens).
 */
@Composable
internal expect fun PlatformRewardedAd(unitId: String, onShowing: () -> Unit, onResult: (RewardedOutcome) -> Unit)

/** Opens Google's privacy options form, where users change their consent. */
@Composable
internal expect fun rememberPrivacyOptionsOpener(): () -> Unit

internal enum class RewardedOutcome {
    /** Watched to the end. */
    REWARDED,

    /** Closed early. */
    DISMISSED,

    /** No ad: offline, no fill, no consent, or it failed to show. */
    UNAVAILABLE,
}

/** What Google's consent SDK (UMP) last said. Stays `false`/`false` on desktop and web. */
object AdsConsent {
    private val _canRequestAds = MutableStateFlow(false)
    private val _privacyOptionsRequired = MutableStateFlow(false)

    /** Consent was gathered (or isn't needed) and the ads SDK is started. */
    val canRequestAds: StateFlow<Boolean> = _canRequestAds.asStateFlow()

    /** The user is in a region (e.g. the EEA) where the app must offer a "Privacy options" entry. */
    val privacyOptionsRequired: StateFlow<Boolean> = _privacyOptionsRequired.asStateFlow()

    internal fun update(canRequestAds: Boolean, privacyOptionsRequired: Boolean) {
        _canRequestAds.value = canRequestAds
        _privacyOptionsRequired.value = privacyOptionsRequired
    }
}

/** Put once at the root of the app: asks for ad consent where needed and starts the ads SDK. */
@Composable
fun AdsStartup() {
    // Not while a debug demo shows placeholders instead (store screenshots): no consent form then.
    if (platformAdMode == AdMode.REAL && AdsConfig.mode == AdMode.REAL) PlatformAdsStartup()
}

private fun AdUnit.platformId(): String? = adPlatform?.let { id(it, isDebugAdBuild) }

/** A real banner in the size of [format]; nothing at all until consent is there or if it fails to load. */
@Composable
internal fun RealBanner(placement: AdPlacement, format: AdFormat, modifier: Modifier) {
    val canRequestAds by AdsConsent.canRequestAds.collectAsState()
    val unitId = AdUnits.forPlacement(placement).platformId()
    var failed by remember(unitId) { mutableStateOf(false) }
    if (!canRequestAds || unitId == null || failed) return
    PlatformBanner(
        unitId = unitId,
        format = format,
        onFailed = { failed = true },
        modifier = modifier
            .fillMaxWidth()
            .wrapContentWidth(Alignment.CenterHorizontally)
            .size(format.width, format.height),
    )
}

/**
 * Loads and plays a real rewarded ad, with a small "loading" dialog until it's on screen.
 *
 * If no ad can be shown (offline, no fill, no consent, a load taking longer than
 * [REWARDED_LOAD_TIMEOUT_MILLIS]), the user gets the reward anyway: the ad only pays for the
 * feature, and export, import or joining must keep working offline. Only closing a playing ad
 * early withholds the reward.
 */
@Composable
internal fun RealRewardedAd(placement: RewardedPlacement, onRewarded: () -> Unit, onDismiss: () -> Unit) {
    val canRequestAds by AdsConsent.canRequestAds.collectAsState()
    val unitId = AdUnits.forRewarded(placement).platformId()
    val onRewardedNow by rememberUpdatedState(onRewarded)
    val onDismissNow by rememberUpdatedState(onDismiss)
    var showing by remember { mutableStateOf(false) }
    // The timeout and a late SDK callback may both fire; only the first one counts.
    var finished by remember { mutableStateOf(false) }
    fun rewarded() {
        if (!finished) { finished = true; onRewardedNow() }
    }
    fun dismissed() {
        if (!finished) { finished = true; onDismissNow() }
    }

    if (!canRequestAds || unitId == null) {
        LaunchedEffect(Unit) { rewarded() }
        return
    }
    LaunchedEffect(unitId) {
        delay(REWARDED_LOAD_TIMEOUT_MILLIS)
        if (!showing) rewarded()
    }
    PlatformRewardedAd(
        unitId = unitId,
        onShowing = { showing = true },
        onResult = { outcome ->
            when (outcome) {
                RewardedOutcome.REWARDED, RewardedOutcome.UNAVAILABLE -> rewarded()
                RewardedOutcome.DISMISSED -> dismissed()
            }
        },
    )
    if (!showing) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Loading video…") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    CircularProgressIndicator()
                    Text("Watch to the end to ${placement.unlocks}.", style = MaterialTheme.typography.bodyMedium)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = ::dismissed) { Text("Cancel") } },
        )
    }
}

/** "Privacy options" in the settings, required by Google in the EEA, UK and Switzerland. Nothing elsewhere. */
@Composable
fun AdPrivacyOptionsSetting(modifier: Modifier = Modifier) {
    val required by AdsConsent.privacyOptionsRequired.collectAsState()
    if (!required) return
    val open = rememberPrivacyOptionsOpener()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = modifier) {
        Text(
            "Choose how ads may use your data, or change your earlier choice.",
            style = MaterialTheme.typography.bodyMedium,
        )
        OutlinedButton(onClick = open) { Text("Privacy options") }
    }
}

internal const val REWARDED_LOAD_TIMEOUT_MILLIS = 15_000L
