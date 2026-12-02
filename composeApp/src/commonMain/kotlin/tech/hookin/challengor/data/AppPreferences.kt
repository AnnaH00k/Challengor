package tech.hookin.challengor.data

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.notifications.NotificationSettings

/** DARK: forest page, sage cards. LIGHT: sage page, forest cards. UNDERGROUND ("Shadowy underground"): darker page, forest cards. */
enum class AppTheme { DARK, LIGHT, UNDERGROUND }

/** Device-wide app settings, independent of who is logged in. */
class AppPreferences(private val settings: Settings) {

    private val _theme = MutableStateFlow(
        settings.getStringOrNull(KEY_THEME)
            ?.let { stored -> AppTheme.entries.find { it.name == stored } }
            ?: AppTheme.DARK,
    )
    val theme: StateFlow<AppTheme> = _theme.asStateFlow()

    fun setTheme(theme: AppTheme) {
        settings.putString(KEY_THEME, theme.name)
        _theme.value = theme
    }

    private val _todayAdFreeOn = MutableStateFlow(
        settings.getStringOrNull(KEY_TODAY_AD_FREE_ON)?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
    )

    /** The day the user watched a video to hide the ads on Today. Only counts on that same day. */
    val todayAdFreeOn: StateFlow<LocalDate?> = _todayAdFreeOn.asStateFlow()

    fun setTodayAdFree(date: LocalDate) {
        settings.putString(KEY_TODAY_AD_FREE_ON, date.toString())
        _todayAdFreeOn.value = date
    }

    fun isTodayAdFree(today: LocalDate): Boolean = _todayAdFreeOn.value == today

    private val json = JsonSettingsStore(settings)

    private val _notifications = MutableStateFlow(json.load<NotificationSettings>(KEY_NOTIFICATIONS)?.normalized() ?: NotificationSettings())

    /** Morning overview and end-of-day countdown. */
    val notifications: StateFlow<NotificationSettings> = _notifications.asStateFlow()

    fun setNotifications(value: NotificationSettings) {
        val clean = value.normalized()
        json.save(KEY_NOTIFICATIONS, clean)
        _notifications.value = clean
    }

    private val _notificationPromptDismissed = MutableStateFlow(settings.getBoolean(KEY_NOTIFICATION_PROMPT_DISMISSED, false))

    /** The user said "Not now" to allowing notifications on Today; don't ask there again. */
    val notificationPromptDismissed: StateFlow<Boolean> = _notificationPromptDismissed.asStateFlow()

    fun dismissNotificationPrompt() {
        settings.putBoolean(KEY_NOTIFICATION_PROMPT_DISMISSED, true)
        _notificationPromptDismissed.value = true
    }

    private val _askToRecordWorkLapse = MutableStateFlow(settings.getBoolean(KEY_ASK_WORK_LAPSE, true))

    /** Offer a work timelapse when a task timer starts; off after "Don't ask again". */
    val askToRecordWorkLapse: StateFlow<Boolean> = _askToRecordWorkLapse.asStateFlow()

    fun setAskToRecordWorkLapse(ask: Boolean) {
        settings.putBoolean(KEY_ASK_WORK_LAPSE, ask)
        _askToRecordWorkLapse.value = ask
    }

    /**
     * The last purchase state the store reported, so ads stay off for subscribers when the app starts
     * offline. Not part of backups: only the store can grant it.
     */
    fun cachedEntitlements(): CachedEntitlements? = json.load<CachedEntitlements>(KEY_ENTITLEMENTS)

    fun cacheEntitlements(value: CachedEntitlements) = json.save(KEY_ENTITLEMENTS, value)

    private val seenBadgeFlows = mutableMapOf<String, MutableStateFlow<Set<String>?>>()

    private fun seenFlow(userId: String) = seenBadgeFlows.getOrPut(userId) {
        MutableStateFlow(
            settings.getStringOrNull(seenKey(userId))?.split(',')?.filter { it.isNotBlank() }?.toSet(),
        )
    }

    /**
     * Ids of badges whose celebration [userId] has already seen on this device, see `Badge.id`.
     * `null` until badges were checked once: badges earned before then are marked seen quietly
     * (see [initSeenBadges]), so long-time users don't get a row of celebrations.
     */
    fun seenBadges(userId: String): StateFlow<Set<String>?> = seenFlow(userId).asStateFlow()

    /** Marks [badgeIds] as seen without celebrating, the first time badges are checked for [userId]. */
    fun initSeenBadges(userId: String, badgeIds: Collection<String>) {
        if (seenFlow(userId).value == null) saveSeen(userId, badgeIds.toSet())
    }

    /** Remembers [badgeIds] as celebrated by [userId], in addition to the ones seen before. */
    fun markBadgesSeen(userId: String, badgeIds: Collection<String>) {
        val before = seenFlow(userId).value
        val seen = before.orEmpty() + badgeIds
        if (seen != before) saveSeen(userId, seen)
    }

    private fun saveSeen(userId: String, ids: Set<String>) {
        val clean = ids.filter { it.isNotBlank() }.toSet()
        settings.putString(seenKey(userId), clean.sorted().joinToString(","))
        seenFlow(userId).value = clean
    }

    private fun seenKey(userId: String) = "$KEY_SEEN_BADGES_PREFIX$userId"

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_TODAY_AD_FREE_ON = "today_ad_free_on"
        const val KEY_SEEN_BADGES_PREFIX = "seen_badges_"
        const val KEY_NOTIFICATIONS = "notifications"
        const val KEY_NOTIFICATION_PROMPT_DISMISSED = "notification_prompt_dismissed"
        const val KEY_ENTITLEMENTS = "entitlements"
        const val KEY_ASK_WORK_LAPSE = "ask_work_lapse"
    }
}
