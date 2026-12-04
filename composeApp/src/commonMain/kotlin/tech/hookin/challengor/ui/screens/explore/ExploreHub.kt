package tech.hookin.challengor.ui.screens.explore

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.screens.mychallenges.MyChallengesScreen
import tech.hookin.challengor.ui.screens.mychallenges.MyChallengesViewModel
import tech.hookin.challengor.ui.screens.people.PeopleScreen
import tech.hookin.challengor.ui.screens.people.PeopleViewModel

/** The parts of the Explore tab, in the order of the switch in the top bar. */
enum class ExploreSegment(val label: String) {
    CHALLENGES("Challenges"),
    MINE("Mine"),
    PEOPLE("People"),
    ;

    companion object {
        /** The segment the Explore tab opens on: the public challenges. */
        val Default: ExploreSegment = CHALLENGES
    }
}

/**
 * The Explore tab: the public challenges, your own ones and the people, one segment each.
 * The switch for [segment] sits in the dashboard's top bar; it is hoisted so other screens can open
 * the hub on a specific part.
 */
@Composable
fun ExploreHub(
    userId: String,
    segment: ExploreSegment,
    onSegmentChange: (ExploreSegment) -> Unit,
    onOpenChallenge: (String) -> Unit,
    onOpenUser: (String) -> Unit,
    onCreate: () -> Unit,
    onOpenSupport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    Box(modifier = modifier.fillMaxSize()) {
        when (segment) {
            ExploreSegment.MINE -> MyChallengesScreen(
                viewModel = viewModel { MyChallengesViewModel(container, userId) },
                onOpenChallenge = onOpenChallenge,
                onCreate = onCreate,
                onExplore = { onSegmentChange(ExploreSegment.CHALLENGES) },
            )

            ExploreSegment.CHALLENGES -> ExploreScreen(
                viewModel = viewModel { ExploreViewModel(container, userId) },
                onOpenChallenge = onOpenChallenge,
                onCreate = onCreate,
            )

            ExploreSegment.PEOPLE -> PeopleScreen(
                viewModel = viewModel { PeopleViewModel(container, userId) },
                onOpenUser = onOpenUser,
                onOpenSupport = onOpenSupport,
            )
        }
    }
}
