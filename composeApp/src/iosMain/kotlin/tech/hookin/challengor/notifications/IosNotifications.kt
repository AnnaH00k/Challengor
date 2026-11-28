package tech.hookin.challengor.notifications

import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.builtins.ListSerializer
import platform.Foundation.NSDate
import platform.Foundation.timeIntervalSince1970
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationAction
import platform.UserNotifications.UNNotificationActionOptionNone
import platform.UserNotifications.UNNotificationCategory
import platform.UserNotifications.UNNotificationCategoryOptionNone
import platform.UserNotifications.UNNotificationDefaultActionIdentifier
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.AppJson
import tech.hookin.challengor.ui.navigation.AppLinks
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

actual fun provideNotificationScheduler(): NotificationScheduler = IosNotificationScheduler

private const val PREFIX = "challengor:"
private const val KEY_SLOT = "slot"
private const val KEY_ACTIONS = "actions"
private const val ACTION_PREFIX = "action-"

/** iOS keeps at most 64 pending notifications per app; leave some room. */
private const val MAX_PENDING = 60

private val center: UNUserNotificationCenter get() = UNUserNotificationCenter.currentNotificationCenter()

/**
 * Hands the plan to iOS as time-interval notifications for the next week. iOS can't build content
 * when a notification fires, so the plan is refreshed whenever data changes and when the app comes back.
 */
internal object IosNotificationScheduler : NotificationScheduler {
    override val daysAhead = 7

    /** Set at launch from Swift; `null` in previews and tests. */
    var liveActivities: LiveActivityBridge? = null

    override fun sync(plan: List<PlannedNotification>) {
        sendToIos(withLiveActivity(plan))
    }

    /**
     * Hands today's countdown to the Live Activity if there can be one, and leaves it out of the
     * notifications then. Later days stay notifications: a Live Activity can only be started or
     * scheduled while the app is open, which re-plans.
     */
    @OptIn(ExperimentalTime::class)
    private fun withLiveActivity(plan: List<PlannedNotification>): List<PlannedNotification> {
        val bridge = liveActivities ?: return plan
        val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
        val countdown = plan.firstOrNull { it.slot.kind == NotificationKind.COUNTDOWN && it.slot.date == today }
        if (countdown == null) {
            bridge.endAll()
            return plan
        }
        val covered = runCatching { bridge.show(countdown.toLiveCountdown()) }.getOrDefault(false)
        return if (covered) plan - countdown else plan
    }

    private fun sendToIos(plan: List<PlannedNotification>) {
        val nowMillis = (NSDate().timeIntervalSince1970 * 1000).toLong()
        // Already-due countdowns were shown when they fired; iOS can't update them silently.
        val upcoming = plan.filter { it.fireAtMillis > nowMillis }.take(MAX_PENDING)
        val wanted = upcoming.map { PREFIX + it.id }.toSet()

        center.setNotificationCategories(upcoming.filter { it.actions.isNotEmpty() }.map(::categoryOf).toSet())
        center.getPendingNotificationRequestsWithCompletionHandler { requests ->
            val stale = requests.orEmpty()
                .mapNotNull { (it as? UNNotificationRequest)?.identifier }
                .filter { it.startsWith(PREFIX) && it !in wanted }
            if (stale.isNotEmpty()) center.removePendingNotificationRequestsWithIdentifiers(stale)
        }
        // A shown countdown whose tasks are all done (or that was turned off) goes away.
        val dueIds = plan.filter { it.fireAtMillis <= nowMillis }.map { PREFIX + it.id }.toSet()
        center.getDeliveredNotificationsWithCompletionHandler { delivered ->
            val finished = delivered.orEmpty()
                .mapNotNull { (it as? UNNotification)?.request?.identifier }
                .filter { it.startsWith(PREFIX + NotificationKind.COUNTDOWN.name.lowercase()) && it !in dueIds }
            if (finished.isNotEmpty()) center.removeDeliveredNotificationsWithIdentifiers(finished)
        }
        upcoming.forEach { notification ->
            val seconds = ((notification.fireAtMillis - nowMillis) / 1000.0).coerceAtLeast(1.0)
            val request = UNNotificationRequest.requestWithIdentifier(
                identifier = PREFIX + notification.id,
                content = contentOf(notification),
                trigger = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(seconds, repeats = false),
            )
            center.addNotificationRequest(request, withCompletionHandler = null)
        }
    }

    private fun categoryOf(notification: PlannedNotification) = UNNotificationCategory.categoryWithIdentifier(
        identifier = PREFIX + notification.id,
        actions = notification.actions.mapIndexed { index, action ->
            UNNotificationAction.actionWithIdentifier("$ACTION_PREFIX$index", action.label, UNNotificationActionOptionNone)
        },
        intentIdentifiers = emptyList<String>(),
        options = UNNotificationCategoryOptionNone,
    )

    private fun contentOf(notification: PlannedNotification) = UNMutableNotificationContent().apply {
        setTitle(notification.title)
        setBody((listOf(notification.text) + notification.lines).joinToString("\n"))
        setSound(UNNotificationSound.defaultSound)
        setThreadIdentifier(notification.slot.kind.name)
        if (notification.actions.isNotEmpty()) setCategoryIdentifier(PREFIX + notification.id)
        setUserInfo(
            mapOf(
                KEY_SLOT to AppJson.encodeToString(NotificationSlot.serializer(), notification.slot),
                KEY_ACTIONS to AppJson.encodeToString(ListSerializer(NotificationAction.serializer()), notification.actions),
            ),
        )
    }
}

/**
 * Receives taps on notifications and their buttons, also when iOS starts the app in the
 * background for a button. Set up at launch by `setUpIosApp`.
 */
internal class NotificationDelegate : NSObject(), UNUserNotificationCenterDelegateProtocol {

    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        didReceiveNotificationResponse: UNNotificationResponse,
        withCompletionHandler: () -> Unit,
    ) {
        val request = didReceiveNotificationResponse.notification.request
        val actionId = didReceiveNotificationResponse.actionIdentifier
        val notifications = AppContainer.shared.notifications
        when {
            actionId == UNNotificationDefaultActionIdentifier -> AppLinks.openToday()
            actionId.startsWith(ACTION_PREFIX) -> {
                val userInfo = request.content.userInfo
                val index = actionId.removePrefix(ACTION_PREFIX).toIntOrNull()
                val actions = (userInfo[KEY_ACTIONS] as? String)?.let {
                    runCatching { AppJson.decodeFromString(ListSerializer(NotificationAction.serializer()), it) }.getOrNull()
                }
                actions?.getOrNull(index ?: -1)?.let(notifications::handle)
                val slot = (userInfo[KEY_SLOT] as? String)?.let {
                    runCatching { AppJson.decodeFromString(NotificationSlot.serializer(), it) }.getOrNull()
                }
                if (slot == null || notifications.current(slot) == null) {
                    center.removeDeliveredNotificationsWithIdentifiers(listOf(request.identifier))
                }
            }
        }
        notifications.syncNow()
        withCompletionHandler()
    }

    /** Shows notifications as banners even while the app is open. */
    override fun userNotificationCenter(
        center: UNUserNotificationCenter,
        willPresentNotification: UNNotification,
        withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
    ) {
        withCompletionHandler(
            UNNotificationPresentationOptionBanner or UNNotificationPresentationOptionList or UNNotificationPresentationOptionSound,
        )
    }
}
