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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Standard AdMob sizes, so the layout already looks like it will with real ads. */
enum class AdFormat(val width: Dp, val height: Dp) {
    /** 320 × 50 banner. */
    BANNER(320.dp, 50.dp),

    /** 300 × 250 medium rectangle, shown inside lists. */
    MEDIUM_RECTANGLE(300.dp, 250.dp),
}

/**
 * Every spot in the app where an ad can appear. Later each one gets its own AdMob ad unit,
 * so AdMob reports earnings per spot.
 */
enum class AdPlacement(val id: String) {
    TODAY_FEED("today_feed"),
    EXPLORE_FEED("explore_feed"),
    EXPLORE_BOTTOM("explore_bottom"),
    CHALLENGE_DETAIL("challenge_detail"),
    MY_CHALLENGES("my_challenges"),
    TIME_STATS("time_stats"),
}

enum class AdMode {
    /** Grey boxes in the size of the real ad. */
    PLACEHOLDER,

    /** No ads and no space reserved for them. */
    OFF,
    // ADMOB comes here once the AdMob SDK is added (expect/actual, like ui/utils/Share.kt).
}

object AdsConfig {
    var mode: AdMode = AdMode.PLACEHOLDER

    /** In the Explore list, one ad after every this many challenges. */
    const val FEED_INTERVAL = 5
}

/** An ad spot. Screens only place this; what is shown inside is decided by [AdsConfig]. */
@Composable
fun AdSlot(placement: AdPlacement, format: AdFormat, modifier: Modifier = Modifier) {
    when (AdsConfig.mode) {
        AdMode.OFF -> Unit
        AdMode.PLACEHOLDER -> AdPlaceholder(placement, format, modifier)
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
