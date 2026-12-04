package tech.hookin.challengor.ui.screens.create

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Info
import kotlinx.coroutines.delay
import tech.hookin.challengor.ui.components.BackTopBar
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.ErrorText
import tech.hookin.challengor.ui.components.MaxContentWidth
import tech.hookin.challengor.ui.theme.bottomBarShadow

/**
 * The challenge form, one scroll page of boxed steps: what it is about, its kind, when it runs, its
 * tasks, the diary and who can find it. Save stays in view at the bottom.
 */
@Composable
fun CreateChallengeScreen(
    viewModel: CreateChallengeViewModel,
    onBack: () -> Unit,
    onCreated: (challengeId: String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val draft = state.draft

    val listState = rememberLazyListState()
    // Debug screenshot: scrolled down to the day plan, its repeating tasks and a day of to-dos.
    LaunchedEffect(Unit) {
        if (!viewModel.demoScrollToTasks) return@LaunchedEffect
        viewModel.demoScrollToTasks = false
        repeat(20) {
            delay(200)
            val days = listState.layoutInfo.visibleItemsInfo.find { it.key == DAY_SELECTOR_KEY }
            if (days != null) {
                // The end of the repeating tasks above, the day's own to-dos below.
                listState.scrollToItem(days.index)
                listState.scrollBy(-listState.layoutInfo.viewportSize.height * 0.4f)
                return@LaunchedEffect
            }
            listState.scrollBy(listState.layoutInfo.viewportSize.height * 0.7f)
        }
    }

    Scaffold(
        topBar = { BackTopBar(title = if (state.isEditing) "Edit challenge" else "New challenge", onBack = onBack) },
        bottomBar = {
            SaveBar(
                error = state.error,
                label = if (state.isEditing) "Save changes" else "Create challenge",
                onSave = { viewModel.save()?.let(onCreated) },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        // Steps are numbered as shown: tracking-only projects have no diary.
        val diary = !draft.trackingOnly
        ContentList(Modifier.padding(padding), state = listState) {
            if (state.isEditing && state.participantCount > 0) {
                item(key = "participants") { ParticipantsBanner(state.participantCount) }
            }
            item(key = "basics") { BasicsSection(state, viewModel, number = 1) }
            item(key = "type") { TypeSection(state, viewModel, number = 2) }
            item(key = "timing") { TimingSection(state, viewModel, number = 3) }
            tasksSection(state, viewModel, number = 4)
            if (diary) item(key = "diary") { DiarySection(state, viewModel, number = 5) }
            item(key = "visibility") { VisibilitySection(state, viewModel, number = if (diary) 6 else 5) }
        }
    }
}

/** Editing a challenge others take part in: their entries of kept tasks stay, removed tasks stop counting. */
@Composable
private fun ParticipantsBanner(count: Int) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = colors.surface,
        border = BorderStroke(1.dp, colors.error),
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(PhosphorIcons.Regular.Info, contentDescription = null, tint = colors.error)
            Text(
                (if (count == 1) "1 person takes" else "$count people take") +
                    " part. Changes apply to their challenge too: entries of kept tasks stay, removed tasks no longer count.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
    }
}

/** The save button and the reason it didn't save, always in view below the form. */
@Composable
private fun SaveBar(error: String?, label: String, onSave: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(modifier = Modifier.bottomBarShadow(), color = colors.surface) {
        Box(modifier = Modifier.fillMaxWidth().navigationBarsPadding(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier.widthIn(max = MaxContentWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                error?.let { ErrorText(it) }
                Button(
                    onClick = onSave,
                    modifier = Modifier.fillMaxWidth().padding(top = if (error != null) 6.dp else 0.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                ) { Text(label) }
            }
        }
    }
}
