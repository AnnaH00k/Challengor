package tech.hookin.challengor.ui.screens.create

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CalendarBlank
import com.adamglin.phosphoricons.regular.Repeat
import com.adamglin.phosphoricons.regular.Timer
import tech.hookin.challengor.model.ScheduleMode

/** The three shapes a challenge can have; the form turns them into schedule mode and tracking-only. */
private enum class ChallengeKind(val title: String, val explanation: String, val icon: ImageVector) {
    DAILY("Every day", "One list of tasks that repeats every day, e.g. \"10 push-ups\".", PhosphorIcons.Regular.Repeat),
    PLAN("Day plan", "A structured plan: different to-dos for each day, e.g. a 30-day course.", PhosphorIcons.Regular.CalendarBlank),
    TRACKING(
        "Time tracking",
        "A long-term project, e.g. work or a course: no daily checklist and not on Today. Pick its tasks in the tracker.",
        PhosphorIcons.Regular.Timer,
    ),
}

/** Step 2: what kind of challenge, as three big tiles; only the chosen one is explained. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TypeSection(state: CreateChallengeUiState, viewModel: CreateChallengeViewModel, number: Int) {
    val draft = state.draft
    val current = when {
        draft.trackingOnly -> ChallengeKind.TRACKING
        draft.scheduleMode == ScheduleMode.DAY_PLAN -> ChallengeKind.PLAN
        else -> ChallengeKind.DAILY
    }
    FormSection(number, "What kind of challenge?") {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            maxItemsInEachRow = 3,
        ) {
            ChallengeKind.entries.forEach { kind ->
                KindTile(kind, selected = kind == current, modifier = Modifier.weight(1f)) {
                    when (kind) {
                        ChallengeKind.DAILY, ChallengeKind.PLAN -> {
                            viewModel.setTrackingOnly(false)
                            viewModel.setScheduleMode(if (kind == ChallengeKind.PLAN) ScheduleMode.DAY_PLAN else ScheduleMode.DAILY_REPEAT)
                        }
                        ChallengeKind.TRACKING -> viewModel.setTrackingOnly(true)
                    }
                }
            }
        }
        Text(current.explanation, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun KindTile(kind: ChallengeKind, selected: Boolean, modifier: Modifier = Modifier, onSelect: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) colors.primaryContainer else colors.surface,
        contentColor = if (selected) colors.onPrimaryContainer else colors.onSurface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(kind.icon, contentDescription = null, modifier = Modifier.size(28.dp))
            Text(kind.title, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }
}
