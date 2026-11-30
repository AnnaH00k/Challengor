package tech.hookin.challengor.ui.screens.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.regular.CaretLeft
import com.adamglin.phosphoricons.regular.CaretRight
import tech.hookin.challengor.domain.StatsBar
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
import tech.hookin.challengor.ui.theme.OnCard
import tech.hookin.challengor.ui.theme.neumorphic
import tech.hookin.challengor.ui.utils.formatDuration
import tech.hookin.challengor.ui.utils.long
import tech.hookin.challengor.ui.utils.monthName
import tech.hookin.challengor.ui.utils.monthShort
import tech.hookin.challengor.ui.utils.short
import tech.hookin.challengor.ui.utils.weekdayShort
import kotlin.math.ceil

private const val MILLIS_PER_HOUR = 3_600_000L
private const val MILLIS_PER_QUARTER_HOUR = 900_000L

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
 */
@Composable
fun TimeStatsScreen(
    viewModel: TimeStatsViewModel,
    onBack: () -> Unit,
    onOpenChallengeStats: (String) -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val stats = state.stats

    Scaffold(
        topBar = { BackTopBar(title = "Time · ${state.title}", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        ContentList(Modifier.padding(padding)) {
            item { PeriodSelector(stats.period, viewModel::setPeriod) }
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
                    Text("Total", style = MaterialTheme.typography.labelLarge)
                    Text(
                        formatDuration(stats.total),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    if (state.isRunning) {
                        Text("Includes the running timer", style = MaterialTheme.typography.labelSmall)
                    }
                    if (stats.bars.isNotEmpty()) {
                        BarChart(
                            stats = stats,
                            onSelect = { bar -> viewModel.drillDown(bar.range.start) },
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                }
            }

            item { AdSlot(AdPlacement.TIME_STATS, AdFormat.BANNER) }

            if (stats.groups.isEmpty()) {
                item { EmptyState("No time tracked in this ${stats.period.label.lowercase()}.") }
            } else {
                item { SectionTitle(if (state.isAllChallenges) "By challenge" else "By task") }
                item {
                    StatsCard {
                        stats.groups.forEach { group ->
                            GroupRow(
                                group = group,
                                onClick = if (state.isAllChallenges && group.id != NO_CHALLENGE_GROUP_ID) ({ onOpenChallengeStats(group.id) }) else null,
                            )
                        }
                    }
                }
            }

            if (stats.period == StatsPeriod.DAY && stats.entries.isNotEmpty()) {
                item { SectionTitle("Entries") }
                item {
                    StatsCard {
                        stats.entries.forEach { entry ->
                            val label = state.entryLabels[entry.id]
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
private fun PeriodSelector(selected: StatsPeriod, onSelect: (StatsPeriod) -> Unit) {
    val colors = MaterialTheme.colorScheme
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        StatsPeriod.entries.forEachIndexed { index, period ->
            SegmentedButton(
                selected = period == selected,
                onClick = { onSelect(period) },
                shape = SegmentedButtonDefaults.itemShape(index, StatsPeriod.entries.size),
                icon = {},
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = colors.primary,
                    activeContentColor = colors.onPrimary,
                    inactiveContainerColor = colors.background,
                    inactiveContentColor = colors.onBackground,
                ),
            ) { Text(period.label) }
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
    }
    val unit = stats.period.label.lowercase()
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
 * Colours of the challenges or tasks, taken from the theme so they work in light and dark.
 * The time tracker on Today uses them too, so a challenge has the same colour in both.
 */
@Composable
internal fun groupColors(): List<Color> {
    val c = MaterialTheme.colorScheme
    return listOf(
        c.primary, c.tertiary, c.error, c.secondary,
        c.primary.copy(alpha = 0.5f), c.tertiary.copy(alpha = 0.5f), c.error.copy(alpha = 0.5f), c.outline,
    )
}

/** Stacked bars per day (week, month) or per month (year); tap a bar to open it. */
@Composable
private fun BarChart(stats: TimeStats, onSelect: (StatsBar) -> Unit, modifier: Modifier = Modifier) {
    val bars = stats.bars
    val palette = groupColors()
    val colorIndex = stats.groups.associate { it.id to it.colorIndex }
    val order = stats.groups.sortedBy { it.colorIndex }.map { it.id }
    val maxMillis = bars.maxOf { it.total }
    // The scale goes up to whole hours, or quarter hours below one hour.
    val step = if (maxMillis < MILLIS_PER_HOUR) MILLIS_PER_QUARTER_HOUR else MILLIS_PER_HOUR
    val scale = if (maxMillis <= 0) MILLIS_PER_HOUR else (ceil(maxMillis.toDouble() / step) * step).toLong()
    val grid = MaterialTheme.colorScheme.outlineVariant
    val track = grid.copy(alpha = 0.3f)

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(formatDuration(scale), style = MaterialTheme.typography.labelSmall)
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(160.dp)
                .pointerInput(bars) {
                    detectTapGestures { offset ->
                        val index = (offset.x / (size.width.toFloat() / bars.size)).toInt().coerceIn(0, bars.lastIndex)
                        onSelect(bars[index])
                    }
                },
        ) {
            val slot = size.width / bars.size
            val barWidth = slot * if (bars.size > 12) 0.7f else 0.55f
            val radius = CornerRadius(minOf(barWidth / 4, 6.dp.toPx()))
            val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
            drawLine(grid, Offset(0f, 0f), Offset(size.width, 0f), pathEffect = dash)
            drawLine(grid, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), pathEffect = dash)
            bars.forEachIndexed { i, bar ->
                val left = i * slot + (slot - barWidth) / 2
                drawRoundRect(track, Offset(left, 0f), Size(barWidth, size.height), radius)
                var bottom = size.height
                order.forEach { id ->
                    val millis = bar.segments[id] ?: return@forEach
                    val height = size.height * millis / scale
                    drawRoundRect(
                        color = palette[(colorIndex[id] ?: 0).mod(palette.size)],
                        topLeft = Offset(left, bottom - height),
                        size = Size(barWidth, height),
                        cornerRadius = radius,
                    )
                    bottom -= height
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            bars.forEachIndexed { i, bar ->
                val date = bar.range.start
                val text = when (stats.period) {
                    StatsPeriod.WEEK -> date.weekdayShort()
                    StatsPeriod.MONTH -> if (date.day == 1 || date.day % 5 == 0) "${date.day}" else ""
                    StatsPeriod.YEAR -> monthShort(i + 1).take(1)
                    StatsPeriod.DAY -> ""
                }
                Text(
                    text,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun GroupRow(group: StatsGroup, onClick: (() -> Unit)?) {
    val palette = groupColors()
    val color = palette[group.colorIndex.mod(palette.size)]
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(10.dp).background(color, CircleShape))
            Text(group.title, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(formatDuration(group.millis), fontWeight = FontWeight.SemiBold)
            Text("${(group.share * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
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
