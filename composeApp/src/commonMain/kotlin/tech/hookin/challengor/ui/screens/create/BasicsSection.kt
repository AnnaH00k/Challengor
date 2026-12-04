package tech.hookin.challengor.ui.screens.create

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Plus
import com.adamglin.phosphoricons.regular.X

/** Step 1: title, description and topics, with known topics offered as chips. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BasicsSection(state: CreateChallengeUiState, viewModel: CreateChallengeViewModel, number: Int) {
    val draft = state.draft
    FormSection(number, "What is it about?", subtitle = "A clear title and a few topics help people find it.") {
        FormField(draft.title, viewModel::setTitle, "Title")
        FormField(draft.description, viewModel::setDescription, "Description (optional)", singleLine = false)
        FormField(draft.topicsInput, viewModel::setTopics, "Topics, comma separated (e.g. sport, health)")
        if (draft.topics.isNotEmpty()) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                draft.topics.forEach { topic ->
                    InputChip(
                        selected = true,
                        onClick = { viewModel.removeTopic(topic) },
                        label = { Text("#$topic") },
                        trailingIcon = { Icon(PhosphorIcons.Regular.X, contentDescription = "Remove $topic", Modifier.size(16.dp)) },
                    )
                }
            }
        }
        if (state.topicSuggestions.isNotEmpty()) {
            Text("Suggested", style = MaterialTheme.typography.labelMedium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                state.topicSuggestions.forEach { topic ->
                    SuggestionChip(
                        onClick = { viewModel.addTopic(topic) },
                        label = { Text(topic) },
                        icon = { Icon(PhosphorIcons.Regular.Plus, contentDescription = null, Modifier.size(16.dp)) },
                    )
                }
            }
        }
    }
}
