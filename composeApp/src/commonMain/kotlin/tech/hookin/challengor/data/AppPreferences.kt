package tech.hookin.challengor.data

import com.russhwolf.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.datetime.LocalDate

enum class AppTheme { DARK, LIGHT }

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

    private val _seenBadges = MutableStateFlow(
        settings.getStringOrNull(KEY_SEEN_BADGES)?.split(',')?.filter { it.isNotBlank() }?.toSet().orEmpty(),
    )

    /** Ids of badges whose celebration was already shown on this device, see `Badge.id`. */
    val seenBadges: StateFlow<Set<String>> = _seenBadges.asStateFlow()

    /**
     * `false` until badges were checked once on this device. Badges earned before the badge feature
     * existed are then marked as seen quietly, so long-time users don't get a row of celebrations.
     */
    val badgesInitialized: Boolean get() = settings.hasKey(KEY_SEEN_BADGES)

    /** Marks [badgeIds] as seen without celebrating, the first time badges are checked. */
    fun initSeenBadges(badgeIds: Collection<String>) {
        if (badgesInitialized) return
        val seen = badgeIds.filter { it.isNotBlank() }.toSet()
        settings.putString(KEY_SEEN_BADGES, seen.sorted().joinToString(","))
        _seenBadges.value = seen
    }

    /** Remembers [badgeIds] as celebrated, in addition to the ones seen before. */
    fun markBadgesSeen(badgeIds: Collection<String>) {
        val seen = _seenBadges.value + badgeIds.filter { it.isNotBlank() }
        if (seen == _seenBadges.value) return
        settings.putString(KEY_SEEN_BADGES, seen.sorted().joinToString(","))
        _seenBadges.value = seen
    }

    private companion object {
        const val KEY_THEME = "theme"
        const val KEY_TODAY_AD_FREE_ON = "today_ad_free_on"
        const val KEY_SEEN_BADGES = "seen_badges"
    }
}
