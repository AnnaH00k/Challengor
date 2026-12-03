package tech.hookin.challengor

import android.app.Application
import android.content.pm.ApplicationInfo
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.StartupTiming
import tech.hookin.challengor.data.initAppContext
import tech.hookin.challengor.focus.restoreFocusLeftovers
import tech.hookin.challengor.notifications.AndroidNotifications

/**
 * Starts before any activity or receiver, so notification buttons and alarms find the app ready
 * even when no screen is open.
 */
class ChallengorApp : Application() {
    /** Work that lives as long as the process. */
    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        // Debug builds log how long the launch takes (logcat tag "ChallengorStartup").
        if ((applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            StartupTiming.begin { Log.i("ChallengorStartup", it) }
        }
        initAppContext(this)
        AndroidNotifications.ensureChannels(this)
        // A focus cut short by the app being killed must not leave Do Not Disturb on.
        restoreFocusLeftovers(this)
        // Builds the shared container in the background (reading a year of data takes seconds); from then on
        // it keeps the scheduled notifications up to date. Receivers and services wait for it when they need it.
        AppContainer.startLoading()
        // The next launch's first frame reads the theme's page colour from a small file, not the data file.
        LightPageFlag.follow(this, appScope)
    }
}
