package tech.hookin.challengor.ui.screens.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretLeft
import com.adamglin.phosphoricons.regular.CaretRight
import tech.hookin.challengor.domain.StatsBar
import tech.hookin.challengor.domain.StatsBucket
import tech.hookin.challengor.domain.StatsGroup
import tech.hookin.challengor.domain.StatsPeriod
import tech.hookin.challengor.domain.TimeStats
import tech.hookin.challengor.ui.components.BackTopBar
import tech.hookin.challengor.ui.components.AdFormat
import tech.hookin.challengor.ui.components.AdPlacement
import tech.hookin.challengor.ui.components.AdSlot
import tech.hookin.challengor.ui.components.ContentList
import tech.hookin.challengor.ui.components.EmptyState
import tech.hookin.challengor.ui.components.SectionTitle
import tech.hookin.challengor.ui.components.TimeEntryRow
import tech.hookin.challengor.ui.components.ChallengeColorSheet
import tech.hookin.challengor.ui.theme.NoChallengeColor
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.challengeColor
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.utils.formatDuration
import tech.hookin.challengor.ui.utils.long
import tech.hookin.challengor.ui.utils.monthName
import tech.hookin.challengor.ui.utils.monthShort
import tech.hookin.challengor.ui.utils.short
import tech.hookin.challengor.ui.utils.weekdayShort
import tech.hookin.challengor.ui.utils.rememberCurrency
import kotlin.math.ceil

private const val MILLIS_PER_HOUR = 3_600_000L
private const val MILLIS_PER_QUARTER_HOUR = 900_000L

/** The narrowest a bar's slot gets, so its hours fit above it. */
private val MIN_BAR_SLOT = 56.dp

/** Above this many bars, the chart is squeezed to fit, without hours above the bars. */
private const val MAX_ROOMY_BARS = 12

private val StatsPeriod.label: String
    get() = when (this) {
        StatsPeriod.DAY -> "Day"
        StatsPeriod.WEEK -> "Week"
        StatsPeriod.MONTH -> "Month"
        StatsPeriod.YEAR -> "Year"
    }

/**
 * Tracked time by day, week, month or year: the total, a bar chart split by challenge or task,
 * a breakdown and, for a single day, the entries themselves.
 * [embedded] drops the top bar and back button, for the Calendar tab's "Reports" mode.
 */
@Composable
fun TimeStatsScreen(
    viewModel: TimeStatsViewModel,
    onBack: () -> Unit,
    onOpenChallengeStats: (String) -> Unit,
    embedded: Boolean = false,
) {
    if (embedded) {
        TimeStatsContent(viewModel, onOpenChallengeStats)
        return
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Scaffold(
        topBar = { BackTopBar(title = "Time · ${state.title}", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        TimeStatsContent(viewModel, onOpenChallengeStats, Modifier.padding(padding))
    }
}

/** The statistics themselves, without a top bar: period, totals, charts, breakdown and entries. */
@Composable
fun TimeStatsContent(
    viewModel: TimeStatsViewModel,
    onOpenChallengeStats: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val stats = state.stats
    val currency = rememberCurrency()
    // With "Billable" chosen, the money is what matters: it leads the totals.
    val moneyFirst = state.billableFilter == BillableFilter.BILLABLE
    var rangeOpen by remember { mutableStateOf(false) }
    // The challenge whose colour is being picked from its dot in the breakdown.
    var coloring by remember { mutableStateOf<StatsGroup?>(null) }

    ContentList(modifier) {
        item { PeriodSelector(stats.period, viewModel::setPeriod, onCustom = { rangeOpen = true }) }
        if (state.hasBilling || state.billableFilter != BillableFilter.ALL) {
            item(key = "billable-filter") { BillableFilterRow(state.billableFilter, viewModel::setBillableFilter) }
        }
        item {
            PeriodNavigator(
                stats = stats,
                showToday = state.today !in stats.range,
                onShift = viewModel::shift,
                onToday = viewModel::goToToday,
            )
        }
        item {
            StatsCard {
                if (moneyFirst) {
                    // Billable only: what was earned with all billable challenges together comes first.
                    Text("Total earned", style = MaterialTheme.typography.labelLarge)
                    Text(
                        currency.format(state.earnedCents ?: 0),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text("${formatDuration(stats.total)} billable", style = MaterialTheme.typography.titleMedium)
                } else {
                    Text("Total", style = MaterialTheme.typography.labelLarge)
                    Text(
                        formatDuration(stats.total),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    state.earnedCents?.let { cents ->
                        Text(
                            "Earned ${currency.format(cents)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (state.isRunning) {
                    Text("Includes the running timer", style = MaterialTheme.typography.labelSmall)
                }
                if (stats.bars.isNotEmpty()) {
                    BarChart(
                        stats = stats,
                        onSelect = viewModel::drillDown,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }

        item { AdSlot(AdPlacement.TIME_STATS, AdFormat.BANNER) }

        if (stats.groups.isEmpty()) {
            item { EmptyState("No time tracked in this ${stats.period?.label?.lowercase() ?: "range"}.") }
        } else {
            item { SectionTitle(if (state.isAllChallenges) "By challenge" else "By task") }
            item {
                StatsCard {
                    DonutChart(
                        stats,
                        centerText = if (moneyFirst) currency.format(state.earnedCents ?: 0) else formatDuration(stats.total),
                        centerLabel = if (moneyFirst) "earned" else "total",
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                    stats.groups.forEach { group ->
                        val isChallenge = state.isAllChallenges && group.id != NO_CHALLENGE_GROUP_ID
                        GroupRow(
                            group = group,
                            earned = state.earnedByGroup[group.id]?.let(currency::format),
                            onClick = if (isChallenge) ({ onOpenChallengeStats(group.id) }) else null,
                            onPickColor = if (isChallenge) ({ coloring = group }) else null,
                        )
                    }
                }
            }
        }

        if (stats.bucket == StatsBucket.NONE && stats.entries.isNotEmpty()) {
            item { SectionTitle("Entries") }
            item {
                StatsCard {
                    stats.entries.forEach { entry ->
                        val label = state.entryLabels[entry.id]
                            ?.let { if (entry.id in state.billableEntryIds) "$it · ${currency.short}" else it }
                        TimeEntryRow(
                            entry = entry,
                            enabled = entry.id in state.deletableEntryIds,
                            onDelete = { viewModel.deleteEntry(entry.id) },
                            label = if (entry.id == RUNNING_ENTRY_ID) "$label · running" else label,
                        )
                    }
                }
            }
        }

        // A second banner at the end, only when there is a list to scroll past.
        if (stats.groups.isNotEmpty()) {
            item { AdSlot(AdPlacement.TIME_STATS, AdFormat.BANNER) }
        }
    }

    if (rangeOpen) {
        RangeSheet(
            initial = stats.range,
            onPreset = { viewModel.applyPreset(it); rangeOpen = false },
            onPick = { viewModel.setCustomRange(it); rangeOpen = false },
            onDismiss = { rangeOpen = false },
        )
    }
    coloring?.let { group ->
        ChallengeColorSheet(
            title = group.title,
            picked = state.pickedColors[group.id],
            current = group.colorIndex,
            onPick = { viewModel.setChallengeColor(group.id, it) },
            onDismiss = { coloring = null },
        )
    }
}

/** The colour of a group: a challenge or task from the palette, time without a challenge in grey. */
@Composable
internal fun colorOf(group: StatsGroup): Color = if (group.id == NO_CHALLENGE_GROUP_ID) NoChallengeColor else challengeColor(group.colorIndex)

/** Share of each challenge or task as a ring, with the total in the middle. */
@Composable
private fun DonutChart(stats: TimeStats, centerText: String, centerLabel: String, modifier: Modifier = Modifier) {
    if (stats.total <= 0) return
    val colors = stats.groups.map { colorOf(it) }
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Box(modifier = Modifier.widthIn(max = 200.dp).fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = size.minDimension * 0.16f
                val inset = stroke / 2
                val arcSize = Size(size.width - stroke, size.height - stroke)
                // A small gap between slices, unless one slice is the whole ring.
                val gap = if (stats.groups.size > 1) 2f else 0f
                var start = -90f
                stats.groups.forEachIndexed { i, group ->
                    val sweep = 360f * group.millis / stats.total
                    if (sweep - gap > 0f) {
                        drawArc(
                            color = colors[i],
                            startAngle = start + gap / 2,
                            sweepAngle = sweep - gap,
                            useCenter = false,
                            topLeft = Offset(inset, inset),
                            size = arcSize,
                            style = Stroke(width = stroke),
                        )
                    }
                    start += sweep
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(centerText, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(centerLabel, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun StatsCard(content: @Composable () -> Unit) {
    OnCard {
        Card(
            modifier = Modifier.fillMaxWidth().neumorphic(CardDefaults.shape),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(0.dp),
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { content() }
        }
    }
}

@Composable
private fun PeriodSelector(selected: StatsPeriod?, onSelect: (StatsPeriod) -> Unit, onCustom: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val count = StatsPeriod.entries.size + 1
    val segmentColors = SegmentedButtonDefaults.colors(
        activeContainerColor = colors.primary,
        activeContentColor = colors.onPrimary,
        inactiveContainerColor = colors.background,
        inactiveContentColor = colors.onBackground,
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        StatsPeriod.entries.forEachIndexed { index, period ->
            SegmentedButton(
                selected = period == selected,
                onClick = { onSelect(period) },
                shape = SegmentedButtonDefaults.itemShape(index, count),
                icon = {},
                colors = segmentColors,
            ) { Text(period.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) }
        }
        // A range of the user's own; tapping it again picks another one.
        SegmentedButton(
            selected = selected == null,
            onClick = onCustom,
            shape = SegmentedButtonDefaults.itemShape(count - 1, count),
            icon = {},
            colors = segmentColors,
        ) { Text("Custom", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) }
    }
}

/** Clockify's "Billable" filter: all entries, only billable or only not billable ones. */
@Composable
private fun BillableFilterRow(selected: BillableFilter, onSelect: (BillableFilter) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val count = BillableFilter.entries.size
    val segmentColors = SegmentedButtonDefaults.colors(
        activeContainerColor = colors.primary,
        activeContentColor = colors.onPrimary,
        inactiveContainerColor = colors.background,
        inactiveContentColor = colors.onBackground,
    )
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        BillableFilter.entries.forEachIndexed { index, filter ->
            SegmentedButton(
                selected = filter == selected,
                onClick = { onSelect(filter) },
                shape = SegmentedButtonDefaults.itemShape(index, count),
                icon = {},
                colors = segmentColors,
            ) { Text(filter.label, style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
private fun PeriodNavigator(stats: TimeStats, showToday: Boolean, onShift: (Int) -> Unit, onToday: () -> Unit) {
    val range = stats.range
    val label = when (stats.period) {
        StatsPeriod.DAY -> "${range.start.weekdayShort()}, ${range.start.long()}"
        StatsPeriod.WEEK -> "${range.start.short()} – ${range.end.long()}"
        StatsPeriod.MONTH -> "${monthName(range.start.month.ordinal + 1)} ${range.start.year}"
        StatsPeriod.YEAR -> "${range.start.year}"
        null -> rangeLabel(range)
    }
    val unit = stats.period?.label?.lowercase() ?: "range"
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onShift(-1) }) {
            Icon(PhosphorIcons.Regular.CaretLeft, contentDescription = "Previous $unit")
        }
        Text(
            label,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (showToday) TextButton(onClick = onToday) { Text("Today") }
        IconButton(onClick = { onShift(1) }) {
            Icon(PhosphorIcons.Regular.CaretRight, contentDescription = "Next $unit")
        }
    }
}

/**
 * Stacked bars per day (week, month) or per month (year); tap a bar to open it.
 * Up to [MAX_ROOMY_BARS] bars each get their hours above and their date below, with a minimum width
 * (scrolling sideways if needed). More bars (a month) are squeezed to fit, without hours and with a
 * slanted date under every 6th bar.
 */
@Composable
private fun BarChart(stats: TimeStats, onSelect: (StatsBar) -> Unit, modifier: Modifier = Modifier) {
    val bars = stats.bars
    val colorById = stats.groups.associate { it.id to colorOf(it) }
    val order = stats.groups.sortedBy { it.colorIndex }.map { it.id }
    val maxMillis = bars.maxOf { it.total }
    // The scale goes up to whole hours, or quarter hours below one hour.
    val step = if (maxMillis < MILLIS_PER_HOUR) MILLIS_PER_QUARTER_HOUR else MILLIS_PER_HOUR
    val scale = if (maxMillis <= 0) MILLIS_PER_HOUR else (ceil(maxMillis.toDouble() / step) * step).toLong()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val track = grid.copy(alpha = 0.3f)
    val compact = bars.size > MAX_ROOMY_BARS

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(formatDuration(scale), style = MaterialTheme.typography.labelSmall)
        // Room on the left for the first slanted date.
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().padding(start = if (compact) 32.dp else 0.dp)) {
            val slot = if (compact) maxWidth / bars.size else maxOf(MIN_BAR_SLOT, maxWidth / bars.size)
            val chartWidth = slot * bars.size
            Column(
                // Squeezed bars always fit, and scrolling would clip the first slanted date.
                modifier = Modifier
                    .then(if (compact) Modifier else Modifier.horizontalScroll(rememberScrollState()))
                    .width(chartWidth),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (!compact) Row {
                    bars.forEach { bar ->
                        Text(
                            hoursMinutes(bar.total),
                            modifier = Modifier.width(slot),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
                Canvas(
                    modifier = Modifier
                        .width(chartWidth)
                        .height(160.dp)
                        .pointerInput(bars) {
                            detectTapGestures { offset ->
                                val index = (offset.x / (size.width.toFloat() / bars.size)).toInt().coerceIn(0, bars.lastIndex)
                                onSelect(bars[index])
                            }
                        },
                ) {
                    val slotPx = size.width / bars.size
                    val barWidth = slotPx * 0.6f
                    val radius = CornerRadius(minOf(barWidth / 4, 6.dp.toPx()))
                    val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                    drawLine(grid, Offset(0f, 0f), Offset(size.width, 0f), pathEffect = dash)
                    drawLine(grid, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), pathEffect = dash)
                    bars.forEachIndexed { i, bar ->
                        val left = i * slotPx + (slotPx - barWidth) / 2
                        drawRoundRect(track, Offset(left, 0f), Size(barWidth, size.height), radius)
                        var bottom = size.height
                        order.forEach { id ->
                            val millis = bar.segments[id] ?: return@forEach
                            val height = size.height * millis / scale
                            drawRoundRect(
                                color = colorById.getValue(id),
                                topLeft = Offset(left, bottom - height),
                                size = Size(barWidth, height),
                                cornerRadius = radius,
                            )
                            bottom -= height
                        }
                    }
                }
                if (compact) {
                    SlantedLabels(bars, stats.bucket, slot, chartWidth)
                } else Row {
                    bars.forEach { bar ->
                        val date = bar.range.start
                        val text = if (stats.bucket == StatsBucket.MONTH) {
                            monthShort(date.month.ordinal + 1)
                        } else {
                            "${date.weekdayShort()}, ${date.short()}"
                        }
                        Text(
                            text,
                            modifier = Modifier.width(slot),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 2,
                        )
                    }
                }
            }
        }
    }
}

/** Dates under every 6th bar, slanting down to the left from the middle of their bar. */
@Composable
private fun SlantedLabels(bars: List<StatsBar>, bucket: StatsBucket, slot: Dp, width: Dp) {
    Box(modifier = Modifier.width(width).height(64.dp)) {
        bars.forEachIndexed { i, bar ->
            if (i % 6 != 0) return@forEachIndexed
            val date = bar.range.start
            val text = if (bucket == StatsBucket.MONTH) {
                "${monthShort(date.month.ordinal + 1)} ${date.year}"
            } else {
                "${date.weekdayShort()}, ${date.short()}"
            }
            Text(
                text,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier.layout { measurable, _ ->
                    val placeable = measurable.measure(Constraints())
                    val center = ((slot * i) + slot / 2).roundToPx()
                    layout(0, 0) {
                        // The text's right end sits under the bar; it turns around that point.
                        placeable.placeWithLayer(center - placeable.width, 4.dp.roundToPx()) {
                            rotationZ = -45f
                            transformOrigin = TransformOrigin(1f, 0f)
                        }
                    }
                },
            )
        }
    }
}

/** A bar's total as hours and minutes: "6:43", "11:05", "0:00". */
private fun hoursMinutes(millis: Long): String {
    val minutes = millis.coerceAtLeast(0) / 60_000
    return "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"
}

@Composable
private fun GroupRow(group: StatsGroup, earned: String?, onClick: (() -> Unit)?, onPickColor: (() -> Unit)? = null) {
    val color = colorOf(group)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (onPickColor != null) {
                // A bigger target for picking the challenge's colour.
                IconButton(onClick = onPickColor, modifier = Modifier.size(28.dp)) {
                    Box(Modifier.size(14.dp).background(color, CircleShape))
                }
            } else {
                Box(Modifier.size(10.dp).background(color, CircleShape))
            }
            Text(group.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatDuration(group.millis), fontWeight = FontWeight.SemiBold)
            Text("${(group.share * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
        }
        if (earned != null) {
            Text(
                earned,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.End),
            )
        }
        LinearProgressIndicator(
            progress = { group.share },
            modifier = Modifier.fillMaxWidth(),
            color = color,
            trackColor = MaterialTheme.colorScheme.outlineVariant,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
    }
}
