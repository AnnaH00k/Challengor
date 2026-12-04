package tech.hookin.challengor.ui.screens.calendar

import tech.hookin.challengor.ui.utils.formatDuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.EventOccurrence
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.domain.shortName

private const val MAX_EVENTS_PER_DAY = 3

/**
 * A 6 × 7 month grid, Monday first. Each day shows up to three events and, in its corner, how many of
 * its tasks are done. Tapping a day opens it; tapping the count opens the day's tasks.
 */
@Composable
internal fun MonthGrid(
    state: CalendarUiState,
    onOpenDay: (LocalDate) -> Unit,
    onOpenDayTasks: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val lineColor = colors.outlineVariant
    Column(modifier = modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            DayOfWeek.entries.forEach { day ->
                Text(
                    day.shortName,
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    textAlign = TextAlign.Center,
                )
            }
        }
        state.days.chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                week.forEach { date ->
                    MonthCell(
                        date = date,
                        inMonth = date.month == state.anchor.month,
                        isToday = date == state.today,
                        events = state.occurrencesOn(date),
                        linkedColorOf = state::colorOfLink,
                        tasks = state.taskCountOn(date),
                        trackedMillis = state.trackedMillisOn(date),
                        onClick = { onOpenDay(date) },
                        onOpenTasks = { onOpenDayTasks(date) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .drawBehind {
                                drawLine(lineColor, Offset(0f, 0f), Offset(size.width, 0f))
                                drawLine(lineColor, Offset(0f, 0f), Offset(0f, size.height))
                            },
                    )
                }
            }
        }
    }
}

@Composable
private fun MonthCell(
    date: LocalDate,
    inMonth: Boolean,
    isToday: Boolean,
    events: List<EventOccurrence>,
    /** The colour of the challenge an event's task belongs to, see [CalendarUiState.colorOfLink]. */
    linkedColorOf: (TaskLink?) -> Int?,
    tasks: TaskCount,
    trackedMillis: Long,
    onClick: () -> Unit,
    onOpenTasks: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.clickable(onClick = onClick).padding(1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        DayNumber(date, isToday, dim = !inMonth)
        events.take(MAX_EVENTS_PER_DAY).forEach { occurrence ->
            val (background, content) = eventColors(occurrence.event.colorIndex, linkedColorOf(occurrence.event.link))
            Text(
                occurrence.event.title,
                style = MaterialTheme.typography.labelSmall,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(3.dp)).background(background).padding(horizontal = 2.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        if (trackedMillis > 0) {
            // The day's tracked time, like in the statistics.
            Text(
                formatDuration(trackedMillis),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurface.copy(alpha = if (inMonth) 0.85f else 0.45f),
                maxLines = 1,
                overflow = TextOverflow.Clip,
                modifier = Modifier.semantics { contentDescription = "${formatDuration(trackedMillis)} tracked" },
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (events.size > MAX_EVENTS_PER_DAY) {
                Text("+${events.size - MAX_EVENTS_PER_DAY}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
            Spacer(Modifier.weight(1f))
            if (!tasks.isEmpty) MonthTaskBadge(tasks, inMonth, onOpenTasks)
        }
    }
}

/** The day's task count in the corner of a month cell, filled once all are done. */
@Composable
private fun MonthTaskBadge(count: TaskCount, inMonth: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (inMonth) 1f else 0.5f
    Text(
        count.label,
        style = MaterialTheme.typography.labelSmall,
        color = (if (count.allDone) colors.onPrimary else colors.onSurface).copy(alpha = alpha),
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background((if (count.allDone) colors.primary else colors.surface).copy(alpha = alpha))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp)
            .semantics { contentDescription = "${count.done} of ${count.total} tasks done" },
    )
}
