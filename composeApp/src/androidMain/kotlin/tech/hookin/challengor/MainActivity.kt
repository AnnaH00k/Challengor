package tech.hookin.challengor

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.init
import java.lang.ref.WeakReference
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.AppPreferences
import tech.hookin.challengor.data.billing.BillingActivity
import tech.hookin.challengor.data.initAppContext
import tech.hookin.challengor.data.provideSettings
import tech.hookin.challengor.demo.DemoLauncher
import tech.hookin.challengor.demo.DemoOptions
import tech.hookin.challengor.ui.navigation.ScreenshotRoute
import tech.hookin.challengor.notifications.AndroidNotifications
import tech.hookin.challengor.ui.navigation.AppLinks
import tech.hookin.challengor.ui.theme.applySystemBars
import tech.hookin.challengor.data.isLightPage

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        initAppContext(this)
        FileKit.init(this) // file picker and share sheet for import / export
        // Right system bar icons from the first frame; PlatformThemeEffect updates them when the theme changes.
        applySystemBars(storedLightPage())
        super.onCreate(savedInstanceState)

        val demo = if (savedInstanceState == null) demoOptions() else null
        if (demo != null) {
            // Debug only: demo data, ad-free or not, a screen to open (store screenshots).
            setContent { Box(Modifier.fillMaxSize(), Alignment.Center) { Text(if (demo.seed) "Creating demo data…" else "") } }
            lifecycleScope.launch {
                AppContainer.awaitShared()
                DemoLauncher.applyNow(demo)
                if (demo.needsPreparing) withContext(Dispatchers.Default) { DemoLauncher.prepare(demo) }
                setContent { App() }
            }
            return
        }

        setContent {
            App()
        }
        handleLinks(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLinks(intent)
    }

    override fun onResume() {
        super.onResume()
        BillingActivity.current = WeakReference(this) // Google Play's purchase sheet opens over it
        // Time passes while the app is away; a countdown may have started or a day ended.
        lifecycleScope.launch { AppContainer.awaitShared().notifications.refresh() }
    }

    private fun handleLinks(intent: Intent?) {
        if (intent?.getBooleanExtra(AndroidNotifications.EXTRA_OPEN_TODAY, false) == true) AppLinks.openToday()
    }

    /**
     * Debug builds only: the demo and screenshot extras, e.g.
     * `adb shell am start -n tech.hookin.challengor/.MainActivity --ez seed_demo true --ez demo_ad_free false
     * --es demo_ads placeholder --es screenshot_route focus`. See [DemoOptions].
     */
    private fun demoOptions(): DemoOptions? {
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) == 0) return null
        val intent = intent ?: return null
        return DemoOptions(
            seed = intent.getBooleanExtra("seed_demo", false),
            adFree = if (intent.hasExtra("demo_ad_free")) intent.getBooleanExtra("demo_ad_free", false) else null,
            placeholderAds = intent.getStringExtra("demo_ads") == "placeholder",
            route = ScreenshotRoute.parse(intent.getStringExtra("screenshot_route")),
        ).takeIf { it.any }
    }

    override fun onStop() {
        super.onStop()
        // Swap the home-screen icon only while the app is in the background,
        // since the launcher may restart the app when it changes.
        applyLauncherIcon(this, storedLightPage())
    }

    private fun storedLightPage(): Boolean {
        val preferences = AppPreferences(provideSettings())
        return isLightPage(preferences.theme.value, preferences.customTheme.value)
    }
}
