package tech.hookin.challengor.ui.components.gamification

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tech.hookin.challengor.data.badgesOf
import tech.hookin.challengor.domain.BadgeCalculator
import tech.hookin.challengor.ui.LocalAppContainer

/** Celebrates each badge [userId] newly earns, once per device. Place it once on a top-level screen. */
@Composable
fun BadgeCelebrationHost(userId: String) {
    val container = LocalAppContainer.current
    val state by container.store.state.collectAsStateWithLifecycle()
    val seen by container.preferences.seenBadges.collectAsStateWithLifecycle()
    val badges = remember(state, userId) { state.badgesOf(userId, container.clock.today()) }

    LaunchedEffect(Unit) {
        if (!container.preferences.badgesInitialized) {
            container.preferences.initSeenBadges(badges.filter { it.earned }.map { it.badge.id })
        }
    }
    if (!container.preferences.badgesInitialized) return

    val next = BadgeCalculator.newlyEarned(badges, seen).firstOrNull() ?: return
    BadgeCelebration(next, onDismiss = { container.preferences.markBadgesSeen(listOf(next.id)) })
}
