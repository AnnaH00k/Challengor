@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.daysUntil
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import tech.hookin.challengor.domain.MAX_EVENT_DAYS
import tech.hookin.challengor.domain.lastDate
import tech.hookin.challengor.domain.validate
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.MAX_EVENT_NOTES_LENGTH
import tech.hookin.challengor.model.MAX_EVENT_REMINDER_MINUTES
import tech.hookin.challengor.model.MAX_EVENT_TITLE_LENGTH
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.newId
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * An event as entered in the event sheet, in local dates and times.
 *
 * @property endDate For all-day events the last day (inclusive); for timed ones the day [endTime] is on.
 */
data class EventInput(
    val title: String,
    val date: LocalDate,
    val startTime: LocalTime = LocalTime(9, 0),
    val endDate: LocalDate = date,
    val endTime: LocalTime = LocalTime(10, 0),
    val allDay: Boolean = false,
    val recurrence: Recurrence? = null,
    val link: TaskLink? = null,
    val notes: String = "",
    val reminderMinutes: Int? = null,
    val colorIndex: Int? = null,
) {
    /** The stored start and (exclusive) end; all-day events at UTC midnights, see [CalendarEvent]. */
    fun times(timeZone: TimeZone): Pair<Instant, Instant> =
        if (allDay) {
            date.atStartOfDayIn(TimeZone.UTC) to maxOf(date, endDate).plus(1, DateTimeUnit.DAY).atStartOfDayIn(TimeZone.UTC)
        } else {
            LocalDateTime(date, startTime).toInstant(timeZone) to LocalDateTime(endDate, endTime).toInstant(timeZone)
        }

    /** A user-facing problem, or `null` if it can be saved. */
    fun problem(timeZone: TimeZone): String? {
        val (start, end) = times(timeZone)
        return when {
            title.isBlank() -> "Give the event a title"
            end < start || (!allDay && end == start) -> "The end must be after the start"
            date.daysUntil(endDate) > MAX_EVENT_DAYS -> "An event can last at most $MAX_EVENT_DAYS days"
            else -> recurrence?.validate()
        }
    }

    companion object {
        /** The form contents of a stored event. */
        fun from(event: CalendarEvent, timeZone: TimeZone): EventInput {
            val zone = if (event.allDay) TimeZone.UTC else timeZone
            val start = event.start.toLocalDateTime(zone)
            val end = event.end.toLocalDateTime(zone)
            return EventInput(
                title = event.title,
                date = start.date,
                startTime = start.time,
                endDate = if (event.allDay) event.lastDate(timeZone) else end.date,
                endTime = end.time,
                allDay = event.allDay,
                recurrence = event.recurrence,
                link = event.link,
                notes = event.notes,
                reminderMinutes = event.reminderMinutes,
                colorIndex = event.colorIndex,
            )
        }
    }
}

/** The user's calendar: planned events, optionally linked to a challenge or personal task. */
class CalendarRepository(
    private val store: LocalStore,
    private val clock: AppClock,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    /** Adds an event for [ownerId]; `null` if the input isn't valid or links a task that isn't theirs. */
    fun create(ownerId: String, input: EventInput): CalendarEvent? {
        val event = build(ownerId, input, id = newId()) ?: return null
        store.update { it.copy(calendarEvents = it.calendarEvents + event) }
        return event
    }

    /** Replaces an event of [ownerId] with [input]; `null` if it isn't theirs or the input isn't valid. */
    fun update(ownerId: String, eventId: String, input: EventInput): CalendarEvent? {
        val existing = eventOf(ownerId, eventId) ?: return null
        val event = build(ownerId, input, id = existing.id) ?: return null
        store.update { state -> state.copy(calendarEvents = state.calendarEvents.map { if (it.id == eventId) event else it }) }
        return event
    }

    /**
     * Moves an event of [ownerId] so that its repeat starting at [from] starts at [to] instead, keeping its
     * length. See [reschedule], which this is with the end moving along.
     */
    fun move(ownerId: String, eventId: String, from: LocalDateTime, to: LocalDateTime): CalendarEvent? {
        val existing = eventOf(ownerId, eventId) ?: return null
        val input = EventInput.from(existing, timeZone())
        val length = wallClockShift(LocalDateTime(input.date, input.startTime), LocalDateTime(input.endDate, input.endTime))
        return reschedule(ownerId, eventId, from, newStart = to, newEnd = to.plusWallClock(length))
    }

    /**
     * Gives an event of [ownerId] new times: its repeat starting at [from] then runs from [newStart] to
     * [newEnd] (local times), e.g. after dragging it or one of its edges. A repeating event changes as a
     * whole: every repeat shifts by the same days and minutes and gets the new length (and a weekday rule
     * moves to the new weekdays). All-day events keep whole days. `null` if it isn't theirs or the
     * changed event isn't valid, e.g. ends before it starts.
     */
    fun reschedule(ownerId: String, eventId: String, from: LocalDateTime, newStart: LocalDateTime, newEnd: LocalDateTime): CalendarEvent? {
        val existing = eventOf(ownerId, eventId) ?: return null
        val input = EventInput.from(existing, timeZone())
        val firstStart = LocalDateTime(input.date, input.startTime)
        val start = firstStart.plusWallClock(wallClockShift(from, newStart))
        val end = start.plusWallClock(wallClockShift(newStart, newEnd))
        val changed = input
            .spanning(start, end)
            .copy(recurrence = input.recurrence?.shiftedByDays(firstStart.date.daysUntil(start.date)))
        return update(ownerId, eventId, changed)
    }

    /** Gives an event of [ownerId] the colour [colorIndex] (`null` = the default); `null` if it isn't theirs. */
    fun setColor(ownerId: String, eventId: String, colorIndex: Int?): CalendarEvent? {
        val existing = eventOf(ownerId, eventId) ?: return null
        return update(ownerId, eventId, EventInput.from(existing, timeZone()).copy(colorIndex = colorIndex))
    }

    /**
     * Copies an event of [ownerId] to start at [start] (local time), with the same title, notes, length,
     * task, colour and reminder. The copy happens once, even if the original repeats.
     * `null` if it isn't theirs or the copy isn't valid.
     */
    fun duplicate(ownerId: String, eventId: String, start: LocalDateTime): CalendarEvent? {
        val existing = eventOf(ownerId, eventId) ?: return null
        val zone = timeZone()
        val copy = EventInput.from(existing, zone)
            .copy(recurrence = null)
            .startingAt(start, existing.end - existing.start, zone)
        return create(ownerId, copy)
    }

    /** Marks an event of [ownerId] deleted (all of its repeats). */
    fun delete(ownerId: String, eventId: String): Boolean {
        eventOf(ownerId, eventId) ?: return false
        val now = clock.nowMillis()
        store.update { state ->
            state.copy(calendarEvents = state.calendarEvents.map { if (it.id == eventId) it.copy(deleted = true, updatedAt = now) else it })
        }
        return true
    }

    /**
     * Plans a task of the user's (a challenge or personal task) into their day: an event titled after
     * the task, linked to it, on [date] from [startTime] for [duration]. `null` if the task isn't theirs.
     */
    fun scheduleTask(
        userId: String,
        participationId: String,
        taskTemplateId: String,
        date: LocalDate,
        startTime: LocalTime,
        duration: Duration = DEFAULT_TASK_DURATION,
    ): CalendarEvent? {
        val task = store.current.linkedTask(userId, TaskLink(participationId, taskTemplateId)) ?: return null
        val zone = timeZone()
        val start = LocalDateTime(date, startTime).toInstant(zone)
        val end = (start + duration.coerceAtLeast(1.minutes)).toLocalDateTime(zone)
        return create(
            userId,
            EventInput(
                title = task.title,
                date = date,
                startTime = startTime,
                endDate = end.date,
                endTime = end.time,
                link = TaskLink(participationId, taskTemplateId),
            ),
        )
    }

    private fun eventOf(ownerId: String, eventId: String): CalendarEvent? =
        store.current.calendarEvents.find { it.id == eventId && it.ownerId == ownerId && !it.deleted }

    private fun build(ownerId: String, input: EventInput, id: String): CalendarEvent? {
        val zone = timeZone()
        if (input.problem(zone) != null) return null
        if (store.current.account(ownerId) == null) return null
        if (input.link != null && store.current.linkedTask(ownerId, input.link) == null) return null
        val (start, end) = input.times(zone)
        return CalendarEvent(
            id = id,
            ownerId = ownerId,
            title = input.title.trim().take(MAX_EVENT_TITLE_LENGTH),
            notes = input.notes.take(MAX_EVENT_NOTES_LENGTH),
            start = start,
            end = end,
            allDay = input.allDay,
            recurrence = when (val rule = input.recurrence) {
                // Every n days counts from the event's own first day.
                is Recurrence.EveryNDays -> rule.copy(anchor = input.date)
                else -> rule
            },
            link = input.link,
            colorIndex = input.colorIndex,
            reminderMinutes = input.reminderMinutes?.coerceIn(0, MAX_EVENT_REMINDER_MINUTES),
            updatedAt = clock.nowMillis(),
        )
    }

    companion object {
        val DEFAULT_TASK_DURATION: Duration = 30.minutes
    }
}

/** The same event starting at [start]: a timed one lasting [length], an all-day one over as many days. */
private fun EventInput.startingAt(start: LocalDateTime, length: Duration, zone: TimeZone): EventInput {
    if (allDay) return copy(date = start.date, endDate = endDate.plus(date.daysUntil(start.date), DateTimeUnit.DAY))
    val end = (start.toInstant(zone) + length).toLocalDateTime(zone)
    return copy(date = start.date, startTime = start.time, endDate = end.date, endTime = end.time)
}

/** The same event from [start] to [end]; an all-day one covers the days from [start]'s to [end]'s. */
private fun EventInput.spanning(start: LocalDateTime, end: LocalDateTime): EventInput =
    if (allDay) {
        copy(date = start.date, endDate = end.date)
    } else {
        copy(date = start.date, startTime = start.time, endDate = end.date, endTime = end.time)
    }

/** How far the wall clock moves from [from] to [to], ignoring daylight-saving changes. */
private fun wallClockShift(from: LocalDateTime, to: LocalDateTime): Duration = to.toInstant(TimeZone.UTC) - from.toInstant(TimeZone.UTC)

private fun LocalDateTime.plusWallClock(shift: Duration): LocalDateTime = (toInstant(TimeZone.UTC) + shift).toLocalDateTime(TimeZone.UTC)

/** The rule for a series moved by [days]: weekdays move along; the other rules follow the start by themselves. */
private fun Recurrence.shiftedByDays(days: Int): Recurrence = when (this) {
    is Recurrence.Weekdays -> Recurrence.Weekdays(this.days.map { it.plusDays(days) }.toSet())
    else -> this
}

private fun DayOfWeek.plusDays(days: Int): DayOfWeek = DayOfWeek(((isoDayNumber - 1 + days) % 7 + 7) % 7 + 1)

/** [userId]'s non-deleted calendar events. */
fun LocalState.calendarEventsOf(userId: String): List<CalendarEvent> =
    calendarEvents.filter { it.ownerId == userId && !it.deleted }

/** The task [link] points at, if it is one of [userId]'s (their participation, a task of that challenge). */
fun LocalState.linkedTask(userId: String, link: TaskLink): TaskTemplate? {
    val participation = participations.find { it.id == link.participationId && it.userId == userId } ?: return null
    return tasks.find { it.id == link.taskTemplateId && it.challengeId == participation.challengeId && !it.deleted }
}
