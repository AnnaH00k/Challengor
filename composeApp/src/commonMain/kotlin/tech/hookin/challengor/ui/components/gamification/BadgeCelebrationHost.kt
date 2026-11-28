package tech.hookin.challengor.ui.components.gamification

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import tech.hookin.challengor.data.badgesOf
import tech.hookin.challengor.domain.BadgeCalculator
import tech.hookin.challengor.domain.BadgeStatus
import tech.hookin.challengor.ui.LocalAppContainer

/** Celebrates each badge [userId] newly earns, once per device. Place it once on a top-level screen. */
@Composable
fun BadgeCelebrationHost(userId: String) {
    val container = LocalAppContainer.current
    val preferences = container.preferences
    val seenFlow = remember(userId) { preferences.seenBadges(userId) }
    val seen by seenFlow.collectAsStateWithLifecycle()
    // Badges need every challenge's progress, so they are worked out off the main thread.
    val badges by produceState<List<BadgeStatus>?>(null, userId) {
        container.store.state.collectLatest { state ->
            value = withContext(Dispatchers.Default) { state.badgesOf(userId, container.clock.today()) }
        }
    }

    val current = badges ?: return
    val alreadySeen = seen
    if (alreadySeen == null) {
        LaunchedEffect(userId) { preferences.initSeenBadges(userId, current.filter { it.earned }.map { it.badge.id }) }
        return
    }
    val next = BadgeCalculator.newlyEarned(current, alreadySeen).firstOrNull() ?: return
    BadgeCelebration(next, onDismiss = { preferences.markBadgesSeen(userId, listOf(next.id)) })
}
