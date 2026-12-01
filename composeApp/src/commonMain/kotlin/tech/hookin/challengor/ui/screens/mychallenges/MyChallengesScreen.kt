package tech.hookin.challengor.ui.screens.mychallenges

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.ChartBar
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tech.hookin.challengor.ui.components.ChallengeCard
import tech.hookin.challengor.ui.components.AdFormat
import tech.hookin.challengor.ui.components.AdPlacement
import tech.hookin.challengor.ui.components.AdSlot
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.chipColors

private enum class Filter(val label: String) { ACTIVE("Running"), FINISHED("Finished"), CREATED("Created by me"), TRACKING("Time tracking") }

@Composable
fun MyChallengesScreen(
    viewModel: MyChallengesViewModel,
    onOpenChallenge: (String) -> Unit,
    onCreate: () -> Unit,
    onExplore: () -> Unit,
    onOpenTimeStats: () -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(Filter.ACTIVE) }
    val items = when (filter) {
        Filter.ACTIVE -> state.active
        Filter.FINISHED -> state.finished
        Filter.CREATED -> state.created
        Filter.TRACKING -> state.tracking
    }

    ContentList {
        if (state.hasTimeStats) {
            item {
                OutlinedButton(onClick = onOpenTimeStats, modifier = Modifier.fillMaxWidth()) {
                    Icon(PhosphorIcons.Regular.ChartBar, contentDescription = null)
                    Text("Time statistics of all challenges", modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                // The tracking tab only appears for people who have tracking-only projects.
                Filter.entries.filter { it != Filter.TRACKING || state.tracking.isNotEmpty() }.forEach { entry ->
                    val count = when (entry) {
                        Filter.ACTIVE -> state.active.size
                        Filter.FINISHED -> state.finished.size
                        Filter.CREATED -> state.created.size
                        Filter.TRACKING -> state.tracking.size
                    }
                    FilterChip(
                        selected = entry == filter,
                        onClick = { filter = entry },
                        label = { Text("${entry.label} ($count)") },
                        colors = chipColors(),
                    )
                }
            }
        }

        if (items.isEmpty()) {
            item {
                when (filter) {
                    Filter.ACTIVE -> EmptyState("No running challenges.", actionLabel = "Explore challenges", onAction = onExplore)
                    Filter.FINISHED -> EmptyState("Finished challenges and your results show up here.")
                    Filter.CREATED -> EmptyState("You haven't created a challenge yet.", actionLabel = "Create one", onAction = onCreate)
                    Filter.TRACKING -> EmptyState("Projects for time tracking show up here.")
                }
            }
        }

        items(items, key = { it.challenge.id }) { item ->
            ChallengeCard(
                challenge = item.challenge,
                creatorName = item.creatorName,
                participantCount = item.participantCount,
                progress = item.progress,
                onClick = { onOpenChallenge(item.challenge.id) },
            )
        }
        item(key = "ad") { AdSlot(AdPlacement.MY_CHALLENGES, AdFormat.BANNER) }
    }
}
