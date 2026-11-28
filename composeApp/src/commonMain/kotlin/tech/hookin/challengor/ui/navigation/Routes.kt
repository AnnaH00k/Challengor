package tech.hookin.challengor.ui.navigation

import kotlinx.serialization.Serializable

// Typed destinations of the app's navigation graph.

/** First start: asks for a name and creates a profile on this device. */
@Serializable
data object WelcomeRoute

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

@Serializable
data class ChallengeRoute(val id: String)

@Serializable
data class UserRoute(val id: String)

@Serializable
data class EditChallengeRoute(val id: String)

/** Tracked time of one challenge, or of all challenges together when [challengeId] is `null`. */
@Serializable
data class TimeStatsRoute(val challengeId: String? = null)
