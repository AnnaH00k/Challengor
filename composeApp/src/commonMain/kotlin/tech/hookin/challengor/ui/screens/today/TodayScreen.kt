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
import androidx.compose.foundation.background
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
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import com.adamglin.phosphoricons.regular.CheckCircle
import com.adamglin.phosphoricons.regular.ShareNetwork
import com.adamglin.phosphoricons.regular.SignOut
import com.adamglin.phosphoricons.regular.Trash
import kotlin.math.abs
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.components.AdFormat
import tech.hookin.challengor.ui.components.AdPlacement
import tech.hookin.challengor.ui.components.AdSlot
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.RewardedPlacement
import tech.hookin.challengor.ui.components.SectionTitle
import tech.hookin.challengor.ui.components.diary.DayDiaryRow
import tech.hookin.challengor.ui.components.diary.DiaryActions
import tech.hookin.challengor.ui.components.gamification.StreakChip
import tech.hookin.challengor.ui.components.gamification.StreakWeekStrip
import tech.hookin.challengor.ui.components.notifications.NotificationPermissionHint
import tech.hookin.challengor.ui.components.rememberAdGate
import tech.hookin.challengor.ui.components.rewardedAdsAvailable
import tech.hookin.challengor.ui.screens.challenge.ConfirmDialog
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
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var pending by remember { mutableStateOf<Pair<CardAction, DayChecklist>?>(null) }
    val onAction = { action: CardAction, item: DayChecklist -> pending = action to item }

    // One watched video hides the banners on Today until midnight.
    val container = LocalAppContainer.current
    val adFreeOn by container.preferences.todayAdFreeOn.collectAsStateWithLifecycle()
    val adFree = adFreeOn == container.clock.today()
    val adGate = rememberAdGate(RewardedPlacement.TODAY_AD_FREE)
    val onHideAds = { adGate { container.preferences.setTodayAdFree(container.clock.today()) } }

    // Horizontal swipes that don't start on a card switch the day; cards consume their own drags first.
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
                dayContent(state, viewModel, onAction, onOpenChallenge, onCreate, onExplore, onShareDay, adFree, onHideAds)
            }
        }
    }

    pending?.let { (action, item) -> ConfirmCardAction(action, item, viewModel) { pending = null } }
    DiaryShortcut(uiState, viewModel)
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
    onAction: (CardAction, DayChecklist) -> Unit,
    onOpenChallenge: (String) -> Unit,
    onCreate: () -> Unit,
    onExplore: () -> Unit,
    onShareDay: (participationId: String, date: LocalDate) -> Unit,
    adFree: Boolean,
    onHideAds: () -> Unit,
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
            StreakChip(state.streak)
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

    state.active.forEach { item ->
        item(key = item.participation.id) {
            SwipeableChallengeCard(item, onAction) {
                ChecklistCard(
                    item = item,
                    isToday = state.isTodaySelected,
                    onOpen = { onOpenChallenge(item.challenge.id) },
                    onToggle = { taskId, done -> viewModel.setDone(item.participation.id, taskId, item.date, done) },
                    onLogAmount = { taskId, amount -> viewModel.logAmount(item.participation.id, taskId, item.date, amount) },
                    onShare = { onShareDay(item.participation.id, item.date) },
                    timer = viewModel.timerActions(item.participation.id, item.date),
                    diary = if (item.editable) viewModel.diaryActions(item.participation.id, item.date) else null,
                )
            }
        }
        adAfter(item.participation.id)
    }

    if (state.upcoming.isNotEmpty()) {
        item { SectionTitle("Starting soon") }
        state.upcoming.forEach { item ->
            item(key = "upcoming-" + item.participation.id) {
                SwipeableChallengeCard(item, onAction) {
                    ChecklistCard(
                        item = item,
                        isToday = false,
                        onOpen = { onOpenChallenge(item.challenge.id) },
                        onToggle = { _, _ -> },
                        onLogAmount = { _, _ -> },
                        subtitle = "Starts ${item.participation.startDate.long()}",
                    )
                }
            }
            adAfter("upcoming-" + item.participation.id)
        }
    }
}

@Composable
private fun ConfirmCardAction(action: CardAction, item: DayChecklist, viewModel: TodayViewModel, onClose: () -> Unit) {
    when (action) {
        CardAction.DELETE -> ConfirmDialog(
            title = "Delete challenge?",
            text = "All data for \"${item.challenge.title}\" will be lost – for you and everyone taking part. This can't be undone.",
            confirmLabel = "Delete",
            onConfirm = { onClose(); viewModel.delete(item.challenge.id) },
            onDismiss = onClose,
        )
        CardAction.LEAVE -> ConfirmDialog(
            title = "Leave challenge?",
            text = "\"${item.challenge.title}\" will disappear from your Today page. " +
                "You can join again any time from the challenge page and start fresh.",
            confirmLabel = "Leave",
            onConfirm = { onClose(); viewModel.leave(item.challenge.id) },
            onDismiss = onClose,
        )
    }
}

private val DaySwipeThreshold = 72.dp
private const val DragResistance = 0.5f
internal const val DayTransitionMillis = 300

private enum class CardAction { LEAVE, DELETE }

/**
 * Swipe right to leave; swipe left to delete your own challenge (or leave someone else's).
 * The card always snaps back – the action only happens after the confirm dialog.
 */
@Composable
private fun SwipeableChallengeCard(
    item: DayChecklist,
    onAction: (CardAction, DayChecklist) -> Unit,
    content: @Composable () -> Unit,
) {
    val state = rememberSwipeToDismissBoxState(positionalThreshold = { it * 0.4f })
    fun actionFor(direction: SwipeToDismissBoxValue) =
        if (direction == SwipeToDismissBoxValue.EndToStart && item.isOwn) CardAction.DELETE else CardAction.LEAVE

    // A completed swipe asks for confirmation and puts the card straight back.
    LaunchedEffect(state.currentValue) {
        val direction = state.currentValue
        if (direction != SwipeToDismissBoxValue.Settled) {
            onAction(actionFor(direction), item)
            state.reset()
        }
    }

    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            val direction = state.dismissDirection
            if (direction != SwipeToDismissBoxValue.Settled) {
                val delete = actionFor(direction) == CardAction.DELETE
                val colors = MaterialTheme.colorScheme
                val tint = if (delete) colors.onErrorContainer else colors.onSecondaryContainer
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CardDefaults.shape)
                        .background(if (delete) colors.errorContainer else colors.secondaryContainer)
                        .padding(horizontal = 24.dp),
                    contentAlignment = if (direction == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            imageVector = if (delete) PhosphorIcons.Regular.Trash else PhosphorIcons.Regular.SignOut,
                            contentDescription = null,
                            tint = tint,
                        )
                        Text(
                            text = if (delete) "Delete" else "Leave",
                            color = tint,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        },
    ) {
        content()
    }
}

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
) {
    OnCard {
        Card(
            onClick = onOpen,
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                // Only today's part: the whole goal and overall progress live on the challenge page.
                Text(
                    text = item.challenge.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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

/** Asks once, on Today, to allow notifications for the good-morning overview and the countdown. */
@Composable
private fun NotificationPrompt() {
    val preferences = LocalAppContainer.current.preferences
    val dismissed by preferences.notificationPromptDismissed.collectAsStateWithLifecycle()
    val settings by preferences.notifications.collectAsStateWithLifecycle()
    if (dismissed || !(settings.morningEnabled || settings.countdownEnabled)) return
    NotificationPermissionHint(onDismiss = preferences::dismissNotificationPrompt)
}
