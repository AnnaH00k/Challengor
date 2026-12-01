package tech.hookin.challengor

import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import platform.Foundation.NSNotificationCenter
import platform.Foundation.NSOperationQueue
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UserNotifications.UNUserNotificationCenter
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.notifications.IosNotificationScheduler
import tech.hookin.challengor.notifications.LiveActivityBridge
import tech.hookin.challengor.notifications.NotificationDelegate
import tech.hookin.challengor.ui.navigation.AppLinks

/** For work on the main thread that has to wait for the shared container. */
private val appScope = MainScope()

/** iOS only keeps a weak reference to its notification delegate. */
private val notificationDelegate = NotificationDelegate()

/**
 * Called once from `iOSApp.init`, before any screen exists, so notification buttons work even
 * when iOS starts the app in the background just for them.
 *
 * @param liveActivities Shows the end-of-day countdown as a Live Activity; written in Swift.
 */
fun setUpIosApp(liveActivities: LiveActivityBridge?) {
    IosNotificationScheduler.liveActivities = liveActivities
    UNUserNotificationCenter.currentNotificationCenter().delegate = notificationDelegate
    // Builds the shared container in the background (reading a year of data takes seconds).
    AppContainer.startLoading()
    // Time passes while the app is away; a countdown may be due or a day over. Sync even if the plan
    // didn't change: a Live Activity can only be started now, while the app is in the foreground.
    NSNotificationCenter.defaultCenter.addObserverForName(
        name = UIApplicationDidBecomeActiveNotification,
        `object` = null,
        queue = NSOperationQueue.mainQueue,
    ) { _ -> appScope.launch { AppContainer.awaitShared().notifications.syncNow() } }
}

/** Opens a `challengor://` link, e.g. from the Live Activity; see [AppLinks.open]. */
fun openAppLink(url: String) = AppLinks.open(url)
