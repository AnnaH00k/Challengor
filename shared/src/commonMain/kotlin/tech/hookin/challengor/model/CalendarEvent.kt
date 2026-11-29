package tech.hookin.challengor.model

import kotlinx.serialization.Serializable
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** The challenge or personal task a calendar event was planned for. */
@Serializable
data class TaskLink(
    val participationId: String,
    val taskTemplateId: String,
)

/**
 * Something planned in the user's calendar, like in any calendar app: a timed block or an all-day entry,
 * optionally repeating and optionally linked to a task, so a challenge task gets a slot in the day.
 *
 * Times: a timed event runs from [start] to [end] (exclusive) and repeats at the same local wall-clock
 * time. An all-day event is stored at UTC midnights, from its first day to the day after its last, so
 * it stays on the same dates whatever the device's time zone.
 *
 * @property recurrence `null` = happens once. [Recurrence.Daily], [Recurrence.Weekdays] and
 *   [Recurrence.EveryNDays] repeat as for tasks; the times-per-period rules aren't offered for events
 *   and are read as weekly on the start's weekday / monthly on the start's day.
 * @property colorIndex Index into the calendar's palette; `null` = the default colour.
 * @property reminderMinutes Remind this many minutes before the start; `null` = no reminder.
 */
@OptIn(ExperimentalTime::class)
@Serializable
data class CalendarEvent(
    val id: String,
    val ownerId: String,
    val title: String,
    val notes: String = "",
    val start: Instant,
    val end: Instant,
    val allDay: Boolean = false,
    val recurrence: Recurrence? = null,
    val link: TaskLink? = null,
    val colorIndex: Int? = null,
    val reminderMinutes: Int? = null,
    val updatedAt: Long,
    val deleted: Boolean = false,
)

const val MAX_EVENT_TITLE_LENGTH = 120
const val MAX_EVENT_NOTES_LENGTH = 4000

/** A reminder can be set up to a week ahead. */
const val MAX_EVENT_REMINDER_MINUTES = 7 * 24 * 60
