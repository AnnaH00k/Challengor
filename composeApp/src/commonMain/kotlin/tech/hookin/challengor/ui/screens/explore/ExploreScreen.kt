package tech.hookin.challengor.ui.screens.explore

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Check
import com.adamglin.phosphoricons.regular.SortAscending
import tech.hookin.challengor.data.ChallengeSort
import tech.hookin.challengor.ui.components.ChallengeCard
import tech.hookin.challengor.ui.components.AdFormat
import tech.hookin.challengor.ui.components.AdPlacement
import tech.hookin.challengor.ui.components.AdSlot
import tech.hookin.challengor.ui.components.AdsConfig
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.SearchField
import tech.hookin.challengor.ui.components.LocalSnow
import tech.hookin.challengor.ui.components.chipColors
import tech.hookin.challengor.ui.utils.plural

@Composable
fun ExploreScreen(
    viewModel: ExploreViewModel,
    onOpenChallenge: (String) -> Unit,
    onCreate: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    val snowing = state.topic.equals("advent", ignoreCase = true)
    // White flakes vanish on a light background, so use a soft icy blue there.
    val snowColor = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) Color.White else Color(0xFF8FADCF)
    // The snow itself falls over the whole dashboard; this screen only switches it on.
    val snow = LocalSnow.current
    DisposableEffect(snow, snowing, snowColor) {
        snow?.color = snowColor
        snow?.active = snowing
        onDispose { snow?.active = false }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
            ContentList(Modifier.fillMaxSize()) {
                // One quiet header: search with a sort menu, then the topics. The count only shows while filtering.
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        SearchField(
                            query = state.query,
                            onQueryChange = viewModel::setQuery,
                            placeholder = "Search challenges",
                            modifier = Modifier.weight(1f),
                        )
                        SortMenu(selected = state.sort, onSelect = viewModel::setSort)
                    }
                }

                if (state.topics.isNotEmpty()) {
                    item {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(state.topics, key = { it.topic }) { (topic, _) ->
                                FilterChip(
                                    selected = topic == state.topic,
                                    onClick = { viewModel.toggleTopic(topic) },
                                    label = { Text("#$topic") },
                                    colors = chipColors(),
                                )
                            }
                        }
                    }
                }

                if (showsResultCount(state.query, state.topic)) {
                    item {
                        Text(
                            text = plural(state.results.size, "challenge") + (state.topic?.let { " in #$it" } ?: ""),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }

                if (state.results.isEmpty()) {
                    item {
                        EmptyState(
                            text = "No public challenges found.",
                            actionLabel = "Create a challenge",
                            onAction = onCreate,
                        )
                    }
                }

                state.results.forEachIndexed { index, item ->
                    item(key = item.challenge.id) {
                        ChallengeCard(
                            challenge = item.challenge,
                            creatorName = item.creatorName,
                            participantCount = item.participantCount,
                            progress = item.progress,
                            onClick = { onOpenChallenge(item.challenge.id) },
                        )
                    }
                    if ((index + 1) % AdsConfig.FEED_INTERVAL == 0 && index < state.results.lastIndex) {
                        item(key = "ad-$index") { AdSlot(AdPlacement.EXPLORE_FEED, AdFormat.MEDIUM_RECTANGLE) }
                    }
                }
            }
        }
        AdSlot(AdPlacement.EXPLORE_BOTTOM, AdFormat.BANNER, Modifier.padding(vertical = 4.dp))
    }
}

/** The result count is only worth a line while a search or a topic narrows the list. */
internal fun showsResultCount(query: String, topic: String?): Boolean = query.isNotBlank() || topic != null

/** A sort icon that opens the three orders; the current one has a check. */
@Composable
private fun SortMenu(selected: ChallengeSort, onSelect: (ChallengeSort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(PhosphorIcons.Regular.SortAscending, contentDescription = "Sort: ${selected.label}")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            ChallengeSort.entries.forEach { sort ->
                DropdownMenuItem(
                    text = { Text(sort.label) },
                    leadingIcon = {
                        if (sort == selected) Icon(PhosphorIcons.Regular.Check, contentDescription = null)
                        else Spacer(Modifier.size(24.dp))
                    },
                    onClick = {
                        onSelect(sort)
                        open = false
                    },
                )
            }
        }
    }
}
