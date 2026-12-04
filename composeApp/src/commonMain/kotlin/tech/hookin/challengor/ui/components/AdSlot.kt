package tech.hookin.challengor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Standard AdMob sizes (AdSense on the web uses the same), so placeholders look like the real ads. */
enum class AdFormat(val width: Dp, val height: Dp) {
    /** 320 × 50 banner. */
    BANNER(320.dp, 50.dp),

    /** 300 × 250 medium rectangle, shown inside lists. */
    MEDIUM_RECTANGLE(300.dp, 250.dp),
}

/**
 * Every spot in the app where an ad can appear. [AdUnits] maps each one to its AdMob ad unit.
 */
enum class AdPlacement(val id: String) {
    TODAY_FEED("today_feed"),
    EXPLORE_FEED("explore_feed"),
    EXPLORE_BOTTOM("explore_bottom"),
    CHALLENGE_DETAIL("challenge_detail"),
    /** The extra banners on a challenge the viewer hasn't joined yet. */
    CHALLENGE_JOIN("challenge_join"),
    MY_CHALLENGES("my_challenges"),
    TIME_STATS("time_stats"),
    /** Under the week total and between the day groups on the Tracker. */
    TRACKER("tracker"),
    /** Under the month grid, or fixed under the day/week grid, on the Calendar. */
    CALENDAR("calendar"),
}

enum class AdMode {
    /** Grey boxes in the size of the real ad (desktop, web, previews). */
    PLACEHOLDER,

    /** Real ads: AdMob on Android and iOS, AdSense banners on the web; see `Ads.kt`. */
    REAL,

    /** No ads and no space reserved for them, e.g. for subscribers. */
    OFF,
}

/**
 * The one switch for all ads. Android, iOS and web start with [AdMode.REAL], desktop with
 * [AdMode.PLACEHOLDER]; the web demo on the landing page sets [AdMode.OFF]. Set [mode] to [AdMode.OFF] (e.g. for subscribers) and every banner and
 * rewarded-ad gate disappears at once; set it back to [defaultMode] to show them again.
 *
 * [mode] is Compose snapshot state, so screens recompose when it changes; code outside Compose
 * can observe [modeFlow].
 */
object AdsConfig {
    /** What this platform shows when ads are on. */
    val defaultMode: AdMode get() = platformAdMode

    private val modeState = mutableStateOf(platformAdMode)
    private val _modeFlow = MutableStateFlow(platformAdMode)

    /** Same as [mode], for code outside Compose. */
    val modeFlow: StateFlow<AdMode> = _modeFlow.asStateFlow()

    var mode: AdMode
        get() = modeState.value
        set(value) {
            modeState.value = value
            _modeFlow.value = value
        }

    /** Whether any ads are shown at all: off for ad-free users too. */
    val adsEnabled: Boolean get() = activeMode != AdMode.OFF

    /**
     * Ad-free hook: `true` while the user has the ad-free subscription (kept in step with the store's
     * entitlements by [syncAdFree]). Overrides [mode]: no ads anywhere, and ad gates let the action
     * through right away. Compose state, so screens update as soon as a purchase or expiry comes in.
     */
    val adFree: Boolean get() = adFreeState

    fun setAdFree(value: Boolean) {
        adFreeState = value
    }

    private var adFreeState by mutableStateOf(false)

    /** What ad spots really show: [mode], or [AdMode.OFF] for ad-free users. Read this, not [mode]. */
    val activeMode: AdMode get() = if (adFree) AdMode.OFF else mode

    /** In the Explore list (and the Tracker's day groups), one ad after every this many items. */
    const val FEED_INTERVAL = 5
}

/** An ad spot. Screens only place this; what is shown inside is decided by [AdsConfig]. */
@Composable
fun AdSlot(placement: AdPlacement, format: AdFormat, modifier: Modifier = Modifier) {
    when (AdsConfig.activeMode) {
        AdMode.OFF -> Unit
        AdMode.PLACEHOLDER -> AdPlaceholder(placement, format, modifier)
        AdMode.REAL -> RealBanner(placement, format, modifier)
    }
}

@Composable
private fun AdPlaceholder(placement: AdPlacement, format: AdFormat, modifier: Modifier) {
    val shape = RoundedCornerShape(8.dp)
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .wrapContentWidth(Alignment.CenterHorizontally)
            .size(format.width, format.height)
            .background(colors.onSurface.copy(alpha = 0.08f), shape)
            .border(1.dp, colors.onSurface.copy(alpha = 0.15f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "Ad",
            modifier = Modifier.align(Alignment.TopStart).padding(horizontal = 6.dp, vertical = 2.dp),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurface.copy(alpha = 0.6f),
        )
        Text(
            text = "Ad space",
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurface.copy(alpha = 0.5f),
        )
    }
}
