@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.ui.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.Check
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import tech.hookin.challengor.domain.DragTarget
import tech.hookin.challengor.domain.EventOccurrence
import tech.hookin.challengor.domain.dragTarget
import tech.hookin.challengor.domain.dayBounds
import tech.hookin.challengor.domain.layoutLanes
import tech.hookin.challengor.ui.theme.ChallengorColors
import tech.hookin.challengor.ui.theme.NoChallengeColor
import tech.hookin.challengor.ui.theme.challengeColor
import tech.hookin.challengor.ui.utils.formatDuration
import tech.hookin.challengor.ui.utils.weekdayShort
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** What the day and week grids can do; the screen wires these to the view model and sheets. */
internal class CalendarActions(
    val onCreateAt: (date: LocalDate, hour: Int) -> Unit,
    val onOpenEvent: (EventOccurrence) -> Unit,
    val onOpenDay: (LocalDate) -> Unit,
    /** Opens the sheet with [LocalDate]'s tasks, from its count badge. */
    val onOpenDayTasks: (LocalDate) -> Unit,
    /** Opens tracked time: to edit it, or its details while it can't be changed. */
    val onOpenTracked: (TrackedBlock) -> Unit = {},
    /** A planned event was dragged: its repeat shown starting at `from` should start at `to`. */
    val onMoveEvent: (EventOccurrence, from: LocalDateTime, to: LocalDateTime) -> Unit = { _, _, _ -> },
    /** Tracked time was dragged to start at `startedAt`, `dayOffset` days later (earlier if negative). */
    val onMoveTracked: (TrackedBlock, startedAt: Long, dayOffset: Int) -> Unit = { _, _, _ -> },
    /** Copies an event, once, to start at `start`. */
    val onDuplicateEvent: (EventOccurrence, start: LocalDateTime) -> Unit = { _, _ -> },
    /** Asks for a day to copy an event to, at the same time. */
    val onPickDuplicateDay: (EventOccurrence) -> Unit = {},
    /** Opens an event's form right away. */
    val onEditEvent: (EventOccurrence) -> Unit = {},
)

/** Where a dragged block would land, shown as a translucent block with its day and time. */
private data class DropPreview(val date: LocalDate, val dayIndex: Int, val startMinute: Int, val lengthMinutes: Int, val color: Color)

/**
 * The day or week view: day headers (week only), the all-day strip with all-day events and one task
 * count badge per day, and a scrolling 24-hour grid with timed events side by side where they overlap.
 * Timed events and tracked time that can still be changed move by long-pressing and dragging them.
 */
@Composable
internal fun TimeGrid(
    state: CalendarUiState,
    nowMillis: Long,
    actions: CalendarActions,
    modifier: Modifier = Modifier,
) {
    val week = state.mode == CalendarMode.WEEK
    var preview by remember { mutableStateOf<DropPreview?>(null) }
    Column(modifier = modifier.fillMaxSize()) {
        if (week) WeekHeader(state, actions.onOpenDay)
        AllDayStrip(state, compact = week, actions = actions)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        val initial = with(LocalDensity.current) { (HourHeight * FIRST_VISIBLE_HOUR).roundToPx() }
        val scroll = rememberScrollState(initial)
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(scroll).height(HourHeight * 24),
        ) {
            val columnWidth = (maxWidth - GutterWidth) / state.days.size
            Row(modifier = Modifier.fillMaxSize()) {
                HourLabels()
                state.days.forEachIndexed { index, date ->
                    DayColumn(
                        date = date,
                        dayIndex = index,
                        state = state,
                        nowMillis = nowMillis,
                        compact = week,
                        actions = actions,
                        onPreview = { preview = it },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
            }
            preview?.let { DropPreviewBlock(it, Modifier.offset(x = GutterWidth + columnWidth * it.dayIndex).width(columnWidth)) }
        }
    }
}

@Composable
private fun DropPreviewBlock(preview: DropPreview, modifier: Modifier = Modifier) {
    val time = LocalTime(preview.startMinute / 60, preview.startMinute % 60)
    Box(
        modifier = modifier
            .offset(y = HourHeight * preview.startMinute / 60)
            .height(HourHeight * maxOf(preview.lengthMinutes, MIN_BLOCK_MINUTES) / 60)
            .padding(1.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(preview.color.copy(alpha = 0.35f))
            .border(2.dp, preview.color, RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Text(
            "${preview.date.weekdayShort()} ${time.hhmm()}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 1,
        )
    }
}

@Composable
private fun WeekHeader(state: CalendarUiState, onOpenDay: (LocalDate) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Spacer(Modifier.width(GutterWidth))
        state.days.forEach { date ->
            val isToday = date == state.today
            Column(
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { onOpenDay(date) }.padding(vertical = 2.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    date.weekdayShort().take(2),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                DayNumber(date, isToday)
            }
        }
    }
}

/** The day of month, filled when it is today. */
@Composable
internal fun DayNumber(date: LocalDate, isToday: Boolean, modifier: Modifier = Modifier, dim: Boolean = false) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(if (isToday) colors.primary else colors.background.copy(alpha = 0f)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            date.day.toString(),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
            color = when {
                isToday -> colors.onPrimary
                dim -> colors.onBackground.copy(alpha = 0.4f)
                else -> colors.onBackground
            },
        )
    }
}

@Composable
private fun AllDayStrip(state: CalendarUiState, compact: Boolean, actions: CalendarActions) {
    val hasAny = state.days.any { state.occurrencesOn(it).any { o -> o.allDay } || !state.taskCountOn(it).isEmpty }
    if (!hasAny) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = if (compact) 120.dp else 160.dp)
            .verticalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
    ) {
        Box(Modifier.width(GutterWidth).padding(top = 4.dp, end = 4.dp), contentAlignment = Alignment.TopEnd) {
            Text("All day", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        state.days.forEach { date ->
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 1.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                horizontalAlignment = if (compact) Alignment.CenterHorizontally else Alignment.Start,
            ) {
                val count = state.taskCountOn(date)
                if (!count.isEmpty) {
                    TaskCountBadge(count, compact = compact, onClick = { actions.onOpenDayTasks(date) })
                }
                state.occurrencesOn(date).filter { it.allDay }.forEach { occurrence ->
                    EventChip(occurrence, compact, onClick = { actions.onOpenEvent(occurrence) })
                }
            }
        }
    }
}

/**
 * A day's tasks as one badge, "✓ 2/5" (with "tasks" where there is room), instead of a row per task;
 * filled once all are done. Tapping it opens the day's task sheet.
 */
@Composable
internal fun TaskCountBadge(count: TaskCount, compact: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val background = if (count.allDone) colors.primary else colors.surface
    val content = if (count.allDone) colors.onPrimary else colors.onSurface
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(background)
            .border(1.dp, if (count.allDone) colors.primary else colors.outlineVariant, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 4.dp else 8.dp, vertical = 2.dp)
            .semantics { contentDescription = "${count.done} of ${count.total} tasks done" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(PhosphorIcons.Regular.Check, contentDescription = null, tint = content, modifier = Modifier.size(if (compact) 10.dp else 14.dp))
        Text(
            if (compact) count.label else "${count.label} tasks",
            style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
            color = content,
            maxLines = 1,
            modifier = Modifier.padding(start = 2.dp),
        )
    }
}

@Composable
private fun EventChip(occurrence: EventOccurrence, compact: Boolean, onClick: () -> Unit) {
    val (background, content) = eventColors(occurrence.event.colorIndex)
    Text(
        occurrence.event.title,
        style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelLarge,
        color = content,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(background)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

@Composable
private fun HourLabels() {
    Box(Modifier.width(GutterWidth).fillMaxHeight()) {
        for (hour in 1 until 24) {
            Text(
                LocalTime(hour, 0).hhmm(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.offset(y = HourHeight * hour - 7.dp).padding(start = 4.dp),
            )
        }
    }
}

/** A timed block's place in one day column, in minutes after midnight. */
private class Block(val occurrence: EventOccurrence, val startMinute: Int, val endMinute: Int)

/** Tracked time's place in one day column, in minutes after midnight. */
private class Tracked(val block: TrackedBlock, val startMinute: Int, val endMinute: Int)

/** Minutes after the day's midnight in wall-clock time, so DST days still fit the 24-hour grid. */
private fun minuteOfDay(instant: Instant, dayStart: Instant, dayEnd: Instant, timeZone: TimeZone): Int = when {
    instant <= dayStart -> 0
    instant >= dayEnd -> 24 * 60
    else -> instant.toLocalDateTime(timeZone).let { it.hour * 60 + it.minute }
}

private const val MIN_BLOCK_MINUTES = 20

/**
 * Long-press-and-drag for the blocks of one day column ([dayIndex] of [days]): shows where a block would
 * land while it is dragged, and reports the drop in local times.
 */
private class ColumnDrag(
    private val date: LocalDate,
    private val dayIndex: Int,
    private val days: List<LocalDate>,
    private val hourHeightPx: Float,
    private val columnWidthPx: Float,
    private val onPreview: (DropPreview?) -> Unit,
) {
    /**
     * All touch handling of a block shown from [startMinute] to [endMinute], in one place so a gesture is
     * only ever one thing: a quick tap calls [onTap]; a long press let go without moving calls [onHold];
     * a long press then drag shows where it lands and calls [onDrop] with the local start it was shown at
     * and the one it landed on (not when it lands where it was). Moving before the long press is left to
     * the scrolling grid. Replaces the block's `clickable`, so a drag can't also open the block.
     */
    fun modifier(
        key: String,
        startMinute: Int,
        endMinute: Int,
        color: Color,
        onTap: () -> Unit,
        onDrop: (from: LocalDateTime, to: LocalDateTime) -> Unit,
        onHold: () -> Unit,
    ): Modifier = Modifier
        .semantics { onClick { onTap(); true } }
        .pointerInput(key, startMinute, endMinute, color, dayIndex, days.size, hourHeightPx, columnWidthPx) {
            val length = endMinute - startMinute
            fun targetAfter(moved: Offset) =
                dragTarget(startMinute, length, dayIndex, days.size, moved.x, moved.y, hourHeightPx, columnWidthPx)
            fun show(target: DragTarget) {
                val index = dayIndex + target.dayOffset
                onPreview(DropPreview(days[index], index, target.startMinute, length, color))
            }

            awaitEachGesture {
                val down = awaitFirstDown()
                val press = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) { awaitShortPress(down) }
                when (press) {
                    ShortPress.TAP -> onTap()
                    ShortPress.MOVED -> Unit
                    null -> {
                        // Held long enough: from here on the block follows the pointer until it is let go.
                        var moved = Offset.Zero
                        show(targetAfter(moved))
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                change?.consume()
                                break
                            }
                            moved += change.positionChange()
                            change.consume()
                            show(targetAfter(moved))
                        }
                        onPreview(null)
                        val landed = targetAfter(moved)
                        when {
                            moved.getDistance() < viewConfiguration.touchSlop -> onHold()
                            landed != DragTarget(0, startMinute) ->
                                onDrop(localStart(0, startMinute), localStart(landed.dayOffset, landed.startMinute))
                        }
                    }
                }
            }
        }

    private fun localStart(dayOffset: Int, minute: Int) =
        LocalDateTime(date.plus(dayOffset, DateTimeUnit.DAY), LocalTime(minute / 60, minute % 60))
}

/** How a press on a block ended before it became a long press. */
private enum class ShortPress { TAP, MOVED }

/**
 * Waits until the press of [down] is let go ([ShortPress.TAP], the up is consumed so the grid below
 * doesn't also create an event) or moves past the touch slop or is taken by another gesture such as
 * scrolling ([ShortPress.MOVED]). Runs until the caller's long-press timeout cuts it off.
 */
private suspend fun AwaitPointerEventScope.awaitShortPress(down: PointerInputChange): ShortPress {
    while (true) {
        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: return ShortPress.MOVED
        if (change.changedToUp()) {
            change.consume()
            return ShortPress.TAP
        }
        if (change.isConsumed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
            return ShortPress.MOVED
        }
    }
}

/** Where tracked time that started at [startMillis] starts once dragged from [from] to [to], by the wall clock. */
private fun movedStart(startMillis: Long, from: LocalDateTime, to: LocalDateTime, timeZone: TimeZone): Long =
    startMillis + (to.toInstant(timeZone) - from.toInstant(timeZone)).inWholeMilliseconds

/** The menu of a long-pressed event: copy it to the next day or a picked one, or edit it. */
@Composable
private fun EventMenu(
    occurrence: EventOccurrence,
    expanded: Boolean,
    timeZone: TimeZone,
    actions: CalendarActions,
    onDismiss: () -> Unit,
) {
    fun choose(action: () -> Unit) {
        onDismiss()
        action()
    }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Duplicate to tomorrow") },
            onClick = {
                choose {
                    val start = occurrence.start.toLocalDateTime(timeZone)
                    actions.onDuplicateEvent(occurrence, LocalDateTime(start.date.plus(1, DateTimeUnit.DAY), start.time))
                }
            },
        )
        DropdownMenuItem(text = { Text("Duplicate…") }, onClick = { choose { actions.onPickDuplicateDay(occurrence) } })
        DropdownMenuItem(text = { Text("Edit") }, onClick = { choose { actions.onEditEvent(occurrence) } })
    }
}

@Composable
private fun DayColumn(
    date: LocalDate,
    dayIndex: Int,
    state: CalendarUiState,
    nowMillis: Long,
    compact: Boolean,
    actions: CalendarActions,
    onPreview: (DropPreview?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    val zone = state.timeZone
    val (dayStart, dayEnd) = dayBounds(date, zone)
    val blocks = state.occurrencesOn(date).filter { !it.allDay }.map { occurrence ->
        Block(occurrence, minuteOfDay(occurrence.start, dayStart, dayEnd, zone), minuteOfDay(occurrence.end, dayStart, dayEnd, zone))
    }
    // Tracked time sits next to the planned events, so plan and reality can be compared.
    val tracked = state.trackedOn(date).map { block ->
        val start = Instant.fromEpochMilliseconds(block.startMillis)
        val end = Instant.fromEpochMilliseconds(block.endMillis(nowMillis))
        Tracked(block, minuteOfDay(start, dayStart, dayEnd, zone), minuteOfDay(end, dayStart, dayEnd, zone))
    }
    val spans = (blocks.map { it.startMinute to it.endMinute } + tracked.map { it.startMinute to it.endMinute })
        .map { (start, end) -> start.toLong() to maxOf(end, start + MIN_BLOCK_MINUTES).toLong() }
    val lanes = layoutLanes(spans)
    val tasksOfDay = state.tasksOn(date)
    // The tap and drag handlers outlive recompositions; always call the latest callbacks.
    val currentActions by rememberUpdatedState(actions)
    // The event whose long-press menu is open, by occurrence key.
    var menuFor by remember { mutableStateOf<String?>(null) }
    val hourHeightPx = with(LocalDensity.current) { HourHeight.toPx() }

    BoxWithConstraints(
        modifier = modifier
            .drawBehind {
                val hour = HourHeight.toPx()
                drawLine(lineColor, Offset(0f, 0f), Offset(0f, size.height))
                for (h in 1 until 24) drawLine(lineColor, Offset(0f, h * hour), Offset(size.width, h * hour))
            }
            .pointerInput(date) {
                detectTapGestures { offset ->
                    currentActions.onCreateAt(date, (offset.y / HourHeight.toPx()).toInt().coerceIn(0, 23))
                }
            },
    ) {
        val columnWidth = maxWidth
        val drag = ColumnDrag(date, dayIndex, state.days, hourHeightPx, constraints.maxWidth.toFloat(), onPreview)
        blocks.forEachIndexed { index, block ->
            val placement = lanes[index]
            val width: Dp = columnWidth / placement.lanes
            val minutes = maxOf(block.endMinute - block.startMinute, MIN_BLOCK_MINUTES)
            val occurrence = block.occurrence
            val linkedDone = occurrence.event.link?.let { link -> tasksOfDay.find { it.link == link }?.isComplete } == true
            Box(
                modifier = Modifier
                    .offset(x = width * placement.lane, y = HourHeight * block.startMinute / 60)
                    .width(width)
                    .height(HourHeight * minutes / 60),
            ) {
                EventBlock(
                    occurrence = occurrence,
                    done = linkedDone,
                    compact = compact,
                    showTime = minutes >= 45,
                    timeZone = zone,
                    onClick = { currentActions.onOpenEvent(occurrence) },
                    gestures = drag.modifier(
                        key = occurrence.key,
                        startMinute = block.startMinute,
                        endMinute = block.endMinute,
                        color = eventColors(occurrence.event.colorIndex).first,
                        onTap = { currentActions.onOpenEvent(occurrence) },
                        onDrop = { from, to -> currentActions.onMoveEvent(occurrence, from, to) },
                        onHold = { menuFor = occurrence.key },
                    ),
                    modifier = Modifier.fillMaxSize(),
                )
                EventMenu(
                    occurrence = occurrence,
                    expanded = menuFor == occurrence.key,
                    timeZone = zone,
                    actions = currentActions,
                    onDismiss = { menuFor = null },
                )
            }
        }
        tracked.forEachIndexed { index, item ->
            val placement = lanes[blocks.size + index]
            val width: Dp = columnWidth / placement.lanes
            val minutes = maxOf(item.endMinute - item.startMinute, MIN_BLOCK_MINUTES)
            val block = item.block
            val movable = block.editable && !block.running
            TrackedTimeBlock(
                block = block,
                nowMillis = nowMillis,
                compact = compact,
                showTime = minutes >= 45,
                timeZone = zone,
                onClick = { currentActions.onOpenTracked(block) },
                gestures = if (!movable) null else drag.modifier(
                    key = "${block.entry.id}@$date",
                    startMinute = item.startMinute,
                    endMinute = item.endMinute,
                    color = block.colorIndex?.let { challengeColor(it) } ?: NoChallengeColor,
                    onTap = { currentActions.onOpenTracked(block) },
                    onDrop = { from, to ->
                        val startedAt = movedStart(block.startMillis, from, to, zone)
                        currentActions.onMoveTracked(block, startedAt, from.date.daysUntil(to.date))
                    },
                    onHold = { currentActions.onOpenTracked(block) },
                ),
                modifier = Modifier
                    .offset(x = width * placement.lane, y = HourHeight * item.startMinute / 60)
                    .width(width)
                    .height(HourHeight * minutes / 60),
            )
        }
        if (date == state.today) {
            val now = Instant.fromEpochMilliseconds(nowMillis)
            if (now in dayStart..<dayEnd) {
                val minute = minuteOfDay(now, dayStart, dayEnd, zone)
                val y = HourHeight * minute / 60
                Box(
                    Modifier.offset(y = y - 1.dp).fillMaxWidth().height(2.dp).background(ChallengorColors.Rust)
                        .semantics { contentDescription = "Now" },
                )
                Box(Modifier.offset(x = (-4).dp, y = y - 4.dp).size(8.dp).clip(CircleShape).background(ChallengorColors.Rust))
            }
        }
    }
}

@Composable
private fun EventBlock(
    occurrence: EventOccurrence,
    done: Boolean,
    compact: Boolean,
    showTime: Boolean,
    timeZone: TimeZone,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Touch handling that replaces the plain tap on [onClick], e.g. tap, hold and drag together. */
    gestures: Modifier? = null,
) {
    val (background, content) = eventColors(occurrence.event.colorIndex)
    Column(
        modifier = modifier
            .padding(1.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(background)
            .then(gestures ?: Modifier.clickable(onClick = onClick))
            .padding(horizontal = if (compact) 2.dp else 6.dp, vertical = 2.dp),
    ) {
        Text(
            occurrence.event.title,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = content,
            textDecoration = if (done) TextDecoration.LineThrough else null,
            maxLines = if (compact) 3 else 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (showTime && !compact) {
            val start = occurrence.start.toLocalDateTime(timeZone).time
            val end = occurrence.end.toLocalDateTime(timeZone).time
            Text("${start.hhmm()} – ${end.hhmm()}", style = MaterialTheme.typography.labelSmall, color = content.copy(alpha = 0.85f), maxLines = 1)
        }
    }
}

/**
 * Time that was tracked: a translucent block in the challenge's colour with a solid bar on its left,
 * so it stands apart from the planned events, which are filled.
 */
@Composable
private fun TrackedTimeBlock(
    block: TrackedBlock,
    nowMillis: Long,
    compact: Boolean,
    showTime: Boolean,
    timeZone: TimeZone,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Touch handling that replaces the plain tap on [onClick], e.g. tap, hold and drag together. */
    gestures: Modifier? = null,
) {
    val color = block.colorIndex?.let { challengeColor(it) } ?: NoChallengeColor
    val content = MaterialTheme.colorScheme.onBackground
    val end = block.endMillis(nowMillis)
    Row(
        modifier = modifier
            .padding(1.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(color.copy(alpha = 0.22f))
            .then(gestures ?: Modifier.clickable(onClick = onClick))
            .semantics { contentDescription = "Tracked: ${block.title}, ${formatDuration(end - block.startMillis)}" },
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(color))
        Column(modifier = Modifier.padding(horizontal = if (compact) 2.dp else 5.dp, vertical = 2.dp)) {
            Text(
                block.title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = content,
                maxLines = if (compact) 3 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (showTime && !compact) {
                val from = Instant.fromEpochMilliseconds(block.startMillis).toLocalDateTime(timeZone).time
                val to = Instant.fromEpochMilliseconds(end).toLocalDateTime(timeZone).time
                val running = if (block.running) " · running" else ""
                Text(
                    "${from.hhmm()} – ${to.hhmm()} · ${formatDuration(end - block.startMillis)}$running",
                    style = MaterialTheme.typography.labelSmall,
                    color = content.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (block.running) {
                Text("running", style = MaterialTheme.typography.labelSmall, color = content.copy(alpha = 0.8f), maxLines = 1)
            }
        }
    }
}
