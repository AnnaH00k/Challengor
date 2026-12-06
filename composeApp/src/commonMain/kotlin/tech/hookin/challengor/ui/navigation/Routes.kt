package tech.hookin.challengor.ui.navigation

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

// Typed destinations of the app's navigation graph.

/** First start: asks for a name and creates a profile on this device. */
@Serializable
data object WelcomeRoute

/** The welcome animation and the short tutorial. Shown before [WelcomeRoute] on first start; [replay] when opened from Settings. */
@Serializable
data class IntroRoute(val replay: Boolean = false)

@Serializable
data object LandingRoute

@Serializable
data object LoginRoute

@Serializable
data object RegisterRoute

/** The dashboard with its sections (Today, Explore, …). */
@Serializable
data object DashboardRoute

@Serializable
data object CreateChallengeRoute

@Serializable
data object AdminRoute

/** Why connecting with others isn't there yet, and how users can help pay for it. */
@Serializable
data object SupportRoute

/** Contact details, Impressum and Datenschutzerklärung. */
@Serializable
data object ContactRoute

/**
 * The own account's settings, opened with the gear on the Profile tab. [section]: name of a
 * `SettingsSection` to scroll to, e.g. from the "What's new" pop-up.
 */
@Serializable
data class SettingsRoute(val section: String? = null)

/** [chooseCounted]: just created, so ask right away what counts for its tasks if nothing is chosen yet. */
@Serializable
data class ChallengeRoute(val id: String, val chooseCounted: Boolean = false)

@Serializable
data class UserRoute(val id: String)

@Serializable
data class EditChallengeRoute(val id: String)

/** Tracked time of one challenge, or of all challenges together when [challengeId] is `null`. */
@Serializable
data class TimeStatsRoute(val challengeId: String? = null)

/**
 * The share image of one day of a participation, or of the whole journey so far if [journey]
 * (the user can switch on the screen). [date] is ISO (`2026-11-28`); use [shareRoute] to build it
 * from a `LocalDate`.
 */
@Serializable
data class ShareRoute(val participationId: String, val date: String, val journey: Boolean = false)

/** Focus mode for one timed task of a participation's day. [date] is ISO, see [focusRoute]. */
@Serializable
data class FocusRoute(val participationId: String, val taskId: String, val date: String)

fun focusRoute(participationId: String, taskId: String, date: LocalDate) = FocusRoute(participationId, taskId, date.toString())

/** Creates a timelapse from a participation's photos, or edits the timelapse [timelapseId]. */
@Serializable
data class TimelapseRoute(val participationId: String, val timelapseId: String? = null)

/** A work timelapse: its video, saving, sharing and deleting it. */
@Serializable
data class WorkLapseRoute(val id: String)

fun shareRoute(participationId: String, date: LocalDate, journey: Boolean = false) =
    ShareRoute(participationId, date.toString(), journey)
