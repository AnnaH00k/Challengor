package tech.hookin.challengor.domain

import kotlin.test.Test
import kotlin.test.assertEquals

class CalendarDragTest {
    // One hour is 48 px tall, so 12 px are 15 minutes; a day column is 100 px wide.
    private fun drag(
        startMinute: Int = 9 * 60,
        lengthMinutes: Int = 60,
        dayIndex: Int = 2,
        dayCount: Int = 7,
        dx: Float = 0f,
        dy: Float = 0f,
    ) = dragTarget(startMinute, lengthMinutes, dayIndex, dayCount, dx, dy, hourHeightPx = 48f, columnWidthPx = 100f)

    @Test
    fun snapsToQuarterHours() {
        assertEquals(DragTarget(0, 9 * 60 + 15), drag(dy = 12f))
        assertEquals(DragTarget(0, 9 * 60 + 15), drag(dy = 15f), "a little past a quarter rounds back to it")
        assertEquals(DragTarget(0, 9 * 60 + 30), drag(dy = 19f), "past halfway rounds up")
        assertEquals(DragTarget(0, 8 * 60 + 45), drag(dy = -12f))
        assertEquals(DragTarget(0, 9 * 60 + 15), drag(startMinute = 9 * 60 + 10), "an odd start lands on the nearest quarter")
    }

    @Test
    fun changesDayInWeekView() {
        assertEquals(DragTarget(1, 9 * 60), drag(dx = 60f))
        assertEquals(DragTarget(0, 9 * 60), drag(dx = 40f), "less than half a column stays")
        assertEquals(DragTarget(-2, 10 * 60), drag(dx = -210f, dy = 48f))
    }

    @Test
    fun staysWithinTheVisibleDays() {
        assertEquals(DragTarget(-2, 9 * 60), drag(dx = -1000f), "not before the first column")
        assertEquals(DragTarget(4, 9 * 60), drag(dx = 1000f), "not past the last column")
        assertEquals(DragTarget(0, 9 * 60), drag(dayIndex = 0, dayCount = 1, dx = 300f), "the day view has one day")
    }

    @Test
    fun staysWithinTheDay() {
        assertEquals(DragTarget(0, 0), drag(dy = -1000f), "not before midnight")
        assertEquals(DragTarget(0, 23 * 60), drag(dy = 1000f), "an hour-long block ends at midnight at the latest")
        assertEquals(DragTarget(0, 22 * 60 + 45), drag(lengthMinutes = 70, dy = 1000f), "the latest quarter it still fits in")
        assertEquals(DragTarget(0, 0), drag(lengthMinutes = 24 * 60, dy = 200f), "a whole-day block can't move in time")
    }
}
