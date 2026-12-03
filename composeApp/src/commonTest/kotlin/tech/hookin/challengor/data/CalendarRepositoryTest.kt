@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.data

import kotlinx.datetime.DayOfWeek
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

    private fun at(day: Int, hour: Int, minute: Int = 0) = LocalDateTime(2026, 12, day, hour, minute)

    @Test
    fun moveKeepsTheLength() {
        val input = EventInput(title = "Dentist", date = LocalDate(2026, 12, 1), startTime = LocalTime(14, 0), endTime = LocalTime(15, 30))
        val event = assertNotNull(calendar.create(anna.id, input))

        val moved = assertNotNull(calendar.move(anna.id, event.id, from = at(1, 14), to = at(3, 9, 15)))

        assertEquals(event.id, moved.id)
        assertEquals(at(3, 9, 15).toInstant(utc), moved.start)
        assertEquals(90.minutes, moved.end - moved.start)
        assertEquals("Dentist", moved.title)
        assertEquals(moved, app.store.current.calendarEventsOf(anna.id).single())
    }

    @Test
    fun movingARepeatShiftsTheWholeSeries() {
        val weekly = Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
        // Mondays and Wednesdays from Mon 30 Nov, 08:00–09:00.
        val event = assertNotNull(
            calendar.create(anna.id, EventInput(title = "Gym", date = today, startTime = LocalTime(8, 0), endTime = LocalTime(9, 0), recurrence = weekly)),
        )

        // Wednesday's repeat is dragged to Thursday 10:00: one day and two hours later.
        val moved = assertNotNull(calendar.move(anna.id, event.id, from = at(2, 8), to = at(3, 10)))

        assertEquals(at(1, 10).toInstant(utc), moved.start, "the first repeat moves by the same amount")
        assertEquals(60.minutes, moved.end - moved.start)
        assertEquals(Recurrence.Weekdays(setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY)), moved.recurrence)
    }

    @Test
    fun invalidMovesAreRejected() {
        val event = assertNotNull(calendar.create(anna.id, EventInput(title = "Call", date = today)))

        assertNull(calendar.move(ben.id, event.id, from = at(1, 9), to = at(2, 9)), "only the owner may move it")
        assertNull(calendar.move(anna.id, "missing", from = at(1, 9), to = at(2, 9)))
        assertNull(calendar.duplicate(ben.id, event.id, at(2, 9)), "nor copy it")
        assertEquals(event, app.store.current.calendarEventsOf(anna.id).single(), "unchanged")
    }

    @Test
    fun duplicateMakesAOneOffCopy() {
        val input = EventInput(
            title = "Read",
            date = today,
            startTime = LocalTime(20, 0),
            endTime = LocalTime(20, 45),
            recurrence = Recurrence.Daily,
            link = TaskLink(participation.id, task.id),
            notes = "Chapter 3",
            reminderMinutes = 10,
            colorIndex = 2,
        )
        val original = assertNotNull(calendar.create(anna.id, input))

        val copy = assertNotNull(calendar.duplicate(anna.id, original.id, at(5, 7, 30)))

        assertTrue(copy.id != original.id)
        assertEquals(at(5, 7, 30).toInstant(utc), copy.start)
        assertEquals(45.minutes, copy.end - copy.start)
        assertNull(copy.recurrence, "the copy happens once")
        assertEquals(listOf("Read", "Chapter 3"), listOf(copy.title, copy.notes))
        assertEquals(Triple(input.link, 10, 2), Triple(copy.link, copy.reminderMinutes, copy.colorIndex))
        assertEquals(original, app.store.current.calendarEvents.single { it.id == original.id }, "the original is unchanged")
    }

    @Test
    fun duplicatingAnAllDayEventKeepsItsDays() {
        val trip = assertNotNull(
            calendar.create(anna.id, EventInput(title = "Trip", date = LocalDate(2026, 12, 24), endDate = LocalDate(2026, 12, 26), allDay = true)),
        )

        val copy = assertNotNull(calendar.duplicate(anna.id, trip.id, at(28, 0)))

        assertTrue(copy.allDay)
        assertEquals(LocalDate(2026, 12, 28) to LocalDate(2026, 12, 30), EventInput.from(copy, utc).let { it.date to it.endDate })
    }

    @Test
    fun rescheduleGivesNewTimes() {
        val event = assertNotNull(calendar.create(anna.id, EventInput(title = "Dentist", date = LocalDate(2026, 12, 1), startTime = LocalTime(14, 0), endTime = LocalTime(15, 0))))

        // The bottom edge dragged to 16:30.
        val longer = assertNotNull(calendar.reschedule(anna.id, event.id, from = at(1, 14), newStart = at(1, 14), newEnd = at(1, 16, 30)))
        assertEquals(at(1, 14).toInstant(utc), longer.start)
        assertEquals(at(1, 16, 30).toInstant(utc), longer.end)

        // Then the top edge dragged to 13:15.
        val earlier = assertNotNull(calendar.reschedule(anna.id, event.id, from = at(1, 14), newStart = at(1, 13, 15), newEnd = at(1, 16, 30)))
        assertEquals(at(1, 13, 15).toInstant(utc), earlier.start)
        assertEquals(at(1, 16, 30).toInstant(utc), earlier.end)
        assertEquals(earlier, app.store.current.calendarEventsOf(anna.id).single())
    }

    @Test
    fun rescheduleRefusesAnEndBeforeTheStart() {
        val event = assertNotNull(calendar.create(anna.id, EventInput(title = "Call", date = LocalDate(2026, 12, 1), startTime = LocalTime(9, 0), endTime = LocalTime(10, 0))))

        assertNull(calendar.reschedule(anna.id, event.id, from = at(1, 9), newStart = at(1, 9), newEnd = at(1, 8)))
        assertNull(calendar.reschedule(ben.id, event.id, from = at(1, 9), newStart = at(1, 9), newEnd = at(1, 11)), "only the owner may change it")
        assertEquals(event, app.store.current.calendarEventsOf(anna.id).single(), "unchanged")
    }

    @Test
    fun resizingARepeatResizesTheWholeSeries() {
        // Every day from Mon 30 Nov, 08:00–09:00.
        val event = assertNotNull(
            calendar.create(anna.id, EventInput(title = "Gym", date = today, startTime = LocalTime(8, 0), endTime = LocalTime(9, 0), recurrence = Recurrence.Daily)),
        )

        // Thursday's repeat gets its top edge dragged to 07:30.
        val resized = assertNotNull(calendar.reschedule(anna.id, event.id, from = at(3, 8), newStart = at(3, 7, 30), newEnd = at(3, 9)))

        assertEquals(LocalDateTime(today, LocalTime(7, 30)).toInstant(utc), resized.start, "the series still starts on its first day")
        assertEquals(90.minutes, resized.end - resized.start, "every repeat gets the new length")
        assertEquals(Recurrence.Daily, resized.recurrence)
    }

    @Test
    fun duplicateAtTheSameTimeAddsACopyBesideIt() {
        val original = assertNotNull(calendar.create(anna.id, EventInput(title = "Read", date = today, startTime = LocalTime(20, 0), endTime = LocalTime(20, 45))))

        val copy = assertNotNull(calendar.duplicate(anna.id, original.id, LocalDateTime(today, LocalTime(20, 0))))

        assertEquals(original.start to original.end, copy.start to copy.end)
        assertEquals(2, app.store.current.calendarEventsOf(anna.id).size)
    }

    @Test
    fun setColorChangesOnlyTheColour() {
        val event = assertNotNull(
            calendar.create(anna.id, EventInput(title = "Read", date = today, startTime = LocalTime(20, 0), endTime = LocalTime(20, 45), recurrence = Recurrence.Daily)),
        )

        val rust = assertNotNull(calendar.setColor(anna.id, event.id, 0))
        assertEquals(event.copy(colorIndex = 0, updatedAt = rust.updatedAt), rust, "only the colour changes")

        assertNull(assertNotNull(calendar.setColor(anna.id, event.id, null)).colorIndex, "back to the default")
        assertNull(calendar.setColor(ben.id, event.id, 1), "only the owner may change it")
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
