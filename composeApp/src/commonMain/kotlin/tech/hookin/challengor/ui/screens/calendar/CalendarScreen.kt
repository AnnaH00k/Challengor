@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.ui.screens.calendar

import tech.hookin.challengor.ui.theme.PlainBackdrop
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.adamglin.phosphoricons.regular.CaretDown
import tech.hookin.challengor.ui.screens.stats.TimeStatsScreen
import tech.hookin.challengor.ui.screens.stats.TimeStatsViewModel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretLeft
import com.adamglin.phosphoricons.regular.CaretRight
import com.adamglin.phosphoricons.regular.CalendarPlus
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.components.AdFormat
import tech.hookin.challengor.ui.components.AdPlacement
import tech.hookin.challengor.ui.components.AdSlot
import tech.hookin.challengor.ui.screens.today.LocalFocusLauncher
import tech.hookin.challengor.ui.navigation.ScreenshotRoute
import tech.hookin.challengor.ui.screens.today.tracker.EntrySheet
import tech.hookin.challengor.ui.screens.today.tracker.TrackerScreen
import tech.hookin.challengor.ui.screens.today.tracker.TrackerViewModel
import tech.hookin.challengor.ui.screens.today.tracker.editEntryDraft
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val CLOCK_TICK_MILLIS = 30_000L

/** The three modes of the Calendar tab, picked with the small switch in the top bar. */
enum class CalendarTabMode(val label: String) {
    CALENDAR("Calendar"),
    TRACKER("Tracker"),
    REPORTS("Reports"),
}

/** The mode the Calendar tab starts in: debug screenshots of the tracker start there. */
fun initialCalendarTabMode(route: ScreenshotRoute?): CalendarTabMode =
    if (route == ScreenshotRoute.TRACKER) CalendarTabMode.TRACKER else CalendarTabMode.CALENDAR

/**
 * The Calendar tab: the calendar itself, the tracker (Clockify-style time tracking) or the reports
 * (time statistics). The switch for [mode] sits in the dashboard's top bar ([CalendarModeSwitch]).
 * [onOpenChallengeStats] opens one challenge's reports from the breakdown.
 */
@Composable
fun CalendarScreen(
    userId: String,
    mode: CalendarTabMode,
    onOpenChallengeStats: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val container = LocalAppContainer.current
    // Patterns and animations behind the busy calendar grid would only distract.
    PlainBackdrop()
    Box(modifier = modifier.fillMaxSize()) {
        when (mode) {
            CalendarTabMode.CALENDAR -> CalendarView(userId, showAd = true)
            CalendarTabMode.TRACKER -> TrackerScreen(
                viewModel = viewModel(key = "tracker-$userId") { TrackerViewModel(container, userId) },
            )
            CalendarTabMode.REPORTS -> TimeStatsScreen(
                viewModel = viewModel(key = "reports-$userId") { TimeStatsViewModel(container, userId, null) },
                onBack = {},
                onOpenChallengeStats = onOpenChallengeStats,
                embedded = true,
            )
        }
    }
}

/**
 * A small three-way switch for the top bar: 32dp tall, short labels, the selected one filled.
 * Kept small so the calendar below gets most of the screen.
 */
@Composable
fun CalendarModeSwitch(selected: CalendarTabMode, onSelect: (CalendarTabMode) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(shape)
            .border(1.dp, colors.outline, shape)
            .selectableGroup(),
    ) {
        CalendarTabMode.entries.forEachIndexed { index, entry ->
            val active = entry == selected
            if (index > 0) Box(Modifier.width(1.dp).fillMaxHeight().background(colors.outline))
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .background(if (active) colors.primary else colors.background)
                    .selectable(selected = active, role = Role.Tab, onClick = { onSelect(entry) })
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    entry.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) colors.onPrimary else colors.onBackground,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * The calendar view: the user's events in a day, week or month view, with each day's challenge tasks as
 * one count badge. Tapping an empty hour plans an event there; the badge opens the day's tasks, to tick
 * them off and plan them into the day. Events and tracked time move by dragging them and change length
 * by dragging an edge; holding an event (or right-clicking it) offers to copy it, recolour or edit it.
 * A short message says when something can't change.
 * Focus mode opens through [LocalFocusLauncher], like on Today.
 * Used by the Calendar tab and the one-page dashboard; [viewModelKey] lets the dashboard keep its own
 * day/week/month choice. It doesn't call `PlainBackdrop()`: the screen around it decides that.
 * [showAd] puts one banner under the grid, outside its scroll and drag area (only the Calendar tab).
 */
@Composable
internal fun CalendarView(
    userId: String,
    modifier: Modifier = Modifier,
    viewModelKey: String = "calendar-$userId",
    showAd: Boolean = false,
) {
    val container = LocalAppContainer.current
    val viewModel = viewModel(key = viewModelKey) { CalendarViewModel(container, userId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val export = rememberDeviceCalendarExport()
    val focus = LocalFocusLauncher.current

    var sheet by remember { mutableStateOf<SheetTarget?>(null) }
    var taskDetails by remember { mutableStateOf<CalendarTask?>(null) }
    // The day whose task sheet is open, from its count badge.
    var dayTasks by remember { mutableStateOf<LocalDate?>(null) }
    // Tracked time that was tapped: edited if it still can be, else its details.
    var tracked by remember { mutableStateOf<TrackedBlock?>(null) }
    var nowMillis by remember { mutableLongStateOf(viewModel.nowMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(CLOCK_TICK_MILLIS)
            nowMillis = viewModel.nowMillis()
        }
    }

    fun nowHourIfToday(date: LocalDate): Int? {
        val now = Instant.fromEpochMilliseconds(nowMillis).toLocalDateTime(state.timeZone)
        return now.hour.takeIf { now.date == date }
    }

    val startTimer: ((TaskLink, LocalDate) -> Unit)? = focus?.let { open ->
        { link, date ->
            if (viewModel.startTimer(link, date)) {
                sheet = null
                taskDetails = null
                dayTasks = null
                open(link.participationId, link.taskTemplateId, date)
            }
        }
    }
    val schedule = { task: CalendarTask ->
        taskDetails = null
        dayTasks = null
        sheet = SheetTarget.New(newEventFor(task, state.linkable, nowHourIfToday(task.date)))
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun tell(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }
    fun duplicate(eventId: String, start: LocalDateTime): Boolean =
        viewModel.duplicate(eventId, start).also { copied ->
            // The copy lands beside the original, so a short "Copied" says enough.
            tell(if (copied) "Copied" else "This event can't be copied")
        }

    val actions = CalendarActions(
        onCreateAt = { date, hour -> sheet = SheetTarget.New(newEventAt(date, hour)) },
        onOpenEvent = { sheet = SheetTarget.Existing(it.event.id, it.firstDay) },
        onOpenDay = viewModel::openDay,
        onOpenDayTasks = { dayTasks = it },
        onOpenTracked = { tracked = it },
        onMoveEvent = { occurrence, from, to ->
            if (!viewModel.move(occurrence.event.id, from, to)) tell("This event can't be moved there")
        },
        onResizeEvent = { occurrence, from, start, end ->
            if (!viewModel.reschedule(occurrence.event.id, from, start, end)) tell("This event can't be changed like that")
        },
        // A refused move or resize leaves the block where it was; the message says why.
        onMoveTracked = { block, startedAt, dayOffset ->
            viewModel.moveEntry(block.entry, startedAt, block.entry.date.plus(dayOffset, DateTimeUnit.DAY))?.let(::tell)
        },
        onResizeTracked = { block, startedAt, endedAt ->
            viewModel.resizeEntry(block.entry, startedAt, endedAt - startedAt)?.let(::tell)
        },
        onDuplicateEvent = { occurrence, start -> duplicate(occurrence.event.id, start) },
        onSetEventColor = { occurrence, colorIndex ->
            if (!viewModel.setColor(occurrence.event.id, colorIndex)) tell("This event's colour can't be changed")
        },
        onEditEvent = { sheet = SheetTarget.Existing(it.event.id, it.firstDay, editing = true) },
    )

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            CalendarHeader(
                title = state.title,
                mode = state.mode,
                onModeChange = viewModel::setMode,
                onShift = viewModel::shift,
                onToday = viewModel::goToToday,
                onNew = {
                    val date = state.anchor
                    sheet = SheetTarget.New(newEventAt(date, nowHourIfToday(date)?.let { (it + 1).coerceAtMost(23) } ?: 9))
                },
            )
            when (state.mode) {
                CalendarMode.DAY, CalendarMode.WEEK -> TimeGrid(state, nowMillis, actions, Modifier.weight(1f))
                CalendarMode.MONTH -> MonthGrid(
                    state,
                    onOpenDay = viewModel::openDay,
                    onOpenDayTasks = { dayTasks = it },
                    modifier = Modifier.weight(1f),
                )
            }
            // Below the grid, never over it: dragging and resizing events stays free.
            if (showAd) AdSlot(AdPlacement.CALENDAR, AdFormat.BANNER, Modifier.padding(vertical = 2.dp))
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }

    sheet?.let { target ->
        EventSheet(
            target = target,
            state = state,
            actions = SheetActions(
                onSaveNew = { viewModel.create(it) != null },
                onSave = { id, input -> viewModel.update(id, input) != null },
                onDelete = viewModel::delete,
                onExport = export,
                onToggleTask = viewModel::setTaskDone,
                onStartTimer = startTimer,
                onDuplicate = ::duplicate,
            ),
            onTargetChange = { sheet = it },
        )
    }
    dayTasks?.let { date ->
        DayTasksSheet(
            date = date,
            state = state,
            actions = DayTaskActions(
                onToggle = viewModel::setTaskDone,
                onDetails = { taskDetails = it },
                onSchedule = schedule,
                onStartTimer = startTimer?.let { start -> { task -> start(task.link, task.date) } },
            ),
            onDismiss = { dayTasks = null },
        )
    }
    tracked?.let { block ->
        if (block.editable && !block.running) {
            EntrySheet(
                title = "Edit tracked time",
                initial = remember(block.entry.id) { editEntryDraft(block.entry, block.task) },
                today = state.today,
                tasksOn = viewModel::tasksOn,
                problemWith = viewModel::problemWith,
                onSave = { task, description, date, startedAt, duration ->
                    viewModel.updateEntry(block.entry.id, task, description, date, startedAt, duration)
                },
                onDismiss = { tracked = null },
                onDelete = { viewModel.deleteEntry(block.entry.id) },
                projectsOn = viewModel::projectsOn,
                projectTask = viewModel::projectTask,
                billable = viewModel.entryBillable(block.entry.id),
                onBillable = { viewModel.setEntryBillable(block.entry.id, it) },
            )
        } else {
            TrackedEntrySheet(
                block = block,
                nowMillis = nowMillis,
                timeZone = state.timeZone,
                onStop = if (block.running) ({ viewModel.stopTimer(); tracked = null }) else null,
                onDismiss = { tracked = null },
                onDelete = if (block.deletable && !block.running) ({ viewModel.deleteEntry(block.entry.id); tracked = null }) else null,
                billable = viewModel.entryBillable(block.entry.id),
                onBillable = { viewModel.setEntryBillable(block.entry.id, it) },
            )
        }
    }
    taskDetails?.let { selected ->
        // Follow the live state, so ticking it off shows right away.
        val task = state.tasksOn(selected.date).find { it.link == selected.link } ?: selected
        TaskDetailsDialog(
            task = task,
            today = state.today,
            onToggle = { viewModel.setTaskDone(task, it) },
            onSchedule = { schedule(task) },
            onStartTimer = startTimer?.let { start -> { start(task.link, task.date) } },
            onDismiss = { taskDetails = null },
        )
    }
}

/**
 * One row: previous / month and year / next, "Today", a small Day · Week · Month picker and
 * a "new event" button. About 40dp tall, so the grid below gets the room.
 */
@Composable
private fun CalendarHeader(
    title: String,
    mode: CalendarMode,
    onModeChange: (CalendarMode) -> Unit,
    onShift: (Int) -> Unit,
    onToday: () -> Unit,
    onNew: () -> Unit,
) {
    val unit = when (mode) {
        CalendarMode.DAY -> "day"
        CalendarMode.WEEK -> "week"
        CalendarMode.MONTH -> "month"
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 4.dp),
    ) {
        IconButton(onClick = { onShift(-1) }, modifier = Modifier.size(36.dp)) {
            Icon(PhosphorIcons.Regular.CaretLeft, contentDescription = "Previous $unit")
        }
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onShift(1) }, modifier = Modifier.size(36.dp)) {
            Icon(PhosphorIcons.Regular.CaretRight, contentDescription = "Next $unit")
        }
        HeaderButton(onClick = onToday) { Text("Today", style = MaterialTheme.typography.labelLarge, maxLines = 1) }
        ViewPicker(mode, onModeChange)
        IconButton(onClick = onNew, modifier = Modifier.size(40.dp)) {
            Icon(PhosphorIcons.Regular.CalendarPlus, contentDescription = "New event")
        }
    }
}

/** A small text button, 32dp tall, narrower than Material's text button. */
@Composable
private fun HeaderButton(onClick: () -> Unit, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(percent = 50)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        modifier = Modifier
            .height(32.dp)
            .clip(shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 8.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) { content() }
    }
}

/** "Month ▾": opens a menu with Day, Week and Month. */
@Composable
private fun ViewPicker(selected: CalendarMode, onSelect: (CalendarMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        HeaderButton(onClick = { open = true }) {
            Text(selected.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            Icon(PhosphorIcons.Regular.CaretDown, contentDescription = "Change view", modifier = Modifier.size(14.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            CalendarMode.entries.forEach { entry ->
                DropdownMenuItem(
                    text = {
                        Text(entry.label, fontWeight = if (entry == selected) FontWeight.Bold else FontWeight.Normal)
                    },
                    onClick = {
                        open = false
                        onSelect(entry)
                    },
                )
            }
        }
    }
}
