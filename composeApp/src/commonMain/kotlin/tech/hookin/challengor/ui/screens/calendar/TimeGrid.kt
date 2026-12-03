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
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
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
import tech.hookin.challengor.domain.Coverage
import tech.hookin.challengor.domain.Edge
import tech.hookin.challengor.domain.EventOccurrence
import tech.hookin.challengor.domain.MinuteSpan
import tech.hookin.challengor.domain.dragTarget
import tech.hookin.challengor.domain.resizeTarget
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
    /** An edge of a planned event was dragged: its repeat shown starting at `from` should run from `start` to `end`. */
    val onResizeEvent: (EventOccurrence, from: LocalDateTime, start: LocalDateTime, end: LocalDateTime) -> Unit = { _, _, _, _ -> },
    /** Tracked time was dragged to start at `startedAt`, `dayOffset` days later (earlier if negative). */
    val onMoveTracked: (TrackedBlock, startedAt: Long, dayOffset: Int) -> Unit = { _, _, _ -> },
    /** An edge of tracked time was dragged: it should run from `startedAt` to `endedAt`. */
    val onResizeTracked: (TrackedBlock, startedAt: Long, endedAt: Long) -> Unit = { _, _, _ -> },
    /** Copies an event, once, to start at `start`. */
    val onDuplicateEvent: (EventOccurrence, start: LocalDateTime) -> Unit = { _, _ -> },
    /** Gives an event its own colour (see [eventColor]; `null` = the default: its task's challenge colour or the theme's). */
    val onSetEventColor: (EventOccurrence, colorIndex: Int?) -> Unit = { _, _ -> },
    /** Opens an event's form right away. */
    val onEditEvent: (EventOccurrence) -> Unit = {},
)

/** Where a dragged block (or edge) would land, shown as a translucent block with its day, times and length. */
private data class DropPreview(val date: LocalDate, val dayIndex: Int, val span: MinuteSpan, val color: Color)

/**
 * The day or week view: day headers (week only), the all-day strip with all-day events and one task
 * count badge per day, and a scrolling 24-hour grid with timed events side by side where they overlap.
 * Timed events and tracked time that can still be changed move by dragging them (a finger holds them
 * briefly first) and change length by dragging their top or bottom edge.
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
    val span = preview.span
    Box(
        modifier = modifier
            .offset(y = HourHeight * span.startMinute / 60)
            .height(HourHeight * maxOf(span.lengthMinutes, MIN_BLOCK_MINUTES) / 60)
            .padding(1.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(preview.color.copy(alpha = 0.35f))
            .border(2.dp, preview.color, RoundedCornerShape(4.dp))
            .padding(horizontal = 4.dp, vertical = 2.dp),
    ) {
        Text(
            "${preview.date.weekdayShort()} ${span.timesLabel()}",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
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
                    EventChip(occurrence, state.colorsOf(occurrence.event), compact, onClick = { actions.onOpenEvent(occurrence) })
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
private fun EventChip(occurrence: EventOccurrence, colors: Pair<Color, Color>, compact: Boolean, onClick: () -> Unit) {
    val (background, content) = colors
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
    instant >= dayEnd -> MINUTES_PER_DAY
    else -> instant.toLocalDateTime(timeZone).let { it.hour * 60 + it.minute }
}

private const val MIN_BLOCK_MINUTES = 20

private const val MINUTES_PER_DAY = 24 * 60

/**
 * How long a finger rests on a block before it can be dragged: short, but not instant, because a finger
 * that moves right away scrolls the grid. A mouse or pen drags at once.
 */
private const val TOUCH_HOLD_MILLIS = 200L

/** How tall the top and bottom edges of a block are that resize it. */
private val EdgeZone = 8.dp

/** The resizing edges of a block [blockHeight] tall: thinner on short blocks, so their middle still moves them. */
private fun edgeZoneOf(blockHeight: Dp): Dp = minOf(EdgeZone, blockHeight / 4)

/** "14:30 – 16:00 · 1 h 30 min"; the end of the day reads 24:00. */
private fun MinuteSpan.timesLabel(): String =
    "${clockText(startMinute)} – ${clockText(endMinute)} · ${formatDuration(lengthMinutes * 60_000L)}"

private fun clockText(minute: Int): String =
    "${(minute / 60).toString().padStart(2, '0')}:${(minute % 60).toString().padStart(2, '0')}"

/** The local time [minute] minutes after [date]'s midnight; a whole day's minutes are the next midnight. */
private fun localAt(date: LocalDate, minute: Int): LocalDateTime =
    LocalDateTime(date.plus(minute / MINUTES_PER_DAY, DateTimeUnit.DAY), LocalTime(minute % MINUTES_PER_DAY / 60, minute % 60))

private fun millisAt(date: LocalDate, minute: Int, timeZone: TimeZone): Long =
    localAt(date, minute).toInstant(timeZone).toEpochMilliseconds()

/** Whether a press at [y] on a block [height] tall is on this edge, [zone] tall. */
private fun Edge.isAt(y: Float, height: Float, zone: Float): Boolean = when (this) {
    Edge.TOP -> y < zone
    Edge.BOTTOM -> y > height - zone
}

/** Where a dragged block lands: [dayOffset] columns away, at [span]. */
private data class Landing(val dayOffset: Int, val span: MinuteSpan)

/**
 * Dragging the blocks of one day column ([dayIndex] of [days]) or their top and bottom edges: shows
 * where a block would land while it is dragged, and reports the result in local times.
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
     * All pointer handling of a block shown at [span], in one place so a gesture is only ever one thing:
     * a click or quick tap calls [onTap]; a drag moves the block and calls [onDrop] with the local start
     * it was shown at and the one it landed on; a drag that starts on one of its [edges] ([edgeZonePx]
     * tall) moves just that end and calls [onResize]. Nothing is called when it lands where it was.
     *
     * A mouse or pen drags as soon as it moves, and its right button calls [onHold]. A finger first rests
     * on the block for [TOUCH_HOLD_MILLIS] (moving sooner is left to the scrolling grid), and calls
     * [onHold] when it is let go without moving. Replaces the block's `clickable`, so a drag can't also
     * open the block.
     */
    fun modifier(
        key: String,
        span: MinuteSpan,
        color: Color,
        edges: Set<Edge>,
        edgeZonePx: Float,
        onTap: () -> Unit,
        onDrop: (from: LocalDateTime, to: LocalDateTime) -> Unit,
        onResize: (Edge, MinuteSpan) -> Unit,
        onHold: () -> Unit,
    ): Modifier = Modifier
        .semantics { onClick { onTap(); true } }
        .pointerInput(key, span, color, edges, edgeZonePx, dayIndex, days.size, hourHeightPx, columnWidthPx) {
            fun landingAfter(edge: Edge?, moved: Offset): Landing = if (edge == null) {
                val target = dragTarget(span.startMinute, span.lengthMinutes, dayIndex, days.size, moved.x, moved.y, hourHeightPx, columnWidthPx)
                Landing(target.dayOffset, MinuteSpan(target.startMinute, target.startMinute + span.lengthMinutes))
            } else {
                Landing(0, resizeTarget(span.startMinute, span.endMinute, edge, moved.y, hourHeightPx))
            }

            fun show(landing: Landing) {
                val index = dayIndex + landing.dayOffset
                onPreview(DropPreview(days[index], index, landing.span, color))
            }

            // From here on the block (or its edge) follows the pointer until it is let go.
            suspend fun AwaitPointerEventScope.follow(down: PointerInputChange, edge: Edge?, alreadyMoved: Offset, canHold: Boolean) {
                var moved = alreadyMoved
                show(landingAfter(edge, moved))
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed) {
                        change?.consume()
                        break
                    }
                    moved += change.positionChange()
                    change.consume()
                    show(landingAfter(edge, moved))
                }
                onPreview(null)
                val landed = landingAfter(edge, moved)
                when {
                    canHold && moved.getDistance() < viewConfiguration.touchSlop -> onHold()
                    landed == Landing(0, span) -> Unit
                    edge == null -> onDrop(localAt(date, span.startMinute), localAt(date.plus(landed.dayOffset, DateTimeUnit.DAY), landed.span.startMinute))
                    else -> onResize(edge, landed.span)
                }
            }

            awaitEachGesture {
                val down = awaitFirstDown()
                if (currentEvent.buttons.isSecondaryPressed) {
                    down.consume()
                    onHold()
                    return@awaitEachGesture
                }
                val edge = edges.firstOrNull { it.isAt(down.position.y, size.height.toFloat(), edgeZonePx) }
                if (down.type == PointerType.Mouse || down.type == PointerType.Stylus) {
                    if (awaitShortPress(down) == ShortPress.TAP) {
                        onTap()
                    } else {
                        // Moved past the slop: claim the move, so the grid doesn't scroll instead.
                        val moving = currentEvent.changes.firstOrNull { it.id == down.id && it.pressed && !it.isConsumed }
                        if (moving != null) {
                            moving.consume()
                            follow(down, edge, moving.position - down.position, canHold = false)
                        }
                    }
                } else {
                    when (withTimeoutOrNull(TOUCH_HOLD_MILLIS) { awaitShortPress(down) }) {
                        ShortPress.TAP -> onTap()
                        ShortPress.MOVED -> Unit
                        null -> follow(down, edge, Offset.Zero, canHold = true)
                    }
                }
            }
        }
}

/** How a press on a block ended before it became a hold. */
private enum class ShortPress { TAP, MOVED }

/**
 * Waits until the press of [down] is let go ([ShortPress.TAP], the up is consumed so the grid below
 * doesn't also create an event) or moves past the touch slop or is taken by another gesture such as
 * scrolling ([ShortPress.MOVED]). For touch, runs until the caller's hold timeout cuts it off.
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

/**
 * The menu of a held or right-clicked event: copy it (it shows beside itself), give it a colour, or edit
 * it. [colors] are its block's colours, [defaultColor] the one it has without its own.
 */
@Composable
private fun EventMenu(
    occurrence: EventOccurrence,
    colors: Pair<Color, Color>,
    defaultColor: Color,
    expanded: Boolean,
    timeZone: TimeZone,
    actions: CalendarActions,
    onDismiss: () -> Unit,
) {
    // The free picker lives outside the menu, so it stays open once the menu closes.
    var mixing by remember { mutableStateOf(false) }
    fun choose(action: () -> Unit) {
        onDismiss()
        action()
    }
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Duplicate") },
            onClick = { choose { actions.onDuplicateEvent(occurrence, occurrence.start.toLocalDateTime(timeZone)) } },
        )
        EventColorRow(
            selected = occurrence.event.colorIndex,
            defaultColor = defaultColor,
            onSelect = { index -> choose { actions.onSetEventColor(occurrence, index) } },
            onCustom = { choose { mixing = true } },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            dotSize = 24.dp,
        )
        DropdownMenuItem(text = { Text("Edit") }, onClick = { choose { actions.onEditEvent(occurrence) } })
    }
    if (mixing) {
        EventColorPicker(
            current = colors.first,
            onPick = { argb ->
                mixing = false
                actions.onSetEventColor(occurrence, argb)
            },
            onDismiss = { mixing = false },
        )
    }
}

/**
 * A block's place in its day column with its pointer handling: [gestures], or without them a plain
 * click on [onClick]. Its resizable [edges] show the resize pointer, [edgeZone] tall.
 */
@Composable
private fun BlockFrame(
    gestures: Modifier?,
    onClick: () -> Unit,
    edges: Set<Edge>,
    edgeZone: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier = modifier.padding(1.dp).then(gestures ?: Modifier.clip(BlockShape).clickable(onClick = onClick))) {
        content()
        if (gestures != null) {
            edges.forEach { edge ->
                Box(
                    Modifier
                        .align(if (edge == Edge.TOP) Alignment.TopCenter else Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(edgeZone)
                        .pointerHoverIcon(ResizeCursor),
                )
            }
        }
    }
}

private val BlockShape = RoundedCornerShape(4.dp)

/** The glow of a planned event whose time was mostly spent on it. */
private val HitGlow = Color(0xFFFFD54F)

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
    val density = LocalDensity.current
    val hourHeightPx = with(density) { HourHeight.toPx() }
    val dayStartMillis = dayStart.toEpochMilliseconds()
    val dayEndMillis = dayEnd.toEpochMilliseconds()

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
            val height = HourHeight * minutes / 60
            val occurrence = block.occurrence
            val linkedDone = occurrence.event.link?.let { link -> tasksOfDay.find { it.link == link }?.isComplete } == true
            // Only the real start and end can be dragged, not where a long event is cut off at midnight.
            val edges = setOfNotNull(Edge.TOP.takeIf { occurrence.firstDay == date }, Edge.BOTTOM.takeIf { occurrence.lastDay == date })
            val edgeZone = edgeZoneOf(height)
            val coverage = state.coverageOf(occurrence, nowMillis)
            val colors = state.colorsOf(occurrence.event)
            BlockFrame(
                gestures = drag.modifier(
                    key = occurrence.key,
                    span = MinuteSpan(block.startMinute, block.endMinute),
                    color = colors.first,
                    edges = edges,
                    edgeZonePx = with(density) { edgeZone.toPx() },
                    onTap = { currentActions.onOpenEvent(occurrence) },
                    onDrop = { from, to -> currentActions.onMoveEvent(occurrence, from, to) },
                    onResize = { edge, resized ->
                        val start = occurrence.start.toLocalDateTime(zone)
                        val end = occurrence.end.toLocalDateTime(zone)
                        currentActions.onResizeEvent(
                            occurrence,
                            start,
                            if (edge == Edge.TOP) localAt(date, resized.startMinute) else start,
                            if (edge == Edge.BOTTOM) localAt(date, resized.endMinute) else end,
                        )
                    },
                    onHold = { menuFor = occurrence.key },
                ),
                onClick = { currentActions.onOpenEvent(occurrence) },
                edges = edges,
                edgeZone = edgeZone,
                modifier = Modifier
                    .offset(x = width * placement.lane, y = HourHeight * block.startMinute / 60)
                    .width(width)
                    .height(height),
            ) {
                EventBlock(
                    occurrence = occurrence,
                    colors = colors,
                    done = linkedDone,
                    compact = compact,
                    showTime = minutes >= 45,
                    timeZone = zone,
                    coverage = coverage,
                    coveredParts = coverage?.partsOf(
                        maxOf(occurrence.start.toEpochMilliseconds(), dayStartMillis),
                        minOf(occurrence.end.toEpochMilliseconds(), dayEndMillis),
                    ).orEmpty(),
                    modifier = Modifier.fillMaxSize(),
                )
                EventMenu(
                    occurrence = occurrence,
                    colors = colors,
                    defaultColor = eventColors(null, state.colorOfLink(occurrence.event.link)).first,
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
            val height = HourHeight * minutes / 60
            val block = item.block
            val movable = block.editable && !block.running
            val edges = setOfNotNull(
                Edge.TOP.takeIf { block.startMillis >= dayStartMillis },
                Edge.BOTTOM.takeIf { block.endMillis(nowMillis) <= dayEndMillis },
            )
            val edgeZone = edgeZoneOf(height)
            BlockFrame(
                gestures = if (!movable) null else drag.modifier(
                    key = "${block.entry.id}@$date",
                    span = MinuteSpan(item.startMinute, item.endMinute),
                    color = block.colorIndex?.let { challengeColor(it) } ?: NoChallengeColor,
                    edges = edges,
                    edgeZonePx = with(density) { edgeZone.toPx() },
                    onTap = { currentActions.onOpenTracked(block) },
                    onDrop = { from, to ->
                        val startedAt = movedStart(block.startMillis, from, to, zone)
                        currentActions.onMoveTracked(block, startedAt, from.date.daysUntil(to.date))
                    },
                    onResize = { edge, resized ->
                        val startedAt = if (edge == Edge.TOP) millisAt(date, resized.startMinute, zone) else block.startMillis
                        val endedAt = if (edge == Edge.BOTTOM) millisAt(date, resized.endMinute, zone) else block.endMillis(nowMillis)
                        currentActions.onResizeTracked(block, startedAt, endedAt)
                    },
                    onHold = { currentActions.onOpenTracked(block) },
                ),
                onClick = { currentActions.onOpenTracked(block) },
                edges = edges,
                edgeZone = edgeZone,
                modifier = Modifier
                    .offset(x = width * placement.lane, y = HourHeight * item.startMinute / 60)
                    .width(width)
                    .height(height),
            ) {
                TrackedTimeBlock(
                    block = block,
                    nowMillis = nowMillis,
                    compact = compact,
                    showTime = minutes >= 45,
                    timeZone = zone,
                    modifier = Modifier.fillMaxSize(),
                )
            }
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

/** The parts of a block showing [from] to [to] (epoch milliseconds) that are covered, as fractions of its height. */
private fun Coverage.partsOf(from: Long, to: Long): List<ClosedFloatingPointRange<Float>> {
    val length = to - from
    if (length <= 0) return emptyList()
    return spans.mapNotNull { span ->
        val top = (maxOf(span.start, from) - from).toFloat() / length
        val bottom = (minOf(span.end, to) - from).toFloat() / length
        (top..bottom).takeIf { bottom > top }
    }
}

/**
 * A planned event, filled in its colour. For an event linked to a task, the parts that time tracked for
 * the task covered ([coveredParts], fractions of its height) light up, like hitting the notes in a
 * singing game; [coverage] adds the share as a badge, and a glow once most of it was hit.
 */
@Composable
private fun EventBlock(
    occurrence: EventOccurrence,
    colors: Pair<Color, Color>,
    done: Boolean,
    compact: Boolean,
    showTime: Boolean,
    timeZone: TimeZone,
    coverage: Coverage?,
    coveredParts: List<ClosedFloatingPointRange<Float>>,
    modifier: Modifier = Modifier,
) {
    val (background, content) = colors
    val lit = lerp(background, Color.White, 0.35f)
    val hit = coverage?.hit == true
    Box(
        modifier = modifier
            .then(if (hit) Modifier.shadow(6.dp, BlockShape, ambientColor = HitGlow, spotColor = HitGlow) else Modifier)
            .clip(BlockShape)
            .background(background)
            .drawBehind {
                coveredParts.forEach { part ->
                    drawRect(lit, topLeft = Offset(0f, part.start * size.height), size = Size(size.width, (part.endInclusive - part.start) * size.height))
                }
            }
            .then(if (hit) Modifier.border(2.dp, HitGlow, BlockShape) else Modifier),
    ) {
        Column(modifier = Modifier.padding(horizontal = if (compact) 2.dp else 6.dp, vertical = 2.dp)) {
            Text(
                occurrence.event.title,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = content,
                textDecoration = if (done) TextDecoration.LineThrough else null,
                maxLines = if (compact) 3 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (showTime) {
                val duration = formatDuration((occurrence.end - occurrence.start).inWholeMilliseconds)
                val start = occurrence.start.toLocalDateTime(timeZone).time
                val end = occurrence.end.toLocalDateTime(timeZone).time
                Text(
                    if (compact) duration else "${start.hhmm()} – ${end.hhmm()} · $duration",
                    style = MaterialTheme.typography.labelSmall,
                    color = content.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (coverage != null && coverage.share > 0) {
            CoverageBadge(coverage, Modifier.align(Alignment.TopEnd).padding(2.dp))
        }
    }
}

/** "✓ Hit!" once most of an event was spent on its task, else the share so far, "60 %". */
@Composable
private fun CoverageBadge(coverage: Coverage, modifier: Modifier = Modifier) {
    val hit = coverage.hit
    Text(
        if (hit) "✓ Hit!" else "${coverage.percent.coerceAtLeast(1)} %",
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        color = if (hit) Color.Black else Color.White,
        maxLines = 1,
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(if (hit) HitGlow else Color.Black.copy(alpha = 0.4f))
            .padding(horizontal = 4.dp),
    )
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
    modifier: Modifier = Modifier,
) {
    val color = block.colorIndex?.let { challengeColor(it) } ?: NoChallengeColor
    val content = MaterialTheme.colorScheme.onBackground
    val end = block.endMillis(nowMillis)
    Row(
        modifier = modifier
            .clip(BlockShape)
            .background(color.copy(alpha = 0.22f))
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
