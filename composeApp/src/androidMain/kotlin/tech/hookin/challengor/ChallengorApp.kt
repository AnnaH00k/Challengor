package tech.hookin.challengor

import android.app.Application
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.initAppContext
import tech.hookin.challengor.focus.restoreFocusLeftovers
import tech.hookin.challengor.notifications.AndroidNotifications

/**
 * Starts before any activity or receiver, so notification buttons and alarms find the app ready
 * even when no screen is open.
 */
class ChallengorApp : Application() {
    override fun onCreate() {
        super.onCreate()
        initAppContext(this)
        AndroidNotifications.ensureChannels(this)
        // A focus cut short by the app being killed must not leave Do Not Disturb on.
        restoreFocusLeftovers(this)
        // Builds the shared container in the background (reading a year of data takes seconds); from then on
        // it keeps the scheduled notifications up to date. Receivers and services wait for it when they need it.
        AppContainer.startLoading()
    }
}
