package tech.hookin.challengor.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * One streak freeze a user earned by watching an ad. It bridges one missed day on or after [earnedOn].
 * Which freeze bridged which day isn't stored: the streak works it out (oldest first), see `StreakCalculator`.
 */
@Serializable
data class StreakFreeze(
    val id: String,
    val userId: String,
    val earnedOn: LocalDate,
)

/** Most freezes a user can hold at once; another one can only be earned after one was used. */
const val MAX_STREAK_FREEZES = 2
