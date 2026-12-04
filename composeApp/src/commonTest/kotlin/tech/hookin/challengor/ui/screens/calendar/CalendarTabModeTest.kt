package tech.hookin.challengor.ui.screens.calendar

import tech.hookin.challengor.ui.navigation.ScreenshotRoute
import kotlin.test.Test
import kotlin.test.assertEquals

class CalendarTabModeTest {

    @Test
    fun startsOnTheCalendarByDefault() {
        assertEquals(CalendarTabMode.CALENDAR, initialCalendarTabMode(null))
        assertEquals(CalendarTabMode.CALENDAR, initialCalendarTabMode(ScreenshotRoute.CALENDAR))
    }

    @Test
    fun trackerScreenshotStartsOnTheTracker() {
        assertEquals(CalendarTabMode.TRACKER, initialCalendarTabMode(ScreenshotRoute.TRACKER))
    }

    @Test
    fun switchHasThreeModesInOrder() {
        assertEquals(listOf("Calendar", "Tracker", "Reports"), CalendarTabMode.entries.map { it.label })
    }
}
