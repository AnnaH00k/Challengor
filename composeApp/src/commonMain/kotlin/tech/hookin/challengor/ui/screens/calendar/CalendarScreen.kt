@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.ui.screens.calendar

import tech.hookin.challengor.ui.theme.PlainBackdrop
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import tech.hookin.challengor.domain.EventOccurrence
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.ui.LocalAppContainer
import tech.hookin.challengor.ui.components.MaxContentWidth
import tech.hookin.challengor.ui.screens.today.LocalFocusLauncher
import tech.hookin.challengor.ui.navigation.DemoLaunch
import tech.hookin.challengor.ui.navigation.ScreenshotRoute
import tech.hookin.challengor.ui.screens.today.tracker.EntrySheet
import tech.hookin.challengor.ui.screens.today.tracker.TrackerScreen
import tech.hookin.challengor.ui.screens.today.tracker.TrackerViewModel
import tech.hookin.challengor.ui.screens.today.tracker.editEntryDraft
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val CLOCK_TICK_MILLIS = 30_000L

/** The two modes of the Calendar tab, picked with the segmented row at its top. */
enum class CalendarTabMode(val label: String) {
    CALENDAR("Calendar"),
    TRACKER("Tracker"),
}

/**
 * The Calendar tab: the calendar itself or the tracker (Clockify-style time tracking), switched with
 * a segmented row at the top. [onOpenTimeStats] opens the tracker's reports.
 */
@Composable
fun CalendarScreen(userId: String, onOpenTimeStats: () -> Unit, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    // Patterns and animations behind the busy calendar grid would only distract.
    PlainBackdrop()
    // Kept across recreation; debug screenshots of the tracker start there.
    var mode by rememberSaveable { mutableStateOf(if (DemoLaunch.route == ScreenshotRoute.TRACKER) CalendarTabMode.TRACKER else CalendarTabMode.CALENDAR) }
    Column(modifier = modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
            TabModeRow(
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
                CalendarTabMode.CALENDAR -> CalendarView(userId)
                CalendarTabMode.TRACKER -> TrackerScreen(
                    viewModel = viewModel(key = "tracker-$userId") { TrackerViewModel(container, userId) },
                    onOpenTimeStats = onOpenTimeStats,
                )
            }
        }
    }
}

/** Segments in brand colours, like the Explore hub's: the selected one is filled. */
@Composable
private fun TabModeRow(selected: CalendarTabMode, onSelect: (CalendarTabMode) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        CalendarTabMode.entries.forEachIndexed { index, entry ->
            SegmentedButton(
                selected = entry == selected,
                onClick = { onSelect(entry) },
                shape = SegmentedButtonDefaults.itemShape(index, CalendarTabMode.entries.size),
                icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.primary,
                    activeContentColor = colors.onPrimary,
                    inactiveContainerColor = colors.background,
                    inactiveContentColor = colors.onBackground,
                ),
            ) { Text(entry.label) }
        }
    }
}

/**
 * The calendar view: the user's events in a day, week or month view, with each day's challenge tasks as
 * one count badge. Tapping an empty hour plans an event there; the badge opens the day's tasks, to tick
 * them off and plan them into the day. Events and tracked time move by long-pressing and dragging them;
 * a long press without moving offers to copy an event. A short message says when something can't move.
 * Focus mode opens through [LocalFocusLauncher], like on Today.
 */
@Composable
private fun CalendarView(userId: String, modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val viewModel = viewModel(key = "calendar-$userId") { CalendarViewModel(container, userId) }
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
    // The event whose copy waits for a day to be picked, from its long-press menu.
    var duplicating by remember { mutableStateOf<EventOccurrence?>(null) }
    fun duplicate(eventId: String, start: LocalDateTime): Boolean =
        viewModel.duplicate(eventId, start).also { copied ->
            tell(if (copied) "Copied to ${start.date.dayLabel()}" else "This event can't be copied there")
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
        // A refused move leaves the block where it was; the message says why.
        onMoveTracked = { block, startedAt, dayOffset ->
            viewModel.moveEntry(block.entry, startedAt, block.entry.date.plus(dayOffset, DateTimeUnit.DAY))?.let(::tell)
        },
        onDuplicateEvent = { occurrence, start -> duplicate(occurrence.event.id, start) },
        onPickDuplicateDay = { duplicating = it },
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
        }
        SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter))
    }

    duplicating?.let { occurrence ->
        val time = occurrence.start.toLocalDateTime(state.timeZone).time
        DatePickDialog(
            initial = occurrence.firstDay,
            onPick = { date ->
                duplicating = null
                duplicate(occurrence.event.id, LocalDateTime(date, time))
            },
            onDismiss = { duplicating = null },
        )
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
                // The copy lands beside the original, so a short "Copied" says enough.
                onDuplicate = { id, start ->
                    viewModel.duplicate(id, start).also { copied -> tell(if (copied) "Copied" else "This event can't be copied") }
                },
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
            )
        } else {
            TrackedEntrySheet(
                block = block,
                nowMillis = nowMillis,
                timeZone = state.timeZone,
                onStop = if (block.running) ({ viewModel.stopTimer(); tracked = null }) else null,
                onDismiss = { tracked = null },
                onDelete = if (block.deletable && !block.running) ({ viewModel.deleteEntry(block.entry.id); tracked = null }) else null,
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

/** Month and year, previous / today / next, a "new event" button and the Day · Week · Month switch. */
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
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { onShift(-1) }, modifier = Modifier.size(40.dp)) {
                Icon(PhosphorIcons.Regular.CaretLeft, contentDescription = "Previous $unit")
            }
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { onShift(1) }, modifier = Modifier.size(40.dp)) {
                Icon(PhosphorIcons.Regular.CaretRight, contentDescription = "Next $unit")
            }
            TextButton(onClick = onToday) { Text("Today") }
            IconButton(onClick = onNew) { Icon(PhosphorIcons.Regular.CalendarPlus, contentDescription = "New event") }
        }
        ModeRow(mode, onModeChange, Modifier.fillMaxWidth())
    }
}

/** Segments in brand colours, like the Explore hub's: the selected one is filled. */
@Composable
private fun ModeRow(selected: CalendarMode, onSelect: (CalendarMode) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        CalendarMode.entries.forEachIndexed { index, entry ->
            SegmentedButton(
                selected = entry == selected,
                onClick = { onSelect(entry) },
                shape = SegmentedButtonDefaults.itemShape(index, CalendarMode.entries.size),
                icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.primary,
                    activeContentColor = colors.onPrimary,
                    inactiveContainerColor = colors.background,
                    inactiveContentColor = colors.onBackground,
                ),
            ) { Text(entry.label, maxLines = 1) }
        }
    }
}
