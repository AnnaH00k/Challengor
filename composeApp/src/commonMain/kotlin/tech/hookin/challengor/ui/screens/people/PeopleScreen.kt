package tech.hookin.challengor.ui.screens.people

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.regular.UsersThree
import tech.hookin.challengor.ui.components.Avatar
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.SearchField
import tech.hookin.challengor.ui.utils.plural
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.theme.OnCard

@Composable
fun PeopleScreen(
    viewModel: PeopleViewModel,
    onOpenUser: (String) -> Unit,
    onOpenSupport: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    ContentList {
        item { CommunityComingCard(onOpenSupport) }
        item { SearchField(query = state.query, onQueryChange = viewModel::setQuery, placeholder = "Search people") }

        if (state.people.isEmpty()) {
            item { EmptyState("Nobody found.") }
        }

        items(state.people, key = { it.profile.id }) { person ->
            OnCard {
                Card(
                    onClick = { onOpenUser(person.profile.id) },
                    modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(0.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Avatar(person.profile.name, picture = person.profile.avatar)
                        Column {
                            Text(
                                text = person.profile.name + if (person.isMe) " (you)" else "",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "${plural(person.createdCount, "challenge")} created · ${person.joinedCount} joined",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Tells users that connecting with others is planned, and leads to the page on how to help. */
@Composable
private fun CommunityComingCard(onClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        ),
        elevation = CardDefaults.cardElevation(0.dp),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(PhosphorIcons.Regular.UsersThree, contentDescription = null)
            Column(modifier = Modifier.weight(1f)) {
                Text("Connecting with friends is coming soon", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("See how you can help make it happen", style = MaterialTheme.typography.labelMedium)
            }
            Icon(PhosphorIcons.Regular.CaretRight, contentDescription = null)
        }
    }
}
