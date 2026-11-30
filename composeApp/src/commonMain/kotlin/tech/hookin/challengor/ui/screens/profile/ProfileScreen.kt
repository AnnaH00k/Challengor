package tech.hookin.challengor.ui.screens.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tech.hookin.challengor.domain.BadgeStatus
import tech.hookin.challengor.ui.components.Avatar
import tech.hookin.challengor.ui.components.ChallengeCard
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.SectionTitle
import tech.hookin.challengor.ui.components.gamification.BadgeMedallion
import tech.hookin.challengor.ui.components.gamification.BadgeShelf
import tech.hookin.challengor.ui.screens.explore.ChallengeListItem
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.utils.formatDate
import tech.hookin.challengor.ui.utils.long
import kotlin.random.Random

/**
 * A user's public profile: who they are, their numbers, moments, badges and challenges.
 * It looks the same on the own profile and on someone else's; the own settings are on their own screen.
 */
@Composable
fun ProfileScreen(
    viewModel: ProfileViewModel,
    onOpenChallenge: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val profile = state.profile ?: run {
        ContentList { item { EmptyState("This user doesn't exist.") } }
        return
    }

    // Moments show a random photo per challenge, new each time the profile comes on screen (not on scrolling).
    val mosaicSeed = remember { Random.nextInt() }

    ContentList {
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Avatar(profile.name, size = 80.dp, picture = profile.avatar)
                Text(profile.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text("Member since ${formatDate(profile.createdAt)}", style = MaterialTheme.typography.labelMedium)
                if (profile.isAdmin) Text("Admin", style = MaterialTheme.typography.labelMedium)
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Stat("Day streak", state.streak?.current ?: 0, Modifier.weight(1f))
                Stat("Best streak", state.streak?.longest ?: 0, Modifier.weight(1f))
                Stat("100 % done", state.completedCount, Modifier.weight(1f))
            }
        }

        if (state.mosaic.isNotEmpty()) {
            item(key = "moments-title") { SectionTitle("Moments") }
            item(key = "moments") { MosaicGrid(state.mosaic, mosaicSeed, onOpenChallenge) }
        }

        if (state.badges.isNotEmpty()) {
            item(key = "badges-title") { SectionTitle("Badges · ${state.earnedBadges} of ${state.badges.size}") }
            item(key = "badges") {
                var selected by remember { mutableStateOf<BadgeStatus?>(null) }
                BadgeShelf(state.badges, onBadgeClick = { selected = it })
                selected?.let { BadgeInfoDialog(it) { selected = null } }
            }
        }

        challengeSection("Taking part", state.challenges.active, onOpenChallenge)
        challengeSection("Finished", state.challenges.finished, onOpenChallenge)
        challengeSection("Created", state.challenges.created, onOpenChallenge)
    }
}

/** What a badge is for and how far along it is. */
@Composable
private fun BadgeInfoDialog(status: BadgeStatus, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { BadgeMedallion(status, size = 72.dp) },
        title = { Text(status.badge.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(status.badge.description)
                val earnedOn = status.earnedOn
                Text(
                    when {
                        earnedOn != null -> "Earned on ${earnedOn.long()}"
                        status.earned -> "Earned"
                        else -> "${status.count} of ${status.badge.threshold}"
                    },
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close") } },
    )
}

private fun LazyListScope.challengeSection(
    title: String,
    items: List<ChallengeListItem>,
    onOpenChallenge: (String) -> Unit,
) {
    if (items.isEmpty()) return
    item(key = "title-$title") { SectionTitle(title) }
    items(items, key = { "$title-${it.challenge.id}" }) { item ->
        ChallengeCard(
            challenge = item.challenge,
            creatorName = item.creatorName,
            participantCount = item.participantCount,
            progress = item.progress,
            onClick = { onOpenChallenge(item.challenge.id) },
        )
    }
}

@Composable
private fun Stat(label: String, value: Int, modifier: Modifier = Modifier) {
    OnCard {
        Card(
            modifier = modifier.neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(value.toString(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}
