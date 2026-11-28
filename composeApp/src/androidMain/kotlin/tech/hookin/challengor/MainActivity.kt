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
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.AppPreferences
import tech.hookin.challengor.data.initAppContext
import tech.hookin.challengor.data.provideSettings
import tech.hookin.challengor.notifications.AndroidNotifications
import tech.hookin.challengor.ui.navigation.AppLinks
import tech.hookin.challengor.ui.theme.applySystemBars

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        initAppContext(this)
        FileKit.init(this) // file picker and share sheet for import / export
        // Right system bar icons from the first frame; PlatformThemeEffect updates them when the theme changes.
        applySystemBars(storedTheme())
        super.onCreate(savedInstanceState)

        if (savedInstanceState == null && shouldSeedDemo()) {
            // Debug only: fill the app with a demo year first, then start it as usual.
            setContent { Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Creating demo data…") } }
            lifecycleScope.launch {
                withContext(Dispatchers.Default) { DemoSeeder.seed() }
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
        // Time passes while the app is away; a countdown may have started or a day ended.
        AppContainer.shared.notifications.refresh()
    }

    private fun handleLinks(intent: Intent?) {
        if (intent?.getBooleanExtra(AndroidNotifications.EXTRA_OPEN_TODAY, false) == true) AppLinks.openToday()
    }

    private fun shouldSeedDemo(): Boolean =
        (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0 &&
            intent.getBooleanExtra("seed_demo", false)

    override fun onStop() {
        super.onStop()
        // Swap the home-screen icon only while the app is in the background,
        // since the launcher may restart the app when it changes.
        applyLauncherIcon(this, storedTheme())
    }

    private fun storedTheme() = AppPreferences(provideSettings()).theme.value
}
