package tech.hookin.challengor.ui.screens.explore

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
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
    val snowColor = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Color.White else Color(0xFF8FADCF)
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
                item {
                    SearchField(
                        query = state.query,
                        onQueryChange = viewModel::setQuery,
                        placeholder = "Search challenges or topics",
                    )
                }

                if (state.topics.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Topics", style = MaterialTheme.typography.labelLarge)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(state.topics, key = { it.topic }) { (topic, count) ->
                                    FilterChip(
                                        selected = topic == state.topic,
                                        onClick = { viewModel.toggleTopic(topic) },
                                        label = { Text("#$topic · $count") },
                                        colors = chipColors(),
                                    )
                                }
                            }
                        }
                    }
                }

                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(PhosphorIcons.Regular.SortAscending, contentDescription = "Sort")
                        ChallengeSort.entries.forEach { sort ->
                            FilterChip(
                                selected = sort == state.sort,
                                onClick = { viewModel.setSort(sort) },
                                label = { Text(sort.label) },
                                colors = chipColors(),
                            )
                        }
                    }
                }

                item {
                    Text(
                        text = plural(state.results.size, "challenge") + (state.topic?.let { " in #$it" } ?: ""),
                        style = MaterialTheme.typography.labelMedium,
                    )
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

