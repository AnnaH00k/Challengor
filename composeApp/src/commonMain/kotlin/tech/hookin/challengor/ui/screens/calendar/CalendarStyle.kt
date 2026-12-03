package tech.hookin.challengor.ui.screens.calendar

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import tech.hookin.challengor.data.EventInput
import tech.hookin.challengor.domain.describe
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.ui.theme.ChallengorColors
import tech.hookin.challengor.ui.theme.challengeColor
import tech.hookin.challengor.ui.utils.short
import tech.hookin.challengor.ui.utils.weekdayShort

/** Height of one hour in the day and week grids. */
internal val HourHeight = 48.dp

/** Width of the hour labels left of the grid. */
internal val GutterWidth = 44.dp

/** The hour the grids open at. */
internal const val FIRST_VISIBLE_HOUR = 7

/** Event colours besides the default (the theme's primary colour), picked in the event sheet. */
internal val EventPalette: List<Color> = listOf(
    ChallengorColors.Rust,
    Color(0xFF3F6C9E),
    Color(0xFF7A4E91),
    Color(0xFF2F7D6B),
    Color(0xFFA67C00),
)

/**
 * An event's own colour: a colour of [EventPalette] by index, or a custom one picked freely, stored as
 * its (negative) ARGB value like challenge colours. `null` if it has none.
 */
internal fun eventColor(colorIndex: Int?): Color? = when {
    colorIndex == null -> null
    colorIndex < 0 -> Color(colorIndex)
    else -> EventPalette.getOrNull(colorIndex)
}

/**
 * Background and text colour of an event's block: its own colour, else [linkedColor] (the colour of the
 * challenge its task belongs to, see [CalendarUiState.colorOfLink]), else the theme's.
 */
@Composable
internal fun eventColors(colorIndex: Int?, linkedColor: Int? = null): Pair<Color, Color> {
    val background = eventColor(colorIndex) ?: linkedColor?.let(::challengeColor)
        ?: return MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.onPrimary
    return background to readableOn(background)
}

/** Background and text colour of [event]'s block in this calendar. */
@Composable
internal fun CalendarUiState.colorsOf(event: CalendarEvent): Pair<Color, Color> =
    eventColors(event.colorIndex, colorOfLink(event.link))

/** Text colour that can be read on [background]: dark on light colours, white on dark ones. */
private fun readableOn(background: Color): Color =
    if (background.luminance() > 0.5f) Color.Black.copy(alpha = 0.87f) else Color.White

/** "09:05" */
internal fun LocalTime.hhmm(): String = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

/** "Mon, Nov 30" */
internal fun LocalDate.dayLabel(): String = "${weekdayShort()}, ${short()}"

/** "Mon, Nov 30 · 09:00 – 10:00", "Mon, Nov 30 · All day", "Dec 24 – Dec 26 · All day". */
internal fun EventInput.whenText(): String = when {
    allDay && endDate > date -> "${date.dayLabel()} – ${endDate.dayLabel()} · All day"
    allDay -> "${date.dayLabel()} · All day"
    endDate > date -> "${date.dayLabel()} ${startTime.hhmm()} – ${endDate.dayLabel()} ${endTime.hhmm()}"
    else -> "${date.dayLabel()} · ${startTime.hhmm()} – ${endTime.hhmm()}"
}

/** "Repeats every day", or `null` for a one-off event. */
internal fun Recurrence?.eventRepeatText(): String? = this?.let { "Repeats: ${it.describe()}" }

/** The reminder choices of the event sheet, in minutes before the start. */
internal val ReminderChoices: List<Int?> = listOf(null, 0, 10, 30, 60, 24 * 60)

internal fun reminderLabel(minutes: Int?): String = when (minutes) {
    null -> "None"
    0 -> "At start"
    in 1 until 60 -> "$minutes min before"
    60 -> "1 h before"
    24 * 60 -> "1 day before"
    else -> if (minutes % 60 == 0) "${minutes / 60} h before" else "$minutes min before"
}
