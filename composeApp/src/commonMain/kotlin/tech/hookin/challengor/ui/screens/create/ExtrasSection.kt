package tech.hookin.challengor.ui.screens.create

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.ui.utils.label

/** Step 5: what participants can add to each day, as two compact switch rows in one box. */
@Composable
internal fun DiarySection(state: CreateChallengeUiState, viewModel: CreateChallengeViewModel, number: Int) {
    FormSection(number, "Diary", subtitle = "What participants can add to each day.", tone = SectionTone.LOW) {
        Column {
            SwitchRow("Daily note", "A line about how the day went.", state.draft.notesEnabled, viewModel::setNotesEnabled)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SwitchRow("Progress photos", "Photos for each day, e.g. for a timelapse.", state.draft.photosEnabled, viewModel::setPhotosEnabled)
        }
    }
}

/** Last step: who can find the challenge. */
@Composable
internal fun VisibilitySection(state: CreateChallengeUiState, viewModel: CreateChallengeViewModel, number: Int) {
    val visibility = state.draft.visibility
    FormSection(number, "Who can find it?") {
        SegmentedChoice(
            options = Visibility.entries,
            selected = visibility,
            label = { it.label },
            onSelect = viewModel::setVisibility,
        )
        Text(
            when (visibility) {
                Visibility.PUBLIC -> "Listed in Explore and on your profile."
                Visibility.LINK_ONLY -> "Only people you share the link with can join."
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun SwitchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(description, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.padding(start = 12.dp))
    }
}
