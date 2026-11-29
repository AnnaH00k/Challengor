package tech.hookin.challengor.ui.screens.calendar

import androidx.compose.runtime.Composable
import tech.hookin.challengor.model.CalendarEvent

/** Desktop saves an .ics file where the user picks; calendar apps import it. */
@Composable
actual fun rememberDeviceCalendarExport(): (CalendarEvent) -> Unit = rememberIcsExport()
