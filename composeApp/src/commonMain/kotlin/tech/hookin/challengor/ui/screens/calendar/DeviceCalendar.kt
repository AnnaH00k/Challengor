package tech.hookin.challengor.ui.screens.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlinx.datetime.TimeZone
import tech.hookin.challengor.domain.IcsWriter
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.ui.utils.rememberFileSender
import tech.hookin.challengor.ui.utils.safeFileName
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * "Add to device calendar": hands an event (all its repeats) to the platform's calendar.
 * Android opens the calendar app's new-event screen; elsewhere the event is saved, shared or
 * downloaded as an .ics file that any calendar app imports. Call it where a dialog may show.
 */
@Composable
expect fun rememberDeviceCalendarExport(): (CalendarEvent) -> Unit

/** The event as an .ics file, via the platform's file sender (share sheet, save dialog or download). */
@OptIn(ExperimentalTime::class)
@Composable
internal fun rememberIcsExport(): (CalendarEvent) -> Unit {
    val send = rememberFileSender()
    return remember(send) {
        { event ->
            send(icsFileName(event), IcsWriter.write(event, TimeZone.currentSystemDefault(), Clock.System.now()))
        }
    }
}

internal fun icsFileName(event: CalendarEvent): String = safeFileName(event.title).ifEmpty { "event" } + ".ics"
