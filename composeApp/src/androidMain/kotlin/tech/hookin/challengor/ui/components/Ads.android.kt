package tech.hookin.challengor.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ApplicationInfo
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentDebugSettings
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import tech.hookin.challengor.data.appContext

internal actual val platformAdMode: AdMode = AdMode.REAL

internal actual val adPlatform: AdPlatform? = AdPlatform.ANDROID

internal actual val platformHasVideoAds: Boolean = true

internal actual val isDebugAdBuild: Boolean
    get() = (appContext().applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

private const val TAG = "ChallengorAds"

/**
 * Consent first, then the SDK. Debug builds can test the EEA consent form:
 * `adb shell am start -n tech.hookin.challengor/.MainActivity --ez ads_debug_eea true --es ads_test_device <hashed id>`
 * (UMP logs the hashed device ID on first start; add `--ez ads_reset_consent true` to see the form again).
 */
private object AndroidAds {
    private val consentRequested = AtomicBoolean(false)
    private val sdkStarted = AtomicBoolean(false)

    fun gatherConsent(activity: Activity) {
        if (!consentRequested.compareAndSet(false, true)) return
        val info = UserMessagingPlatform.getConsentInformation(activity)
        val params = ConsentRequestParameters.Builder()
        if (isDebugAdBuild) {
            val intent = activity.intent
            if (intent.getBooleanExtra("ads_reset_consent", false)) info.reset()
            if (intent.getBooleanExtra("ads_debug_eea", false)) {
                val debug = ConsentDebugSettings.Builder(activity)
                    .setDebugGeography(ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_EEA)
                intent.getStringExtra("ads_test_device")?.let(debug::addTestDeviceHashedId)
                params.setConsentDebugSettings(debug.build())
            }
        }
        // Consent from an earlier start is enough to show ads right away, while the update runs.
        publish(activity, info)
        info.requestConsentInfoUpdate(
            activity,
            params.build(),
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    error?.let { Log.w(TAG, "Consent form: ${it.message}") }
                    publish(activity, info)
                }
            },
            { error ->
                Log.w(TAG, "Consent info update failed: ${error.message}")
                publish(activity, info)
            },
        )
    }

    fun publish(context: Context, info: ConsentInformation = UserMessagingPlatform.getConsentInformation(context)) {
        val canRequestAds = info.canRequestAds()
        if (canRequestAds && sdkStarted.compareAndSet(false, true)) {
            val app = context.applicationContext
            // Google recommends starting the SDK off the main thread.
            thread(name = "MobileAdsInit") { MobileAds.initialize(app) {} }
        }
        AdsConsent.update(
            canRequestAds = canRequestAds,
            privacyOptionsRequired = info.privacyOptionsRequirementStatus ==
                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED,
        )
    }
}

private fun Context.findActivity(): Activity? {
    var context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}

@Composable
internal actual fun PlatformAdsStartup() {
    val activity = LocalContext.current.findActivity() ?: return
    LaunchedEffect(Unit) { AndroidAds.gatherConsent(activity) }
}

@Composable
internal actual fun PlatformBanner(unitId: String, format: AdFormat, onFailed: () -> Unit, modifier: Modifier) {
    val failed by rememberUpdatedState(onFailed)
    var view by remember { mutableStateOf<AdView?>(null) }

    // Banners pause with the app, as AdMob asks.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, view) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> view?.pause()
                Lifecycle.Event.ON_RESUME -> view?.resume()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            AdView(context).apply {
                setAdSize(
                    when (format) {
                        AdFormat.BANNER -> AdSize.BANNER
                        AdFormat.MEDIUM_RECTANGLE -> AdSize.MEDIUM_RECTANGLE
                    },
                )
                adUnitId = unitId
                adListener = object : AdListener() {
                    override fun onAdFailedToLoad(error: LoadAdError) {
                        Log.i(TAG, "Banner $unitId: no ad (${error.code}: ${error.message})")
                        failed()
                    }
                }
                loadAd(AdRequest.Builder().build())
                view = this
            }
        },
        onRelease = { it.destroy() },
    )
}

/** Preloaded rewarded ads by unit ID, until shown. Only touched on the main thread. */
private val preloadedRewarded = mutableMapOf<String, RewardedAd>()

internal actual fun platformPreloadRewarded(unitId: String, onDone: (loaded: Boolean) -> Unit) {
    RewardedAd.load(
        appContext(),
        unitId,
        AdRequest.Builder().build(),
        object : RewardedAdLoadCallback() {
            override fun onAdLoaded(ad: RewardedAd) {
                preloadedRewarded[unitId] = ad
                onDone(true)
            }

            override fun onAdFailedToLoad(error: LoadAdError) {
                Log.i(TAG, "Rewarded $unitId preload: no ad (${error.code}: ${error.message})")
                onDone(false)
            }
        },
    )
}

@Composable
internal actual fun PlatformRewardedAd(unitId: String, onShowing: () -> Unit, onResult: (RewardedOutcome) -> Unit) {
    val activity = LocalContext.current.findActivity()
    val showing by rememberUpdatedState(onShowing)
    val result by rememberUpdatedState(onResult)

    DisposableEffect(unitId, activity) {
        var active = true
        fun finish(outcome: RewardedOutcome) {
            if (active) {
                active = false
                result(outcome)
            }
        }
        fun show(host: Activity, ad: RewardedAd) {
            var earned = false
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    finish(if (earned) RewardedOutcome.REWARDED else RewardedOutcome.DISMISSED)
                }

                override fun onAdFailedToShowFullScreenContent(error: AdError) {
                    Log.i(TAG, "Rewarded $unitId failed to show: ${error.message}")
                    finish(RewardedOutcome.UNAVAILABLE)
                }
            }
            showing()
            ad.show(host) { earned = true }
        }
        val preloaded = preloadedRewarded.remove(unitId)
        if (activity == null) {
            finish(RewardedOutcome.UNAVAILABLE)
        } else if (preloaded != null) {
            show(activity, preloaded)
        } else {
            RewardedAd.load(
                activity,
                unitId,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        if (active) show(activity, ad)
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        Log.i(TAG, "Rewarded $unitId: no ad (${error.code}: ${error.message})")
                        finish(RewardedOutcome.UNAVAILABLE)
                    }
                },
            )
        }
        onDispose { active = false }
    }
}

@Composable
internal actual fun rememberPrivacyOptionsOpener(): () -> Unit {
    val activity = LocalContext.current.findActivity()
    return remember(activity) {
        {
            activity?.let {
                UserMessagingPlatform.showPrivacyOptionsForm(it) { error ->
                    error?.let { e -> Log.w(TAG, "Privacy options: ${e.message}") }
                    AndroidAds.publish(it)
                }
            }
        }
    }
}
