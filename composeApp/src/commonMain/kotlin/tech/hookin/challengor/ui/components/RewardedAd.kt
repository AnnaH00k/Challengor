package tech.hookin.challengor.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Spots where the user watches a short video ad to unlock something.
 * [AdUnits.forRewarded] maps each one to its AdMob rewarded ad unit. [unlocks] completes "Watch a short ad to …".
 */
enum class RewardedPlacement(val id: String, val unlocks: String) {
    FILE_EXPORT("file_export", "export the file"),
    FILE_IMPORT("file_import", "import a file"),
    TODAY_AD_FREE("today_ad_free", "hide the ads on Today until midnight"),
    STREAK_FREEZE("streak_freeze", "get a streak freeze"),
    SAVE_VIDEO("save_video", "save the video to your gallery"),
}

/**
 * Whether rewarded ads can be offered at all; screens hide the offer otherwise. `false` for ad-free
 * users and on the web (no video ads there). Follows [AdsConfig], so reading it in a composable
 * recomposes when ads are switched off.
 */
val rewardedAdsAvailable: Boolean get() = AdsConfig.adsEnabled && platformHasVideoAds

/** Whether ad-free can be bought here: only in the phone apps (and desktop, for testing). Not on the web. */
val adFreePurchaseAvailable: Boolean get() = AdsConfig.defaultMode != AdMode.OFF && platformHasVideoAds

/**
 * Plays a rewarded ad. [onRewarded] is called only once the ad was watched to the end;
 * closing it early just calls [onDismiss]. With real ads, an ad that can't be loaded also
 * counts as watched (see [RealRewardedAd]). As a placeholder it's a short countdown.
 */
@Composable
fun RewardedAdDialog(
    placement: RewardedPlacement,
    onRewarded: () -> Unit,
    onDismiss: () -> Unit,
) {
    when (AdsConfig.activeMode) {
        AdMode.OFF -> Unit
        AdMode.REAL -> RealRewardedAd(placement, onRewarded, onDismiss)
        AdMode.PLACEHOLDER -> PlaceholderRewardedAd(placement, onRewarded, onDismiss)
    }
}

@Composable
private fun PlaceholderRewardedAd(
    placement: RewardedPlacement,
    onRewarded: () -> Unit,
    onDismiss: () -> Unit,
) {
    var secondsLeft by remember(placement) { mutableIntStateOf(PLACEHOLDER_SECONDS) }
    LaunchedEffect(placement) {
        while (secondsLeft > 0) {
            delay(1_000)
            secondsLeft--
        }
    }
    val finished = secondsLeft == 0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (finished) "Done" else "Video ad") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = if (finished) "Ad finished" else "Ad space · $secondsLeft s",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
                Text(
                    if (finished) "Thanks for watching! Now you can ${placement.unlocks}." else "Watch to the end to ${placement.unlocks}.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        },
        confirmButton = {
            if (finished) TextButton(onClick = onRewarded) { Text("Continue") }
        },
        dismissButton = {
            if (!finished) TextButton(onClick = onDismiss) { Text("Stop") }
        },
    )
}

/**
 * Puts a short video ad in front of an action. Call the returned function with the action:
 * the user is asked first, and the action only runs after the ad was watched to the end.
 * Without ads ([AdMode.OFF], or [AdsConfig.adFree]) the action runs right away.
 */
@Composable
fun rememberAdGate(placement: RewardedPlacement): (action: () -> Unit) -> Unit {
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var playing by remember { mutableStateOf(false) }
    // Real ads: load the video now, so it plays right after "Watch ad".
    if (AdsConfig.activeMode == AdMode.REAL) PreloadRewardedAd(placement)

    pending?.let { action ->
        fun close() {
            pending = null
            playing = false
        }
        if (!rewardedAdsAvailable) {
            // Ads were switched off (e.g. a subscription) while asking: just do it.
            LaunchedEffect(action) {
                close()
                action()
            }
        } else if (playing) {
            RewardedAdDialog(
                placement = placement,
                onRewarded = {
                    close()
                    action()
                },
                onDismiss = ::close,
            )
        } else {
            // AdMob requires that users choose to watch and know what they get.
            AlertDialog(
                onDismissRequest = ::close,
                title = { Text("Watch a short ad?") },
                text = { Text("Watch a short ad to ${placement.unlocks}. Ads keep Challengor free.") },
                confirmButton = { TextButton(onClick = { playing = true }) { Text("Watch ad") } },
                dismissButton = { TextButton(onClick = ::close) { Text("Cancel") } },
            )
        }
    }
    return { action -> if (rewardedAdsAvailable) pending = action else action() }
}

private const val PLACEHOLDER_SECONDS = 5
