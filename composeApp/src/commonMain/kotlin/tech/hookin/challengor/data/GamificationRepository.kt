package tech.hookin.challengor.data

import tech.hookin.challengor.model.MAX_STREAK_FREEZES
import tech.hookin.challengor.model.StreakFreeze
import tech.hookin.challengor.model.newId

/** The few things of the streak that are stored: freezes earned by watching an ad. See `Gamification.kt` for the rest. */
class GamificationRepository(
    private val store: LocalStore,
    private val clock: AppClock,
) {
    /**
     * Gives [userId] one streak freeze, earned today. Returns `false` (and adds nothing) while they
     * already hold [MAX_STREAK_FREEZES] unused ones.
     */
    fun earnFreeze(userId: String): Boolean {
        val today = clock.today()
        var earned = false
        store.update { state ->
            if (state.streakOf(userId, today).freezesAvailable >= MAX_STREAK_FREEZES) {
                state
            } else {
                earned = true
                state.copy(streakFreezes = state.streakFreezes + StreakFreeze(newId(), userId, today))
            }
        }
        return earned
    }
}
