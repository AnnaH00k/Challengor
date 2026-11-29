package tech.hookin.challengor.notifications

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import tech.hookin.challengor.data.CalendarRepository
import tech.hookin.challengor.data.EventInput
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.model.Recurrence
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EventReminderTest {
    private val clock = FakeClock(LocalDate(2026, 11, 30))
    private val app = testContainer(clock = clock)
    private val me = assertNotNull(app.auth.createLocalProfile("Anna"))
    private val utc = TimeZone.UTC
    private val calendar = CalendarRepository(app.store, clock) { utc }
    private val hour = 3_600_000L

    private fun plan(days: Int = 2) =
        NotificationPlanner.plan(app.store.current, NotificationSettings(), clock.nowMillis(), utc, days)
            .filter { it.slot.kind == NotificationKind.EVENT }

    @Test
    fun eventWithAReminderIsPlannedAheadOfItsStart() {
        val event = assertNotNull(
            calendar.create(
                me.id,
                EventInput(title = "Dentist", date = clock.today(), startTime = LocalTime(14, 0), endTime = LocalTime(15, 0), reminderMinutes = 30),
            ),
        )
        val reminder = plan().single()
        assertEquals("Dentist", reminder.title)
        assertEquals("Today · 14:00 – 15:00", reminder.text)
        assertEquals(clock.today().toEpochDays() * 24 * hour + 13 * hour + hour / 2, reminder.fireAtMillis)
        // Rebuilt at fire time from the slot, as Android does.
        assertEquals(reminder, NotificationPlanner.build(reminder.slot, app.store.current, clock.today(), utc))

        calendar.delete(me.id, event.id)
        assertTrue(plan().isEmpty())
        assertNull(NotificationPlanner.build(reminder.slot, app.store.current, clock.today(), utc))
    }

    @Test
    fun repeatingEventsGetOneReminderPerDayAndNoneWithoutAReminder() {
        assertNotNull(calendar.create(me.id, EventInput(title = "Stand-up", date = clock.today(), recurrence = Recurrence.Daily, reminderMinutes = 10)))
        assertNotNull(calendar.create(me.id, EventInput(title = "Quiet", date = clock.today())))
        val reminders = plan(days = 3)
        assertEquals(3, reminders.size)
        assertTrue(reminders.all { it.title == "Stand-up" })
        assertEquals(3, reminders.map { it.id }.toSet().size)
    }
}
