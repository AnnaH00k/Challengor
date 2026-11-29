package tech.hookin.challengor.ui.screens.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.shortName

private const val MAX_ITEMS_PER_DAY = 3

/** One line in a month cell: an event (in its colour) or a due task (with a dot). */
private class MonthItem(val title: String, val color: Color, val isEvent: Boolean, val done: Boolean, val content: Color = color)

/** A 6 × 7 month grid, Monday first. Each day shows up to three events and tasks; tapping a day opens it. */
@Composable
internal fun MonthGrid(state: CalendarUiState, onOpenDay: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val lineColor = colors.outlineVariant
    Column(modifier = modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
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
                    val items = buildList {
                        state.occurrencesOn(date).forEach { occurrence ->
                            val (background, content) = eventColors(occurrence.event.colorIndex)
                            add(MonthItem(occurrence.event.title, background, isEvent = true, done = false, content = content))
                        }
                        state.tasksOn(date).forEach { task ->
                            add(MonthItem(task.title, colors.onBackground, isEvent = false, done = task.isComplete))
                        }
                    }
                    MonthCell(
                        date = date,
                        inMonth = date.month == state.anchor.month,
                        isToday = date == state.today,
                        items = items,
                        onClick = { onOpenDay(date) },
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
    items: List<MonthItem>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier.clickable(onClick = onClick).padding(1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        DayNumber(date, isToday, dim = !inMonth)
        items.take(MAX_ITEMS_PER_DAY).forEach { item ->
            if (item.isEvent) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.labelSmall,
                    color = item.content,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(3.dp)).background(item.color).padding(horizontal = 2.dp),
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Box(
                        Modifier.size(5.dp).clip(CircleShape)
                            .background(if (item.done) colors.primary else colors.onBackground.copy(alpha = 0.5f)),
                    )
                    Text(
                        item.title,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onBackground.copy(alpha = if (inMonth) 1f else 0.5f),
                        textDecoration = if (item.done) TextDecoration.LineThrough else null,
                        maxLines = 1,
                        overflow = TextOverflow.Clip,
                        modifier = Modifier.padding(start = 2.dp),
                    )
                }
            }
        }
        if (items.size > MAX_ITEMS_PER_DAY) {
            Text("+${items.size - MAX_ITEMS_PER_DAY}", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
        }
    }
}
