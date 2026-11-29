package tech.hookin.challengor.ui.screens.calendar

import androidx.compose.runtime.Composable
import tech.hookin.challengor.model.CalendarEvent

/** The browser downloads an .ics file; calendar apps import it. */
@Composable
actual fun rememberDeviceCalendarExport(): (CalendarEvent) -> Unit = rememberIcsExport()
