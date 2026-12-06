package tech.hookin.challengor.data

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlin.math.pow
import tech.hookin.challengor.notifications.NotificationSettings

/**
 * The look the user picked. DARK: forest page, sage cards. LIGHT: sage page, forest cards.
 * UNDERGROUND (shown as "Dark", formerly "Shadowy underground"): darker page, forest cards. The others are described in `ThemeSpecs.kt`;
 * CUSTOM uses the user's own [CustomThemeColors]. Stored by name, so never rename entries; a removed one falls back to DARK.
 */
enum class AppTheme {
    DARK, LIGHT, UNDERGROUND, BLACK,
    // REALISM ("White") was removed; people who had it get DARK.
    RAINBOW, OCEAN,
    CUSTOM,
}

/**
 * The user's own colours for [AppTheme.CUSTOM], as ARGB ints.
 * [pageText] and [cardText] are `null` for "automatic": then a readable colour is picked.
 */
@Serializable
data class CustomThemeColors(
    val page: Int = 0xFF2B2D42.toInt(),
    val card: Int = 0xFFEDF2F4.toInt(),
    val accent: Int = 0xFFEF233C.toInt(),
    val pageText: Int? = null,
    val cardText: Int? = null,
)

/** Whether [theme] has a light page, so the status bar and the logo need dark drawings. */
fun isLightPage(theme: AppTheme, custom: CustomThemeColors): Boolean = when (theme) {
    AppTheme.LIGHT -> true
    AppTheme.CUSTOM -> relativeLuminance(custom.page) > 0.4f
    else -> false
}

/** WCAG relative luminance of an ARGB colour, 0 (black) to 1 (white). */
fun relativeLuminance(argb: Int): Float {
    fun channel(shift: Int): Double {
        val c = ((argb shr shift) and 0xFF) / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }
    return (0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)).toFloat()
}

/**
 * What the logged-in home shows on desktop and web: the usual [TABS] (Today, Calendar, Explore, Profile)
 * or the one-page [DASHBOARD] (Today, calendar week, tracker and report side by side) on wide windows.
 * Stored by name, so never rename entries; an unknown one falls back to TABS.
 */
enum class MainView { TABS, DASHBOARD }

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

    private val _mainView = MutableStateFlow(
        settings.getStringOrNull(KEY_MAIN_VIEW)
            ?.let { stored -> MainView.entries.find { it.name == stored } }
            ?: MainView.TABS,
    )

    /** The home layout picked in Settings > Appearance; only used on desktop and web. */
    val mainView: StateFlow<MainView> = _mainView.asStateFlow()

    fun setMainView(view: MainView) {
        settings.putString(KEY_MAIN_VIEW, view.name)
        _mainView.value = view
    }

    private val _customTheme = MutableStateFlow(
        JsonSettingsStore(settings).load<CustomThemeColors>(KEY_CUSTOM_THEME) ?: CustomThemeColors(),
    )

    /** The colours of [AppTheme.CUSTOM]; kept when another theme is picked. */
    val customTheme: StateFlow<CustomThemeColors> = _customTheme.asStateFlow()

    fun setCustomTheme(colors: CustomThemeColors) {
        JsonSettingsStore(settings).save(KEY_CUSTOM_THEME, colors)
        _customTheme.value = colors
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

    private val _tutorialSeen = MutableStateFlow(settings.getBoolean(KEY_TUTORIAL_SEEN, false))

    /** The first-run intro was finished or skipped (or this device already had a profile); don't show it on start again. */
    val tutorialSeen: StateFlow<Boolean> = _tutorialSeen.asStateFlow()

    fun markTutorialSeen() {
        settings.putBoolean(KEY_TUTORIAL_SEEN, true)
        _tutorialSeen.value = true
    }

    private val _whatsNewSeen = MutableStateFlow(settings.getString(KEY_WHATS_NEW_SEEN, ""))

    /** Id of the last "What's new" pop-up the user closed on this device; empty when none. */
    val whatsNewSeen: StateFlow<String> = _whatsNewSeen.asStateFlow()

    fun markWhatsNewSeen(id: String) {
        settings.putString(KEY_WHATS_NEW_SEEN, id)
        _whatsNewSeen.value = id
    }

    private val _askToRecordWorkLapse =MutableStateFlow(settings.getBoolean(KEY_ASK_WORK_LAPSE, true))

    /** Offer a work timelapse when a task timer starts; off after "Don't ask again". */
    val askToRecordWorkLapse: StateFlow<Boolean> = _askToRecordWorkLapse.asStateFlow()

    fun setAskToRecordWorkLapse(ask: Boolean) {
        settings.putBoolean(KEY_ASK_WORK_LAPSE, ask)
        _askToRecordWorkLapse.value = ask
    }

    private val _currency = MutableStateFlow(settings.getString(KEY_CURRENCY, DEFAULT_CURRENCY))

    /** Code of the currency earnings are shown in, e.g. "EUR"; one for the whole app. */
    val currency: StateFlow<String> = _currency.asStateFlow()

    fun setCurrency(code: String) {
        settings.putString(KEY_CURRENCY, code)
        _currency.value = code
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
        const val KEY_CUSTOM_THEME = "custom_theme"
        const val KEY_MAIN_VIEW = "main_view"
        const val KEY_TODAY_AD_FREE_ON = "today_ad_free_on"
        const val KEY_SEEN_BADGES_PREFIX = "seen_badges_"
        const val KEY_NOTIFICATIONS = "notifications"
        const val KEY_NOTIFICATION_PROMPT_DISMISSED = "notification_prompt_dismissed"
        const val KEY_TUTORIAL_SEEN = "tutorial_seen"
        const val KEY_WHATS_NEW_SEEN = "whats_new_seen"
        const val KEY_ENTITLEMENTS = "entitlements"
        const val KEY_ASK_WORK_LAPSE = "ask_work_lapse"
        const val KEY_CURRENCY = "currency"
        const val DEFAULT_CURRENCY = "EUR"
    }
}
