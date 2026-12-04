package tech.hookin.challengor.ui.screens.challenge

import androidx.compose.material3.Switch
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import kotlinx.coroutines.delay
import tech.hookin.challengor.ui.navigation.DemoLaunch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretDown
import com.adamglin.phosphoricons.regular.ChartBar
import com.adamglin.phosphoricons.regular.FileArrowUp
import com.adamglin.phosphoricons.regular.ImageSquare
import com.adamglin.phosphoricons.regular.PencilSimple
import com.adamglin.phosphoricons.regular.ShareNetwork
import com.adamglin.phosphoricons.regular.Trash
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.model.CatchUpMode
import tech.hookin.challengor.model.MILLIS_PER_MINUTE
import tech.hookin.challengor.model.MIN_TIMELAPSE_FRAMES
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.components.AdFormat
import tech.hookin.challengor.ui.components.AdPlacement
import tech.hookin.challengor.ui.components.AdSlot
import tech.hookin.challengor.ui.components.Avatar
import tech.hookin.challengor.ui.components.BackTopBar
import tech.hookin.challengor.ui.components.ConsistencyOverview
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.DayStrip
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.GoalSummary
import tech.hookin.challengor.ui.components.ProgressRing
import tech.hookin.challengor.ui.components.RewardedPlacement
import tech.hookin.challengor.ui.components.SectionTitle
import tech.hookin.challengor.ui.components.SpreadBadge
import tech.hookin.challengor.ui.components.StatusBadge
import tech.hookin.challengor.ui.components.TopicTag
import tech.hookin.challengor.ui.components.diary.DayDiaryRow
import tech.hookin.challengor.ui.components.diary.DiaryActions
import tech.hookin.challengor.ui.components.diary.DiaryDayCard
import tech.hookin.challengor.ui.components.diary.JourneyMosaic
import tech.hookin.challengor.ui.components.diary.JourneyTimelapses
import tech.hookin.challengor.ui.components.worklapse.WorkLapseTiles
import tech.hookin.challengor.ui.components.diary.JourneyTitle
import tech.hookin.challengor.ui.components.notifications.ChallengeRemindersSetting
import tech.hookin.challengor.ui.components.ChallengeColorSetting
import tech.hookin.challengor.ui.components.rememberAdGate
import tech.hookin.challengor.ui.screens.today.DayChecklist
import tech.hookin.challengor.ui.screens.today.DayTaskList
import tech.hookin.challengor.ui.screens.today.TimerActions
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.utils.challengeLink
import tech.hookin.challengor.domain.describe as describeRecurrence
import tech.hookin.challengor.ui.utils.describe
import tech.hookin.challengor.ui.utils.formatAmount
import tech.hookin.challengor.ui.utils.formatDuration
import tech.hookin.challengor.ui.utils.label
import tech.hookin.challengor.ui.utils.long
import tech.hookin.challengor.ui.utils.plural
import tech.hookin.challengor.ui.utils.rememberFileSender
import tech.hookin.challengor.ui.utils.rememberShareSheet
import tech.hookin.challengor.ui.utils.safeFileName
import tech.hookin.challengor.ui.utils.short

private const val PREVIEW_DAYS = 7

@OptIn(ExperimentalLayoutApi::class)
@Suppress("DEPRECATION") // LocalClipboardManager: the new LocalClipboard needs platform-specific clip entries.
@Composable
fun ChallengeDetailScreen(
    viewModel: ChallengeDetailViewModel,
    onBack: () -> Unit,
    onOpenUser: (String) -> Unit,
    onEdit: () -> Unit,
    onOpenTimeStats: () -> Unit = {},
    onShareDay: (participationId: String, date: LocalDate) -> Unit = { _, _ -> },
    onShareJourney: (participationId: String) -> Unit = {},
    onOpenTimelapse: (participationId: String, timelapseId: String?) -> Unit = { _, _ -> },
    onOpenWorkLapse: (workTimelapseId: String) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val shareSheet = rememberShareSheet()
    val sendFile = rememberFileSender()
    val transfer = LocalAppContainer.current.transfer
    val exportGate = rememberAdGate(RewardedPlacement.FILE_EXPORT)
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var pendingCatchUp by remember { mutableStateOf<CatchUpMode?>(null) }

    val challenge = state.challenge
    Scaffold(
        topBar = {
            BackTopBar(
                title = challenge?.title ?: "Challenge",
                onBack = onBack,
                actions = {
                    if (challenge != null) {
                        IconButton(onClick = {
                            val text = "Join my challenge \"${challenge.title}\" on Challengor: ${challengeLink(challenge.id)}"
                            if (shareSheet != null) {
                                shareSheet(text)
                            } else {
                                clipboard.setText(AnnotatedString(challengeLink(challenge.id)))
                                scope.launch { snackbar.showSnackbar("Link copied – send it to your friends") }
                            }
                        }) { Icon(PhosphorIcons.Regular.ShareNetwork, contentDescription = "Share") }
                        // Works without a server: the other person imports the file under "My challenges".
                        IconButton(onClick = {
                            exportGate {
                                transfer.exportChallenge(challenge.id)?.let { sendFile("${safeFileName(challenge.title)}.challengor.json", it) }
                            }
                        }) { Icon(PhosphorIcons.Regular.FileArrowUp, contentDescription = "Send as file") }
                    }
                    if (state.isCreator) {
                        IconButton(onClick = onEdit) {
                            Icon(PhosphorIcons.Regular.PencilSimple, contentDescription = "Edit challenge")
                        }
                        IconButton(onClick = { confirmDelete = true }) {
                            Icon(PhosphorIcons.Regular.Trash, contentDescription = "Delete challenge")
                        }
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        if (challenge == null) {
            ContentList(Modifier.padding(padding)) { item { EmptyState("This challenge doesn't exist anymore.") } }
            return@Scaffold
        }

        // Debug screenshots of the journey open the page scrolled to it.
        val listState = rememberLazyListState()
        LaunchedEffect(Unit) {
            if (!DemoLaunch.scrollToJourney) return@LaunchedEffect
            DemoLaunch.scrollToJourney = false
            repeat(30) {
                delay(200)
                val journey = listState.layoutInfo.visibleItemsInfo.find { it.key == "journey-title" }
                if (journey != null) {
                    listState.scrollToItem(journey.index)
                    return@LaunchedEffect
                }
                listState.scrollBy(listState.layoutInfo.viewportSize.height * 0.7f)
            }
        }
        ContentList(Modifier.padding(padding), state = listState) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (challenge.description.isNotBlank()) Text(challenge.description)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        challenge.topics.forEach { TopicTag(it) }
                    }
                    InfoLine("Schedule", if (challenge.trackingOnly) "Time tracking project" else challenge.scheduleMode.label)
                    InfoLine("When", challenge.timing.describe())
                    InfoLine("Visibility", challenge.visibility.label)
                    state.creator?.let { creator ->
                        Row(
                            modifier = Modifier.clickable { onOpenUser(creator.id) },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Avatar(creator.name, size = 28.dp, picture = creator.avatar)
                            Text("Created by ${creator.name}", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
            item { AdSlot(AdPlacement.CHALLENGE_DETAIL, AdFormat.BANNER) }

            val checklist = state.checklist
            val tracking = state.tracking
            if (tracking != null) {
                item(key = "tracking") {
                    TrackingProjectCard(tracking, onInTracker = viewModel::setInTracker)
                }
                item {
                    ChallengeColorSetting(
                        picked = state.pickedColor,
                        current = state.colorIndex,
                        onPick = viewModel::setColor,
                    )
                }
                state.billing?.let { billing ->
                    item(key = "billing") {
                        BillingCard(billing, state.today, viewModel::setBillable, viewModel::setRate, viewModel::removeRate)
                    }
                }
                item {
                    OutlinedButton(onClick = onOpenTimeStats, modifier = Modifier.fillMaxWidth()) {
                        Icon(PhosphorIcons.Regular.ChartBar, contentDescription = null)
                        Text("Time statistics", modifier = Modifier.padding(start = 8.dp))
                    }
                }
                item { SectionTitle("Tasks") }
                if (tracking.tasks.isEmpty()) item { EmptyState("No tasks yet. Edit the project to add some.") }
                items(tracking.tasks, key = { "task-${it.id}" }) { task ->
                    TrackingTaskRow(task, enabled = tracking.inTracker, onChange = { viewModel.setTaskInTracker(task.id, it) })
                }
                item {
                    OutlinedButton(onClick = { confirmLeave = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Leave project")
                    }
                }
            } else if (checklist != null) {
                val catchUpOn = checklist.participation.catchUp != CatchUpMode.OFF
                item {
                    ProgressCard(checklist, hasMeasurable = state.tasksByDay.values.any { tasks -> tasks.any { it.isMeasurable } }) { mode ->
                        // Turning catch-up on gets a word of warning first; switching modes or off doesn't.
                        if (!catchUpOn && mode != CatchUpMode.OFF) pendingCatchUp = mode else viewModel.setCatchUp(mode)
                    }
                }
                item { ConsistencyCard(checklist) }
                item {
                    ChallengeRemindersSetting(
                        reminders = checklist.participation.reminders,
                        onChange = viewModel::setReminders,
                    )
                }
                item {
                    ChallengeColorSetting(
                        picked = state.pickedColor,
                        current = state.colorIndex,
                        onPick = viewModel::setColor,
                    )
                }
                if (state.countedTasks.isNotEmpty()) item {
                    CountedFromCard(state.countedTasks, onOpen = viewModel::openCountedFrom)
                }
                item {
                    DayStrip(
                        days = checklist.progress.days,
                        today = state.today,
                        selected = checklist.date,
                        onSelect = viewModel::selectDay,
                        catchUp = catchUpOn,
                    )
                }
                item {
                    DayChecklistCard(
                        checklist,
                        onToggle = viewModel::setDone,
                        onLogAmount = viewModel::logAmount,
                        timer = viewModel.timerActions(checklist),
                        diary = viewModel.diaryActions(checklist),
                        isToday = checklist.date == state.today,
                        onShare = { onShareDay(checklist.participation.id, checklist.date) }.takeIf { checklist.date <= state.today },
                    )
                }
                if (state.hasTimedTasks) {
                    item {
                        OutlinedButton(onClick = onOpenTimeStats, modifier = Modifier.fillMaxWidth()) {
                            Icon(PhosphorIcons.Regular.ChartBar, contentDescription = null)
                            Text("Time statistics", modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    state.billing?.let { billing ->
                        item(key = "billing") {
                            BillingCard(billing, state.today, viewModel::setBillable, viewModel::setRate, viewModel::removeRate)
                        }
                    }
                }
                if (!state.journey.isEmpty) {
                    item(key = "journey-title") {
                        JourneyTitle(state.journey, onShare = { onShareJourney(checklist.participation.id) })
                    }
                    item(key = "journey") { JourneyMosaic(state.journey, onDeletePhoto = { viewModel.deletePhoto(it.id) }) }
                }
                if (state.timelapses.isNotEmpty() || state.journey.photoCount >= MIN_TIMELAPSE_FRAMES) {
                    item(key = "timelapses") {
                        JourneyTimelapses(
                            journey = state.journey,
                            timelapses = state.timelapses,
                            photosEnabled = state.challenge?.photosEnabled ?: true,
                            onOpen = { onOpenTimelapse(checklist.participation.id, it) },
                        )
                    }
                }
                if (state.workLapses.isNotEmpty()) {
                    item(key = "work-timelapses") { WorkLapseTiles(state.workLapses, onOpen = onOpenWorkLapse) }
                }
                val notesOn = state.challenge?.notesEnabled ?: true
                val photosOn = state.challenge?.photosEnabled ?: true
                // Without notes and photos there's no diary, unless something was written before the creator turned it off.
                if (notesOn || photosOn || state.diary.isNotEmpty()) item { SectionTitle("Diary") }
                if (state.diary.isEmpty() && (notesOn || photosOn)) {
                    val hint = when {
                        notesOn && photosOn -> "Write a line or add a photo to a day"
                        notesOn -> "Write a line about a day"
                        else -> "Add a photo to a day"
                    }
                    item { EmptyState("$hint – your diary starts here.") }
                }
                state.diary.forEach { day ->
                    item(key = "diary-${day.date}") { DiaryDayCard(day, onDeletePhoto = { viewModel.deletePhoto(it.id) }) }
                }
                item {
                    OutlinedButton(onClick = { confirmLeave = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Leave challenge")
                    }
                }
            } else {
                item {
                    if (state.canJoin) {
                        Button(
                            onClick = viewModel::join,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) { Text("Join challenge") }
                    } else {
                        Text("This challenge has ended – it can't be joined anymore.", color = MaterialTheme.colorScheme.error)
                    }
                }
                // Joining is free; a page the viewer hasn't joined yet shows a few more ads instead.
                item { AdSlot(AdPlacement.CHALLENGE_JOIN, AdFormat.BANNER) }
                item { TaskPreview(state) }
                item { AdSlot(AdPlacement.CHALLENGE_JOIN, AdFormat.MEDIUM_RECTANGLE) }
            }

            item { SectionTitle("Participants (${state.participants.size})") }
            if (state.participants.isEmpty()) {
                item { Text("Nobody takes part yet. Be the first!") }
            }
            state.participants.forEach { person ->
                item(key = "participant-${person.id}") {
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onOpenUser(person.id) }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Avatar(person.name, size = 32.dp, picture = person.avatar)
                        Text(person.name)
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete challenge?",
            text = "It disappears for everyone, including participants' progress.",
            confirmLabel = "Delete",
            onConfirm = { confirmDelete = false; if (viewModel.delete()) onBack() },
            onDismiss = { confirmDelete = false },
        )
    }
    pendingCatchUp?.let { mode ->
        CatchUpWarningDialog(
            mode = mode,
            onEnable = { pendingCatchUp = null; viewModel.setCatchUp(mode) },
            onRestart = {
                pendingCatchUp = null
                if (!viewModel.restart()) scope.launch { snackbar.showSnackbar("This challenge can't be restarted anymore.") }
            },
            onDismiss = { pendingCatchUp = null },
        )
    }
    val countedChoices by viewModel.countedChoices.collectAsStateWithLifecycle()
    val sheetTask = state.countedSheet
    val choices = countedChoices
    if (sheetTask != null && choices != null) {
        CountedFromSheet(
            task = sheetTask,
            choices = choices,
            onSave = viewModel::setCountedFrom,
            onDismiss = viewModel::closeCountedFrom,
        )
    }
    if (confirmLeave) {
        ConfirmDialog(
            title = "Leave challenge?",
            text = "Your progress is kept as \"left\". You can join again later and start fresh.",
            confirmLabel = "Leave",
            onConfirm = { confirmLeave = false; viewModel.leave() },
            onDismiss = { confirmLeave = false },
        )
    }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("$label:", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ProgressCard(checklist: DayChecklist, hasMeasurable: Boolean, onCatchUpChange: (CatchUpMode) -> Unit) {
    val progress = checklist.progress
    val catchUp = checklist.participation.catchUp
    OnCard {
        Card(
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    ProgressRing(progress, size = 96.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            StatusBadge(progress.status)
                            SpreadBadge(progress.spread)
                        }
                        if (progress.goals.isEmpty()) {
                            Text("${progress.done} of ${progress.total} tasks done", fontWeight = FontWeight.SemiBold)
                        }
                        Text("On track: ${progress.onTrackPercent}% of what was due so far", style = MaterialTheme.typography.bodySmall)
                        Text(
                            "Your window: ${checklist.participation.startDate.short()} – ${checklist.participation.endDate.long()}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                // Amount goals: short days can be made up later, so show the running total vs. plan.
                progress.goals.forEach { GoalSummary(it, catchUp = catchUp != CatchUpMode.OFF) }
                // Only amounts can be caught up, so the setting only exists with measurable tasks.
                if (hasMeasurable) CatchUpSetting(catchUp, onCatchUpChange)
            }
        }
    }
}

/** "Catch up on missed amounts": off, or how missed amounts come back on later days. */
@Composable
private fun CatchUpSetting(mode: CatchUpMode, onChange: (CatchUpMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().clickable { open = true }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("Catch up on missed amounts", style = MaterialTheme.typography.labelLarge)
            Text(mode.label, style = MaterialTheme.typography.bodySmall)
        }
        Icon(PhosphorIcons.Regular.CaretDown, contentDescription = "Change")
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CatchUpMode.entries.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label, fontWeight = if (option == mode) FontWeight.Bold else null) },
                    onClick = { open = false; if (option != mode) onChange(option) },
                )
            }
        }
    }
}

/** Shown before catch-up is turned on: carrying work over piles up fast, and there are kinder options. */
@Composable
private fun CatchUpWarningDialog(mode: CatchUpMode, onEnable: () -> Unit, onRestart: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Catch up on missed amounts?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Missed amounts will come back: ${mode.label.lowercase()}. Checkbox tasks can't be caught up.")
                Text(
                    "Moving things to later days can get exhausting quickly. If you've fallen far behind, " +
                        "restarting the challenge may be the better choice – or simply accept that not reaching " +
                        "100 % is okay. Every bit you did still counts.",
                )
            }
        },
        confirmButton = { TextButton(onClick = onEnable) { Text("Turn on") } },
        dismissButton = {
            Row {
                TextButton(onClick = onRestart) { Text("Restart from today") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
    )
}

/** Did they do it day by day, or spread missed work over other days? */
@Composable
private fun ConsistencyCard(checklist: DayChecklist) {
    OnCard {
        Card(
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            ConsistencyOverview(checklist.progress.spread, modifier = Modifier.padding(16.dp))
        }
    }
}

@Composable
private fun DayChecklistCard(
    checklist: DayChecklist,
    onToggle: (taskId: String, done: Boolean) -> Unit,
    onLogAmount: (taskId: String, amount: Int) -> Unit,
    timer: TimerActions? = null,
    diary: DiaryActions? = null,
    isToday: Boolean = false,
    onShare: (() -> Unit)? = null,
) {
    OnCard {
        Card(
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Day ${checklist.dayNumber} · ${checklist.date.long()}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    if (onShare != null) {
                        IconButton(onClick = onShare) {
                            Icon(PhosphorIcons.Regular.ImageSquare, contentDescription = "Share this day as an image")
                        }
                    }
                }
                if (!checklist.editable) {
                    Text(
                        text = "You can tick tasks of today and earlier days while the challenge runs.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                if (checklist.tasks.isEmpty()) Text("Rest day – nothing to do.", modifier = Modifier.padding(top = 8.dp))
                DayTaskList(checklist.tasks, checklist.editable, onToggle, onLogAmount, timer)
                DayDiaryRow(
                    note = checklist.note,
                    photos = checklist.photos,
                    actions = diary,
                    placeholder = if (isToday) "How did today go?" else "How did this day go?",
                )
            }
        }
    }
}

/** A tracking-only project: its total time and whether its tasks are offered in the tracker. */
@Composable
private fun TrackingProjectCard(project: TrackingProject, onInTracker: (Boolean) -> Unit) {
    OnCard {
        Card(
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${formatDuration(project.totalMillis)} tracked", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "A project for time tracking: it isn't on Today and has no daily checklist. Pick its tasks in the tracker.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Show in tracker", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (project.inTracker) "Its tasks can be picked in the tracker." else "Switched off: its tasks aren't offered. Its time still counts.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(checked = project.inTracker, onCheckedChange = onInTracker)
                }
            }
        }
    }
}

/** One task of a tracking-only project with its tracked time and its tracker switch. */
@Composable
private fun TrackingTaskRow(task: TrackingProjectTask, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(task.title, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(formatDuration(task.trackedMillis), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = !task.hidden, enabled = enabled, onCheckedChange = onChange)
    }
}

/** Shows what participants will do, for people who haven't joined yet. */
@Composable
private fun TaskPreview(state: ChallengeDetailUiState) {
    val challenge = state.challenge ?: return
    OnCard {
        Card(
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when (challenge.scheduleMode) {
                    ScheduleMode.DAILY_REPEAT -> {
                        Text("Every day", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        state.tasksByDay[null].orEmpty().forEach { Text("•  " + it.previewLabel()) }
                    }

                    ScheduleMode.DAY_PLAN -> {
                        // Repeating tasks of the plan come back on several days, by their rule.
                        state.tasksByDay[null]?.takeIf { it.isNotEmpty() }?.let { repeating ->
                            Text("Repeating", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            repeating.forEach { Text("•  " + it.previewLabel() + " · " + it.recurrence.describeRecurrence()) }
                        }
                        val days = state.tasksByDay.keys.filterNotNull().sorted()
                        days.take(PREVIEW_DAYS).forEach { day ->
                            Text("Day ${day + 1}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            state.tasksByDay[day].orEmpty().forEach { Text("•  " + it.previewLabel()) }
                        }
                        if (days.size > PREVIEW_DAYS) {
                            Text("+ ${plural(days.size - PREVIEW_DAYS, "more day")} with tasks", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

/** "Write (1,000 words a day)" or "Sleep (8 h a day)" for measurable tasks, otherwise just the title. */
private fun TaskTemplate.previewLabel(): String = target?.let {
    val amount = if (timed) formatDuration(it * MILLIS_PER_MINUTE) else "${formatAmount(it)} ${unit.orEmpty()}"
    "$title ($amount a day)"
} ?: title

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(confirmLabel, color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        containerColor = MaterialTheme.colorScheme.surface,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurface,
    )
}
