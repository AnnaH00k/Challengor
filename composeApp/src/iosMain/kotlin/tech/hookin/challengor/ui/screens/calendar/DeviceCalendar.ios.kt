package tech.hookin.challengor.ui.screens.calendar

import androidx.compose.runtime.Composable
import tech.hookin.challengor.model.CalendarEvent

/** iOS shares or saves the .ics file (Files, Mail, …); opening it adds it to Calendar. EventKit would need project changes. */
@Composable
actual fun rememberDeviceCalendarExport(): (CalendarEvent) -> Unit = rememberIcsExport()
