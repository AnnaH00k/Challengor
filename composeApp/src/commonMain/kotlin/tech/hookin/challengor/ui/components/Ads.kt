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
import androidx.compose.runtime.mutableStateMapOf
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
 * Real ads. Common code decides what to show; the platform files talk to the SDKs: AdMob in
 * Ads.android.kt and Ads.ios.kt, AdSense banners in Ads.web.kt (the web has no video ads). Desktop
 * keeps the placeholders and never gets here.
 *
 * Order at start ([AdsStartup]): Google's consent form (UMP) first, if the user needs one; only when
 * it says ads may be requested is the Mobile Ads SDK started (on iOS after the tracking prompt).
 */

/** What this platform shows when ads are on. */
internal expect val platformAdMode: AdMode

/** The platform whose ad unit IDs are used; `null` where there are no real ads. */
internal expect val adPlatform: AdPlatform?

/**
 * Whether this platform can play rewarded videos. `false` on the web: AdSense has none, so video
 * gates let the action through and video offers are hidden (see [rewardedAdsAvailable]).
 */
internal expect val platformHasVideoAds: Boolean

/** Debug builds always use Google's test ad units, see [AdUnit.id]. */
internal expect val isDebugAdBuild: Boolean

/** Runs the consent flow once and then starts the ads SDK; updates [AdsConsent]. */
@Composable
internal expect fun PlatformAdsStartup()

/** A loaded banner of the given size; calls [onFailed] if no ad could be loaded. */
@Composable
internal expect fun PlatformBanner(unitId: String, format: AdFormat, onFailed: () -> Unit, modifier: Modifier)

/**
 * Starts loading a rewarded ad and keeps it for [PlatformRewardedAd]. [onDone] tells, on the main
 * thread, whether an ad is ready. Called from the main thread.
 */
internal expect fun platformPreloadRewarded(unitId: String, onDone: (loaded: Boolean) -> Unit)

/**
 * Shows the preloaded rewarded ad full screen, or loads one first if none is kept. [onShowing] once
 * it's on screen, then [onResult] exactly once, unless this leaves the composition first (then
 * nothing more happens).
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

/** What Google's consent SDK (UMP) last said. Stays `false`/`false` on desktop; on the web AdSense asks itself. */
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

/**
 * A real banner in the size of [format]; nothing at all (zero height) until consent is there, or once
 * it fails to load or can't be shown on this device.
 */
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

internal enum class RewardedLoad { LOADING, READY, FAILED }

/**
 * Rewarded ads loaded ahead, by unit ID, so the video starts right after "Watch ad", and a load
 * that failed (offline, no fill) is known before the user taps. Main thread only.
 */
internal object RewardedPreloader {
    private val states = mutableStateMapOf<String, RewardedLoad>()

    /** `null` before the first load and after the last ad was used. Compose state. */
    fun state(unitId: String): RewardedLoad? = states[unitId]

    /** Starts a load unless one is running or ready. A failed one is tried again. */
    fun preload(unitId: String) {
        val now = states[unitId]
        if (now == RewardedLoad.LOADING || now == RewardedLoad.READY) return
        states[unitId] = RewardedLoad.LOADING
        platformPreloadRewarded(unitId) { loaded ->
            states[unitId] = if (loaded) RewardedLoad.READY else RewardedLoad.FAILED
        }
    }

    /** The ad was shown, or its failed load let the user through: the next gate loads anew. */
    fun used(unitId: String) {
        states.remove(unitId)
    }
}

/** Loads the placement's video ahead while its gate is on screen; again after each use. */
@Composable
internal fun PreloadRewardedAd(placement: RewardedPlacement) {
    val canRequestAds by AdsConsent.canRequestAds.collectAsState()
    val unitId = AdUnits.forRewarded(placement).platformId()
    if (!canRequestAds || unitId == null) return
    val used = RewardedPreloader.state(unitId) == null
    // First time here (a failed load is tried again), and each time the last ad was used up.
    LaunchedEffect(unitId, used) { RewardedPreloader.preload(unitId) }
}

/**
 * Plays a real rewarded ad, with a small "loading" dialog until it's on screen. The ad is
 * usually preloaded by the gate ([PreloadRewardedAd]), so it starts at once.
 *
 * If no ad can be shown (offline, no fill, no consent, a load that already failed or takes longer
 * than [REWARDED_LOAD_TIMEOUT_MILLIS]), the user gets the reward anyway: the ad only pays for the
 * feature, and export, import or joining must keep working offline. Only closing a playing ad
 * early withholds the reward.
 */
@Composable
internal fun RealRewardedAd(placement: RewardedPlacement, onRewarded: () -> Unit, onDismiss: () -> Unit) {
    val canRequestAds by AdsConsent.canRequestAds.collectAsState()
    val unitId = AdUnits.forRewarded(placement).platformId()
    val onRewardedNow by rememberUpdatedState(onRewarded)
    val onDismissNow by rememberUpdatedState(onDismiss)

    if (!canRequestAds || unitId == null) {
        LaunchedEffect(Unit) { onRewardedNow() }
        return
    }
    var showing by remember { mutableStateOf(false) }
    // The timeout and a late SDK callback may both fire; only the first one counts.
    var finished by remember { mutableStateOf(false) }
    fun finish(then: () -> Unit) {
        if (finished) return
        finished = true
        // A ready ad is used up now (shown or not), a failed load too: the gate loads the next one.
        val load = RewardedPreloader.state(unitId)
        if (load == RewardedLoad.READY || load == RewardedLoad.FAILED) RewardedPreloader.used(unitId)
        then()
    }
    fun rewarded() = finish { onRewardedNow() }
    fun dismissed() = finish { onDismissNow() }

    val load = RewardedPreloader.state(unitId)
    if (load == RewardedLoad.FAILED) {
        // No ad came last time: don't make the user wait, just let them through.
        LaunchedEffect(Unit) { rewarded() }
        return
    }
    LaunchedEffect(unitId) {
        RewardedPreloader.preload(unitId) // nothing to do when the gate already started it
        delay(REWARDED_LOAD_TIMEOUT_MILLIS)
        if (!showing) rewarded()
    }
    // READY stays until [RewardedPreloader.used], so this stays composed while the ad plays.
    if (load == RewardedLoad.READY) {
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
    }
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
