package tech.hookin.challengor.ui.screens.calendar

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import tech.hookin.challengor.domain.toRRule
import tech.hookin.challengor.model.CalendarEvent
import kotlin.time.ExperimentalTime

/**
 * Opens the new-event screen of Google Calendar (or whichever calendar app handles it), filled in.
 * Needs no permission: the user saves it there. Without a calendar app the .ics file is offered instead.
 */
@OptIn(ExperimentalTime::class)
@Composable
actual fun rememberDeviceCalendarExport(): (CalendarEvent) -> Unit {
    val context = LocalContext.current
    val ics = rememberIcsExport()
    return remember(context, ics) {
        { event ->
            // All-day events are stored at UTC midnights, which is what the calendar provider expects for them.
            val intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, event.title)
                .putExtra(CalendarContract.Events.DESCRIPTION, event.notes)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.start.toEpochMilliseconds())
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end.toEpochMilliseconds())
                .putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, event.allDay)
            event.recurrence.toRRule()?.let { intent.putExtra(CalendarContract.Events.RRULE, it) }
            try {
                context.startActivity(intent)
            } catch (_: ActivityNotFoundException) {
                ics(event)
            }
        }
    }
}
