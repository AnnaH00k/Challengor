package tech.hookin.challengor.ui.screens.explore

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.components.MaxContentWidth
import tech.hookin.challengor.ui.screens.mychallenges.MyChallengesScreen
import tech.hookin.challengor.ui.screens.mychallenges.MyChallengesViewModel
import tech.hookin.challengor.ui.screens.people.PeopleScreen
import tech.hookin.challengor.ui.screens.people.PeopleViewModel

/** The parts of the Explore tab, in the order of the segmented row at its top. */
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
 * The selected [segment] is hoisted so other screens can open the hub on a specific part.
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
    onOpenTimeStats: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    Column(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            ExploreSegmentRow(
                selected = segment,
                onSelect = onSegmentChange,
                modifier = Modifier
                    .widthIn(max = MaxContentWidth)
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 12.dp, end = 16.dp),
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            when (segment) {
                ExploreSegment.MINE -> MyChallengesScreen(
                    viewModel = viewModel { MyChallengesViewModel(container, userId) },
                    onOpenChallenge = onOpenChallenge,
                    onCreate = onCreate,
                    onExplore = { onSegmentChange(ExploreSegment.CHALLENGES) },
                    onOpenTimeStats = onOpenTimeStats,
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
}

/** Segments in brand colours, like the other segmented rows and filter chips: the selected one is filled. */
@Composable
private fun ExploreSegmentRow(
    selected: ExploreSegment,
    onSelect: (ExploreSegment) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        ExploreSegment.entries.forEachIndexed { index, entry ->
            SegmentedButton(
                selected = entry == selected,
                onClick = { onSelect(entry) },
                shape = SegmentedButtonDefaults.itemShape(index, ExploreSegment.entries.size),
                icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.primary,
                    activeContentColor = colors.onPrimary,
                    inactiveContainerColor = colors.background,
                    inactiveContentColor = colors.onBackground,
                ),
            ) { Text(entry.label, maxLines = 1) }
        }
    }
}
