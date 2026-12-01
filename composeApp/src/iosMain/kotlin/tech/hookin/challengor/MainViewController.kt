package tech.hookin.challengor

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.window.ComposeUIViewController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.Foundation.NSUserDefaults
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.demo.DemoLauncher
import tech.hookin.challengor.demo.DemoOptions
import tech.hookin.challengor.ui.navigation.ScreenshotRoute
import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.Platform

fun MainViewController() = ComposeUIViewController { DemoGate { App() } }

/** Debug builds: applies the demo launch arguments (see [demoOptions]) before showing [content]. */
@Composable
private fun DemoGate(content: @Composable () -> Unit) {
    val options = remember { demoOptions() }
    var ready by remember { mutableStateOf(options == null) }
    if (options != null && !ready) {
        LaunchedEffect(Unit) {
            AppContainer.awaitShared()
            DemoLauncher.applyNow(options)
            if (options.needsPreparing) withContext(Dispatchers.Default) { DemoLauncher.prepare(options) }
            ready = true
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(if (options.seed) "Creating demo data…" else "") }
        return
    }
    content()
}

/**
 * Debug builds only: the demo and screenshot launch arguments, e.g.
 * `xcrun simctl launch booted tech.hookin.challengor -seed_demo YES -demo_ad_free NO -demo_ads placeholder
 * -screenshot_route focus`. iOS puts `-key value` arguments into the user defaults. See [DemoOptions].
 */
@OptIn(ExperimentalNativeApi::class)
private fun demoOptions(): DemoOptions? {
    if (!Platform.isDebugBinary) return null
    val defaults = NSUserDefaults.standardUserDefaults
    return DemoOptions(
        seed = defaults.boolForKey("seed_demo"),
        adFree = if (defaults.objectForKey("demo_ad_free") != null) defaults.boolForKey("demo_ad_free") else null,
        placeholderAds = defaults.stringForKey("demo_ads") == "placeholder",
        route = ScreenshotRoute.parse(defaults.stringForKey("screenshot_route")),
    ).takeIf { it.any }
}
