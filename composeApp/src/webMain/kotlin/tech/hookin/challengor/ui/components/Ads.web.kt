package tech.hookin.challengor.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.WebElementView
import kotlinx.browser.document
import kotlinx.browser.window
import kotlinx.coroutines.delay
import org.w3c.dom.HTMLElement

// AdSense banners in the same spots as the AdMob banners on the phones. The app is drawn on a canvas,
// so each banner is a real HTML element that Compose places over its slot (WebElementView).
// AdSense has no video ads for websites: video gates let the action through and video offers are
// hidden (platformHasVideoAds = false). The demo on the landing page turns ads off (see main.kt).

internal actual val platformAdMode: AdMode = AdMode.REAL

internal actual val adPlatform: AdPlatform? = AdPlatform.WEB

internal actual val platformHasVideoAds: Boolean = false

/** Local runs show AdSense test ads (`data-adtest`), so testing never counts as real views or clicks. */
internal actual val isDebugAdBuild: Boolean
    get() = window.location.hostname.let { it == "localhost" || it == "127.0.0.1" }

/** AdSense shows Google's own consent message in the EEA, UK and Switzerland (set up in AdSense). */
@Composable
internal actual fun PlatformAdsStartup() {
    SideEffect { AdsConsent.update(canRequestAds = true, privacyOptionsRequired = false) }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal actual fun PlatformBanner(unitId: String, format: AdFormat, onFailed: () -> Unit, modifier: Modifier) {
    val onFailedNow by rememberUpdatedState(onFailed)
    val width = format.width.value.toInt()
    val height = format.height.value.toInt()
    val ad = remember(unitId, format) { createAdElement(unitId, width, height) }

    WebElementView(
        factory = { ad.root },
        modifier = modifier,
    )
    LaunchedEffect(ad) {
        // AdSense only fills <ins> elements that are in the page and have a width.
        var tries = 0
        while (!ad.isLaidOut() && tries++ < ATTACH_TRIES) delay(ATTACH_DELAY_MILLIS)
        if (!ad.isLaidOut()) {
            onFailedNow()
            return@LaunchedEffect
        }
        pushAdsByGoogle()
        // Only a filled spot stays. "unfilled", or no answer in time (blocked, not served on this
        // domain, e.g. localhost): fold it away, like on the phones.
        repeat(STATUS_CHECKS) {
            delay(STATUS_DELAY_MILLIS)
            when (ad.ins.getAttribute("data-ad-status")) {
                "filled" -> return@LaunchedEffect
                "unfilled" -> {
                    onFailedNow()
                    return@LaunchedEffect
                }
            }
        }
        onFailedNow()
    }
}

private class AdElement(val root: HTMLElement, val ins: HTMLElement) {
    fun isLaidOut(): Boolean = root.isConnected && root.clientWidth > 0
}

private fun createAdElement(slot: String, width: Int, height: Int): AdElement {
    val root = document.createElement("div") as HTMLElement
    root.setAttribute("style", "width:100%;height:100%;overflow:hidden;text-align:center")
    val ins = document.createElement("ins") as HTMLElement
    ins.className = "adsbygoogle"
    ins.setAttribute("style", "display:inline-block;width:${width}px;height:${height}px")
    ins.setAttribute("data-ad-client", AdUnits.WEB_CLIENT)
    ins.setAttribute("data-ad-slot", slot)
    if (isDebugAdBuild) ins.setAttribute("data-adtest", "on")
    root.appendChild(ins)
    return AdElement(root, ins)
}

/** Asks AdSense to fill the next empty `<ins class="adsbygoogle">` in the page. */
private fun pushAdsByGoogle(): Unit = js("(window.adsbygoogle = window.adsbygoogle || []).push({})")

private const val ATTACH_TRIES = 40
private const val ATTACH_DELAY_MILLIS = 50L
private const val STATUS_CHECKS = 10
private const val STATUS_DELAY_MILLIS = 1_000L

internal actual fun platformPreloadRewarded(unitId: String, onDone: (loaded: Boolean) -> Unit) = onDone(false)

@Composable
internal actual fun PlatformRewardedAd(unitId: String, onShowing: () -> Unit, onResult: (RewardedOutcome) -> Unit) {
    LaunchedEffect(unitId) { onResult(RewardedOutcome.UNAVAILABLE) }
}

@Composable
internal actual fun rememberPrivacyOptionsOpener(): () -> Unit = {}
