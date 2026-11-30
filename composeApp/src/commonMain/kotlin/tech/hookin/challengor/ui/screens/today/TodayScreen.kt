package tech.hookin.challengor.ui.screens.today

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretDown
import com.adamglin.phosphoricons.regular.CheckCircle
import com.adamglin.phosphoricons.regular.ShareNetwork
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.viewmodel.compose.viewModel
import tech.hookin.challengor.ui.components.MaxContentWidth
import tech.hookin.challengor.ui.screens.today.tracker.TrackerScreen
import tech.hookin.challengor.ui.screens.today.tracker.TrackerViewModel
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.navigation.DemoLaunch
import tech.hookin.challengor.ui.navigation.ScreenshotRoute
import tech.hookin.challengor.ui.components.AdFormat
import tech.hookin.challengor.ui.components.AdPlacement
import tech.hookin.challengor.ui.components.AdSlot
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.RewardedPlacement
import tech.hookin.challengor.ui.components.SectionTitle
import tech.hookin.challengor.ui.components.diary.DayDiaryRow
import tech.hookin.challengor.ui.components.diary.DiaryActions
import tech.hookin.challengor.ui.components.gamification.DayCompleteCelebration
import tech.hookin.challengor.ui.components.gamification.StreakChip
import tech.hookin.challengor.ui.components.gamification.StreakSheet
import tech.hookin.challengor.ui.components.gamification.StreakWeekStrip
import tech.hookin.challengor.ui.components.notifications.NotificationPermissionHint
import tech.hookin.challengor.ui.components.rememberAdGate
import tech.hookin.challengor.ui.components.rewardedAdsAvailable
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.utils.long

@Composable
fun TodayScreen(
    viewModel: TodayViewModel,
    onOpenChallenge: (String) -> Unit,
    onCreate: () -> Unit,
    onExplore: () -> Unit,
    onShareDay: (participationId: String, date: LocalDate) -> Unit = { _, _ -> },
    onOpenTimeStats: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    // Checklist (the day's tasks) or tracker (Clockify-style time tracking); kept across recreation.
    // Debug screenshots of the tracker start there.
    var mode by rememberSaveable { mutableStateOf(if (DemoLaunch.route == ScreenshotRoute.TRACKER) TodayMode.TRACKER else TodayMode.CHECKLIST) }
    // One watched video hides the banners on Today until midnight.
    val container = LocalAppContainer.current
    val adFreeOn by container.preferences.todayAdFreeOn.collectAsStateWithLifecycle()
    val adFree = adFreeOn == container.clock.today()
    val adGate = rememberAdGate(RewardedPlacement.TODAY_AD_FREE)
    val onHideAds = { adGate { container.preferences.setTodayAdFree(container.clock.today()) } }

    // Tapping the streak shows it with its freezes; a freeze is earned by watching a video.
    // Open from the start for the debug screenshot of the streak sheet.
    var streakOpen by remember { mutableStateOf(DemoLaunch.route == ScreenshotRoute.STREAK) }
    val freezeGate = rememberAdGate(RewardedPlacement.STREAK_FREEZE)

    // Horizontal swipes switch the day. Cards don't swipe; leaving and deleting live on the challenge page.
    // While dragging, the page follows the finger (with some resistance) and fades slightly.
    val swipeThreshold = with(LocalDensity.current) { DaySwipeThreshold.toPx() }
    val shiftDays by rememberUpdatedState(viewModel::shiftDays)
    val dragOffset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val springBack = { scope.launch { dragOffset.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy)) } }
    val daySwipe = Modifier.pointerInput(Unit) {
        var dragged = 0f
        detectHorizontalDragGestures(
            onDragStart = { dragged = 0f },
            onDragEnd = {
                if (abs(dragged) > swipeThreshold) {
                    shiftDays(if (dragged < 0) 1 else -1)
                    // The slide transition takes over; ease the leftover drag offset out alongside it.
                    scope.launch { dragOffset.animateTo(0f, tween(DayTransitionMillis, easing = FastOutSlowInEasing)) }
                } else {
                    springBack()
                }
            },
            onDragCancel = { springBack() },
            onHorizontalDrag = { change, amount ->
                change.consume()
                dragged += amount
                scope.launch { dragOffset.snapTo(dragged * DragResistance) }
            },
        )
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            TodayModeRow(
                selected = mode,
                onSelect = { mode = it },
                modifier = Modifier
                    .widthIn(max = MaxContentWidth)
                    .fillMaxWidth()
                    .padding(start = 16.dp, top = 12.dp, end = 16.dp),
            )
        }
        Box(modifier = Modifier.weight(1f)) {
            when (mode) {
                TodayMode.CHECKLIST -> ChecklistMode(
                    uiState, viewModel, daySwipe, dragOffset, onOpenChallenge, onCreate, onExplore, onShareDay, adFree, onHideAds,
                ) { streakOpen = true }
                TodayMode.TRACKER -> TrackerScreen(
                    viewModel = viewModel(key = "tracker-${viewModel.userId}") { TrackerViewModel(container, viewModel.userId) },
                    onOpenTimeStats = onOpenTimeStats,
                )
            }
        }
    }

    DiaryShortcut(uiState, viewModel)
    if (streakOpen) {
        StreakSheet(uiState.streak, onEarnFreeze = { freezeGate(viewModel::earnFreeze) }, onDismiss = { streakOpen = false })
    }
}

/** The two modes of the Today tab, picked with the segmented row at its top. */
enum class TodayMode(val label: String) {
    CHECKLIST("Checklist"),
    TRACKER("Tracker"),
}

/** Segments in brand colours, like the Explore hub's: the selected one is filled. */
@Composable
private fun TodayModeRow(selected: TodayMode, onSelect: (TodayMode) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        TodayMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = mode == selected,
                onClick = { onSelect(mode) },
                shape = SegmentedButtonDefaults.itemShape(index, TodayMode.entries.size),
                icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.primary,
                    activeContentColor = colors.onPrimary,
                    inactiveContainerColor = colors.background,
                    inactiveContentColor = colors.onBackground,
                ),
            ) { Text(mode.label) }
        }
    }
}

/** The day's checklists, swiped from day to day. */
@Composable
private fun ChecklistMode(
    uiState: TodayUiState,
    viewModel: TodayViewModel,
    daySwipe: Modifier,
    dragOffset: Animatable<Float, *>,
    onOpenChallenge: (String) -> Unit,
    onCreate: () -> Unit,
    onExplore: () -> Unit,
    onShareDay: (participationId: String, date: LocalDate) -> Unit,
    adFree: Boolean,
    onHideAds: () -> Unit,
    onOpenStreak: () -> Unit,
) {
    // Finished checklists are tucked away under a "Done" header; open or closed stays across days.
    var doneExpanded by rememberSaveable { mutableStateOf(false) }

    // Celebrate whenever the shown day turns complete: ticking the last task, again after un-ticking,
    // on past days too. Opening the tab on, or swiping to, a day that is already complete does not count.
    var celebrate by remember { mutableStateOf(false) }
    var lastSeen by remember { mutableStateOf<Pair<LocalDate, Boolean>?>(null) }
    // The debug screenshot of a completed day celebrates it once, though it opens already complete.
    var demoCelebrate by remember { mutableStateOf(DemoLaunch.route == ScreenshotRoute.DONE) }
    LaunchedEffect(uiState.selectedDate, uiState.allDayDone) {
        val before = lastSeen
        if (uiState.allDayDone && before != null && before.first == uiState.selectedDate && !before.second) {
            celebrate = true
        }
        if (uiState.allDayDone && demoCelebrate) {
            demoCelebrate = false
            celebrate = true
        }
        lastSeen = uiState.selectedDate to uiState.allDayDone
    }
    if (celebrate) {
        DayCompleteCelebration(isToday = uiState.isTodaySelected, onDismiss = { celebrate = false })
    }

    Box(modifier = daySwipe.fillMaxSize()) {
        AnimatedContent(
            targetState = uiState,
            contentKey = { it.selectedDate },
            transitionSpec = {
                val forward = targetState.selectedDate > initialState.selectedDate
                dayTransition(forward)
            },
            label = "day",
        ) { state ->
            ContentList(
                modifier = Modifier.graphicsLayer {
                    translationX = dragOffset.value
                    alpha = 1f - (abs(dragOffset.value) / size.width).coerceAtMost(0.4f)
                },
            ) {
                dayContent(
                    state, viewModel, onOpenChallenge, onCreate, onExplore, onShareDay, adFree, onHideAds, onOpenStreak,
                    doneExpanded = doneExpanded,
                    onToggleDone = { doneExpanded = !doneExpanded },
                )
            }
        }
    }
}

/** The new day slides in from the side swiped towards; the old one drifts away, shrinking and fading. */
private fun dayTransition(forward: Boolean): ContentTransform {
    val sign = if (forward) 1 else -1
    val slide = tween<IntOffset>(DayTransitionMillis, easing = FastOutSlowInEasing)
    val fade = tween<Float>(DayTransitionMillis, easing = FastOutSlowInEasing)
    return ContentTransform(
        targetContentEnter = slideInHorizontally(slide) { sign * it } + fadeIn(fade),
        initialContentExit = slideOutHorizontally(slide) { -sign * it / 3 } + fadeOut(fade) + scaleOut(fade, targetScale = 0.95f),
        sizeTransform = SizeTransform(clip = true),
    )
}

private fun LazyListScope.dayContent(
    state: TodayUiState,
    viewModel: TodayViewModel,
    onOpenChallenge: (String) -> Unit,
    onCreate: () -> Unit,
    onExplore: () -> Unit,
    onShareDay: (participationId: String, date: LocalDate) -> Unit,
    adFree: Boolean,
    onHideAds: () -> Unit,
    onOpenStreak: () -> Unit,
    doneExpanded: Boolean,
    onToggleDone: () -> Unit,
) {
    if (state.isEmpty) {
        item {
            EmptyState(text = "You are not taking part in any challenge yet.")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            ) {
                OutlinedButton(onClick = onExplore) { Text("Explore challenges") }
                OutlinedButton(onClick = onCreate) { Text("Create one") }
            }
        }
        return
    }

    if (state.isTodaySelected) {
        item(key = "notifications") { NotificationPrompt() }
    }

    item(key = "streak") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        ) {
            StreakChip(state.streak, onClick = onOpenStreak)
            StreakWeekStrip(state.streak, selected = state.selectedDate, onSelect = viewModel::selectDate)
        }
    }

    if (state.tasksTotal > 0) {
        item { DayProgress(state) }
    }

    if (adFree) {
        item(key = "ad-free") {
            Text(
                "No ads on Today until midnight – thanks for watching!",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }

    if (state.active.isEmpty()) {
        item { EmptyState(text = "Nothing scheduled on this day.") }
    }

    // One banner after every challenge; the first one offers to hide them all for today.
    var firstAd = true
    fun LazyListScope.adAfter(key: String) {
        if (adFree) return
        val offerHiding = firstAd
        firstAd = false
        item(key = "ad-$key") {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                AdSlot(AdPlacement.TODAY_FEED, AdFormat.BANNER)
                if (offerHiding && rewardedAdsAvailable) {
                    TextButton(onClick = onHideAds) { Text("No ads here today? Watch one video") }
                }
            }
        }
    }

    @Composable
    fun LazyItemScope.DayCard(item: DayChecklist) {
        ChecklistCard(
            item = item,
            isToday = state.isTodaySelected,
            onOpen = { onOpenChallenge(item.challenge.id) },
            onToggle = { taskId, done -> viewModel.setDone(item.participation.id, taskId, item.date, done) },
            onLogAmount = { taskId, amount -> viewModel.logAmount(item.participation.id, taskId, item.date, amount) },
            onShare = { onShareDay(item.participation.id, item.date) },
            timer = viewModel.timerActions(item.participation.id, item.date),
            diary = if (item.editable) viewModel.diaryActions(item.participation.id, item.date) else null,
            modifier = Modifier.animateItem(),
        )
    }

    state.open.forEach { item ->
        // Same key in both sections, so a card glides between them when it is ticked off or reopened.
        item(key = item.participation.id) { DayCard(item) }
        adAfter(item.participation.id)
    }

    if (state.finished.isNotEmpty()) {
        item(key = "done-header") {
            DoneHeader(
                count = state.finished.size,
                isToday = state.isTodaySelected,
                expanded = doneExpanded,
                onToggle = onToggleDone,
                modifier = Modifier.animateItem(),
            )
        }
        if (doneExpanded) {
            state.finished.forEach { item ->
                item(key = item.participation.id) { DayCard(item) }
            }
        }
    }

    if (state.upcoming.isNotEmpty()) {
        item { SectionTitle("Starting soon") }
        state.upcoming.forEach { item ->
            item(key = "upcoming-" + item.participation.id) {
                ChecklistCard(
                    item = item,
                    isToday = false,
                    onOpen = { onOpenChallenge(item.challenge.id) },
                    onToggle = { _, _ -> },
                    onLogAmount = { _, _ -> },
                    subtitle = "Starts ${item.participation.startDate.long()}",
                )
            }
            adAfter("upcoming-" + item.participation.id)
        }
    }
}

private val DaySwipeThreshold = 72.dp
private const val DragResistance = 0.5f
internal const val DayTransitionMillis = 300

@Composable
private fun DayProgress(state: TodayUiState) {
    val suffix = when {
        state.isTodaySelected -> " today"
        state.selectedDate > state.today -> " – upcoming"
        else -> ""
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("${state.tasksDone} of ${state.tasksTotal} tasks done$suffix")
        LinearProgressIndicator(
            progress = { state.tasksDone.toFloat() / state.tasksTotal },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.outlineVariant,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}

@Composable
private fun ChecklistCard(
    item: DayChecklist,
    isToday: Boolean,
    onOpen: () -> Unit,
    onToggle: (taskId: String, done: Boolean) -> Unit,
    onLogAmount: (taskId: String, amount: Int) -> Unit,
    subtitle: String? = null,
    timer: TimerActions? = null,
    diary: DiaryActions? = null,
    onShare: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    // A finished day sits lower and in a softer tint, so it reads as checked off.
    val finished = item.allDone
    OnCard {
        Card(
            onClick = onOpen,
            modifier = modifier.fillMaxWidth().neumorphic(CardDefaults.shape, elevation = if (finished) 2.dp else 6.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (finished) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                contentColor = if (finished) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
            ),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Only today's part: the whole goal and overall progress live on the challenge page.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (finished) {
                        Icon(
                            PhosphorIcons.Regular.CheckCircle,
                            contentDescription = "Done",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        text = item.challenge.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = subtitle ?: "Day ${item.dayNumber} of ${item.progress.days.size}",
                    style = MaterialTheme.typography.labelMedium,
                )
                if (item.tasks.isEmpty()) {
                    Text("Rest day – nothing to do.", style = MaterialTheme.typography.bodySmall)
                }
                DayTaskList(item.tasks, item.editable, onToggle, onLogAmount, timer)
                val hasDiary = item.note.isNotBlank() || item.photos.isNotEmpty()
                if ((item.allDone && item.editable) || (onShare != null && hasDiary)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (item.allDone) {
                            Icon(PhosphorIcons.Regular.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text(if (isToday) "All done for today" else "All done", style = MaterialTheme.typography.labelLarge)
                        }
                        Spacer(Modifier.weight(1f))
                        // Finishing a day is the moment people want to show it, so sharing sits right here.
                        if (onShare != null) {
                            TextButton(onClick = onShare) {
                                Icon(PhosphorIcons.Regular.ShareNetwork, contentDescription = null, modifier = Modifier.size(18.dp))
                                Text("Share your day", modifier = Modifier.padding(start = 6.dp))
                            }
                        }
                    }
                }
                DayDiaryRow(
                    note = item.note,
                    photos = item.photos,
                    actions = diary,
                    placeholder = if (isToday) "How did today go?" else "How did this day go?",
                )
            }
        }
    }
}

/** The collapsible header of the day's finished checklists. */
@Composable
private fun DoneHeader(count: Int, isToday: Boolean, expanded: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier) {
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "done-caret")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(PhosphorIcons.Regular.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(
            if (isToday) "Done today ($count)" else "Done ($count)",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.weight(1f),
        )
        Icon(
            PhosphorIcons.Regular.CaretDown,
            contentDescription = if (expanded) "Hide finished challenges" else "Show finished challenges",
            tint = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.rotate(rotation),
        )
    }
}

/** Asks once, on Today, to allow notifications for the good-morning overview and the countdown. */
@Composable
private fun NotificationPrompt() {
    val preferences = LocalAppContainer.current.preferences
    val dismissed by preferences.notificationPromptDismissed.collectAsStateWithLifecycle()
    val settings by preferences.notifications.collectAsStateWithLifecycle()
    if (dismissed || !(settings.morningEnabled || settings.countdownEnabled)) return
    NotificationPermissionHint(onDismiss = preferences::dismissNotificationPrompt)
}
