package tech.hookin.challengor.ui.screens.mychallenges

import androidx.lifecycle.ViewModel
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.createdBy
import tech.hookin.challengor.data.hasChecklist
import tech.hookin.challengor.data.latestParticipationsOf
import tech.hookin.challengor.data.progressOf
import tech.hookin.challengor.domain.ProgressStatus
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.ui.screens.explore.ChallengeListItem
import tech.hookin.challengor.ui.screens.explore.listItem
import tech.hookin.challengor.ui.WhileShown
import tech.hookin.challengor.ui.uiStateOf
import kotlinx.datetime.LocalDate

data class MyChallengesUiState(
    val active: List<ChallengeListItem> = emptyList(),
    val finished: List<ChallengeListItem> = emptyList(),
    val created: List<ChallengeListItem> = emptyList(),
    /** Tracking-only projects, those switched on in the tracker first. Only on the user's own list. */
    val tracking: List<ChallengeListItem> = emptyList(),
    /** The user takes part in a challenge with a timed task, so there are time statistics. */
    val hasTimeStats: Boolean = false,
)

/** A user's challenges split into running, finished and self-created. Also used by profiles. */
fun LocalState.challengesOfUser(userId: String, viewerId: String?, today: LocalDate): MyChallengesUiState {
    val latest = latestParticipationsOf(userId)
    val (checklists, projects) = latest.partition { hasChecklist(it) }
    val joined = checklists.mapNotNull { participation ->
        val challenge = challenge(participation.challengeId) ?: return@mapNotNull null
        if (userId != viewerId && challenge.visibility != Visibility.PUBLIC) {
            return@mapNotNull null
        }
        listItem(challenge, viewerId = null, today).copy(progress = progressOf(participation, today))
    }
    val running = setOf(ProgressStatus.ACTIVE, ProgressStatus.UPCOMING)
    return MyChallengesUiState(
        active = joined.filter { it.progress?.status in running },
        finished = joined.filter { it.progress?.status !in running },
        created = createdBy(userId, viewerId).filterNot { it.trackingOnly }.map { listItem(it, viewerId, today) },
        tracking = if (userId != viewerId) emptyList() else projects
            .filterNot { it.left }
            .sortedWith(compareBy({ it.trackerHidden }, { challenge(it.challengeId)?.title?.lowercase() }))
            .mapNotNull { p -> challenge(p.challengeId)?.let { ChallengeListItem(it, creatorName = null, participantCount = 1, progress = null) } },
    )
}

private fun LocalState.hasTimedChallenge(userId: String): Boolean {
    val joined = participations.filter { it.userId == userId }.mapTo(HashSet()) { it.challengeId }
    return tasks.any { it.timed && !it.deleted && it.challengeId in joined && challenge(it.challengeId) != null } ||
        joined.any { challenge(it)?.trackingOnly == true }
}

class MyChallengesViewModel(
    container: AppContainer,
    userId: String,
) : ViewModel() {
    val uiState = uiStateOf(container.store, WhileShown) { state ->
        state.challengesOfUser(userId, viewerId = userId, today = container.clock.today())
            .copy(hasTimeStats = state.hasTimedChallenge(userId))
    }
}
