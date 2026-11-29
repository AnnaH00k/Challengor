@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toInstant
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.model.Timing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime

class CalendarRepositoryTest {
    private val clock = FakeClock(LocalDate(2026, 11, 30))
    private val app = testContainer(clock = clock)
    private val utc = TimeZone.UTC
    private val calendar = CalendarRepository(app.store, clock) { utc }
    private val anna = assertNotNull(app.auth.register("Anna", "anna@example.com", "secret1"))
    private val ben = assertNotNull(app.auth.register("Ben", "ben@example.com", "secret1"))
    private val challenge = assertNotNull(
        app.challenges.create(
            ChallengeDraft(title = "Run", topicsInput = "Sport", timing = Timing.Relative(10), tasks = mapOf(null to listOf(TaskDraft("Run 5 km")))),
            anna.id,
        ),
    )
    private val participation = assertNotNull(app.store.current.activeParticipation(challenge.id, anna.id))
    private val task = app.store.current.tasksOf(challenge.id).single()
    private val today = clock.today()

    @Test
    fun scheduleTaskCreatesALinkedEventTitledAfterTheTask() {
        val event = assertNotNull(calendar.scheduleTask(anna.id, participation.id, task.id, today, LocalTime(7, 30), 45.minutes))

        assertEquals("Run 5 km", event.title)
        assertEquals(TaskLink(participation.id, task.id), event.link)
        assertEquals(anna.id, event.ownerId)
        assertEquals(LocalDateTime(2026, 11, 30, 7, 30).toInstant(utc), event.start)
        assertEquals(45.minutes, event.end - event.start)
        assertFalse(event.allDay)
        assertEquals(listOf(event), app.store.current.calendarEventsOf(anna.id))
    }

    @Test
    fun scheduleTaskRejectsSomeoneElsesTask() {
        assertNull(calendar.scheduleTask(ben.id, participation.id, task.id, today, LocalTime(7, 0)))
        assertNull(calendar.scheduleTask(anna.id, participation.id, "nope", today, LocalTime(7, 0)))
        assertTrue(app.store.current.calendarEvents.isEmpty())
    }

    @Test
    fun overnightTaskSlotEndsTheNextDay() {
        val event = assertNotNull(calendar.scheduleTask(anna.id, participation.id, task.id, today, LocalTime(23, 30), 60.minutes))
        assertEquals(LocalDateTime(2026, 12, 1, 0, 30).toInstant(utc), event.end)
    }

    @Test
    fun createUpdateAndSoftDelete() {
        val input = EventInput(title = "Dentist", date = today, startTime = LocalTime(14, 0), endTime = LocalTime(15, 0), reminderMinutes = 30)
        val event = assertNotNull(calendar.create(anna.id, input))
        assertEquals(30, event.reminderMinutes)
        assertEquals(input, EventInput.from(event, utc), "the form shows what was entered")

        val moved = assertNotNull(calendar.update(anna.id, event.id, input.copy(title = "Dentist (moved)", startTime = LocalTime(16, 0), endTime = LocalTime(17, 0))))
        assertEquals(event.id, moved.id)
        assertEquals("Dentist (moved)", app.store.current.calendarEventsOf(anna.id).single().title)

        assertNull(calendar.update(ben.id, event.id, input), "only the owner may change it")
        assertFalse(calendar.delete(ben.id, event.id))
        assertTrue(calendar.delete(anna.id, event.id))
        assertTrue(app.store.current.calendarEventsOf(anna.id).isEmpty())
        assertTrue(app.store.current.calendarEvents.single().deleted, "kept as deleted, for sync")
    }

    @Test
    fun invalidInputIsRejected() {
        assertNull(calendar.create(anna.id, EventInput(title = " ", date = today)))
        assertNull(calendar.create(anna.id, EventInput(title = "Back to front", date = today, startTime = LocalTime(10, 0), endTime = LocalTime(9, 0))))
        assertNull(calendar.create(anna.id, EventInput(title = "Never", date = today, recurrence = Recurrence.Weekdays(emptySet()))))
        assertNull(calendar.create(ben.id, EventInput(title = "Not mine", date = today, link = TaskLink(participation.id, task.id))))
        assertTrue(app.store.current.calendarEvents.isEmpty())
    }

    @Test
    fun allDayEventsAreStoredAtUtcMidnights() {
        val event = assertNotNull(
            calendar.create(anna.id, EventInput(title = "Trip", date = LocalDate(2026, 12, 24), endDate = LocalDate(2026, 12, 26), allDay = true)),
        )
        assertEquals(LocalDate(2026, 12, 24).atStartOfDayIn(utc), event.start)
        assertEquals(LocalDate(2026, 12, 27).atStartOfDayIn(utc), event.end)
        assertEquals(LocalDate(2026, 12, 26), EventInput.from(event, utc).endDate)
    }

    @Test
    fun everyNDaysCountsFromTheEventsDay() {
        val event = assertNotNull(
            calendar.create(anna.id, EventInput(title = "Long run", date = today, recurrence = Recurrence.EveryNDays(3, LocalDate(2000, 1, 1)))),
        )
        assertEquals(Recurrence.EveryNDays(3, today), event.recurrence)
    }

    @Test
    fun eventsSurviveABackup() {
        assertNotNull(calendar.scheduleTask(anna.id, participation.id, task.id, today, LocalTime(7, 0)))
        val backup = app.transfer.exportBackup()

        val fresh = testContainer()
        assertEquals(BackupImport.Restored(skipped = 0), fresh.importBackup(backup))
        val restored = fresh.store.current.calendarEventsOf(anna.id).single()
        assertEquals(TaskLink(participation.id, task.id), restored.link)
    }
}
