package tech.hookin.challengor.notifications

import tech.hookin.challengor.data.hasChecklist
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.calendarEventsOf
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.EventOccurrence
import tech.hookin.challengor.domain.occurrencesIn
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.MAX_EVENT_REMINDER_MINUTES
import tech.hookin.challengor.domain.window
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.ui.screens.today.DayTask
import tech.hookin.challengor.ui.screens.today.dayTasksOf
import kotlin.time.ExperimentalTime
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

enum class NotificationKind {
    /** The good-morning overview of all challenges. */
    MORNING,

    /** A reminder the participant set for one challenge. */
    REMINDER,

    /** Counts down to midnight while tasks are open; stays until midnight or until all is done. */
    COUNTDOWN,

    /** The reminder of a calendar event, see [CalendarEvent.reminderMinutes]. */
    EVENT,
}

/**
 * One moment a notification may be shown. Its content is built when it's due ([NotificationPlanner.build]),
 * so it never lists a task that was done in the meantime.
 */
@Serializable
data class NotificationSlot(
    val kind: NotificationKind,
    val date: LocalDate,
    /** Local time of day in minutes after midnight. */
    val minuteOfDay: Int,
    /** Only for [NotificationKind.REMINDER]. */
    val participationId: String? = null,
    /** Only for [NotificationKind.EVENT]: the event and the day of the occurrence it reminds of. */
    val eventId: String? = null,
    val eventDate: LocalDate? = null,
) {
    /** Stable across plans, so re-planning replaces instead of duplicating. */
    val id: String
        get() = listOfNotNull(kind.name.lowercase(), date.toString(), minuteOfDay.toString(), participationId, eventId, eventDate?.toString())
            .joinToString(":")
}

/** Something the user can do right from a notification. */
@Serializable
sealed interface NotificationAction {
    val label: String

    /** Ticks a checkbox task, or logs the full amount due for a measurable one. */
    @Serializable
    @SerialName("done")
    data class MarkTaskDone(
        val participationId: String,
        val taskId: String,
        val date: LocalDate,
        override val label: String,
    ) : NotificationAction

    /** Starts the task's timer, or stops it if it is the one running. */
    @Serializable
    @SerialName("timer")
    data class ToggleTimer(
        val participationId: String,
        val taskId: String,
        val date: LocalDate,
        override val label: String,
    ) : NotificationAction
}

/**
 * One open task of a notification, for surfaces that show tasks one by one (the iOS Live Activity).
 *
 * @property key Stable per task and day, to keep showing the same task across updates.
 * @property progress E.g. "12/30 min" for measurable and timed tasks, `null` for checkboxes.
 * @property done Ticks the task off; `null` for timed tasks, which are done by logging time.
 * @property timer Starts or stops the task's timer; only for timed tasks.
 * @property runningSince When the task's timer was started, if it is running.
 * @property notesEnabled The challenge's creator allows a diary note per day.
 * @property photosEnabled The challenge's creator allows progress photos.
 */
data class OpenTask(
    val key: String,
    val participationId: String,
    val title: String,
    val challenge: String,
    val progress: String?,
    val done: NotificationAction?,
    val timer: NotificationAction?,
    val runningSince: Long?,
    val notesEnabled: Boolean = true,
    val photosEnabled: Boolean = true,
)

/** A notification ready to show. Tapping it always opens Today. */
data class PlannedNotification(
    val slot: NotificationSlot,
    val fireAtMillis: Long,
    val title: String,
    val text: String,
    /** One line per open task, for the expanded view. */
    val lines: List<String>,
    /** At most [NotificationPlanner.MAX_ACTIONS]; Android shows no more than three buttons. */
    val actions: List<NotificationAction>,
    /** For [NotificationKind.COUNTDOWN]: the midnight it counts down to. */
    val countdownToMillis: Long? = null,
    /**
     * Every open task, for surfaces that can show more than [actions] (the iOS Live Activity).
     * [OpenTask.action] is `null` for timed tasks, which need the app.
     */
    val openTasks: List<OpenTask> = emptyList(),
) {
    val id: String get() = slot.id
}

/**
 * Works out which notifications are due in the coming days, from the stored state alone.
 * Pure and platform-independent; the platform schedulers only show what this returns.
 */
@OptIn(ExperimentalTime::class)
object NotificationPlanner {
    const val MAX_ACTIONS = 3
    private const val MAX_LINES = 6

    /**
     * Everything to show from [nowMillis] on, for [days] days starting today, for the current user.
     * A countdown whose start has passed but whose day hasn't ended is included with [PlannedNotification.fireAtMillis]
     * in the past: it should be shown right away.
     */
    fun plan(
        state: LocalState,
        settings: NotificationSettings,
        nowMillis: Long,
        timeZone: TimeZone,
        days: Int,
    ): List<PlannedNotification> {
        if (state.currentUserId == null) return emptyList()
        val today = Instant.fromEpochMilliseconds(nowMillis).toLocalDateTime(timeZone).date
        // Several slots share a day; work out each day's open tasks once.
        val openByDate = mutableMapOf<LocalDate, List<OpenTasks>>()
        val events = eventSlots(state, today, days, timeZone)
            .filter { fireAtMillis(it, timeZone) > nowMillis }
            .mapNotNull { buildEvent(it, state, timeZone) }
        return (0 until days).flatMap { offset ->
            slotsOn(state, settings, today.plus(offset, DateTimeUnit.DAY))
        }.mapNotNull { slot ->
            val fireAt = fireAtMillis(slot, timeZone)
            val due = fireAt > nowMillis ||
                (slot.kind == NotificationKind.COUNTDOWN && nowMillis < endOfDayMillis(slot.date, timeZone))
            if (!due) return@mapNotNull null
            val open = openByDate.getOrPut(slot.date) { state.openTasksOn(slot.date, today) }
            build(slot, open, timeZone)
        }.let { it + events }.sortedBy { it.fireAtMillis }
    }

    /** Reminders of the current user's calendar events that fire on one of the [days] days from [today]. */
    fun eventSlots(state: LocalState, today: LocalDate, days: Int, timeZone: TimeZone): List<NotificationSlot> {
        val me = state.currentUserId ?: return emptyList()
        if (days <= 0) return emptyList()
        val last = today.plus(days - 1, DateTimeUnit.DAY)
        val events = state.calendarEventsOf(me).filter { it.reminderMinutes != null }
        if (events.isEmpty()) return emptyList()
        // A reminder can be up to a week ahead of its event.
        val window = DateWindow(today, last.plus(MAX_EVENT_REMINDER_MINUTES / (24 * 60) + 1, DateTimeUnit.DAY))
        return occurrencesIn(events, window, timeZone).mapNotNull { occurrence ->
            val reminder = occurrence.event.reminderMinutes ?: return@mapNotNull null
            val fire = eventStart(occurrence, timeZone) - reminder.minutes
            val local = fire.toLocalDateTime(timeZone)
            if (local.date < today || local.date > last) return@mapNotNull null
            NotificationSlot(
                kind = NotificationKind.EVENT,
                date = local.date,
                minuteOfDay = local.hour * 60 + local.minute,
                eventId = occurrence.event.id,
                eventDate = occurrence.firstDay,
            )
        }
    }

    /** When an occurrence starts for reminders: all-day ones at the local midnight of their first day. */
    private fun eventStart(occurrence: EventOccurrence, timeZone: TimeZone): Instant =
        if (occurrence.allDay) occurrence.firstDay.atStartOfDayIn(timeZone) else occurrence.start

    /** The reminder for an event slot, or `null` if the event (or that occurrence) is gone. */
    private fun buildEvent(slot: NotificationSlot, state: LocalState, timeZone: TimeZone): PlannedNotification? {
        val event = state.calendarEvents.find { it.id == slot.eventId && !it.deleted } ?: return null
        val date = slot.eventDate ?: return null
        val occurrence = occurrencesIn(listOf(event), DateWindow(date, date), timeZone).find { it.firstDay == date } ?: return null
        val text = if (event.allDay) {
            "All day"
        } else {
            val start = occurrence.start.toLocalDateTime(timeZone)
            val end = occurrence.end.toLocalDateTime(timeZone)
            fun two(n: Int) = n.toString().padStart(2, '0')
            "${two(start.hour)}:${two(start.minute)} – ${two(end.hour)}:${two(end.minute)}"
        }
        val day = when (date) {
            slot.date -> "Today"
            slot.date.plus(1, DateTimeUnit.DAY) -> "Tomorrow"
            else -> date.toString()
        }
        return PlannedNotification(
            slot = slot,
            fireAtMillis = fireAtMillis(slot, timeZone),
            title = event.title,
            text = "$day · $text",
            lines = listOfNotNull(event.notes.takeIf { it.isNotBlank() }?.take(200)),
            actions = emptyList(),
        )
    }

    /** All moments of [date] the settings ask for, whether or not there is anything to say then. */
    fun slotsOn(state: LocalState, settings: NotificationSettings, date: LocalDate): List<NotificationSlot> = buildList {
        if (settings.morningEnabled) add(NotificationSlot(NotificationKind.MORNING, date, settings.morningMinute))
        for (participation in state.myParticipations()) {
            val reminders = participation.reminders
            if (!reminders.enabled || date.dayOfWeek.isoDayNumber !in reminders.weekdays || date !in participation.window) continue
            reminders.minutesOfDay.forEach { add(NotificationSlot(NotificationKind.REMINDER, date, it, participation.id)) }
        }
        if (settings.countdownEnabled) {
            add(NotificationSlot(NotificationKind.COUNTDOWN, date, settings.countdownMinute))
        }
    }

    /** The notification for [slot] as of now, or `null` if there is nothing open to remind of. */
    fun build(slot: NotificationSlot, state: LocalState, today: LocalDate, timeZone: TimeZone): PlannedNotification? =
        if (slot.kind == NotificationKind.EVENT) buildEvent(slot, state, timeZone) else build(slot, state.openTasksOn(slot.date, today), timeZone)

    /** One challenge's tasks of a day that aren't complete yet. */
    private class OpenTasks(val participation: Participation, val challenge: Challenge, val tasks: List<DayTask>)

    private fun LocalState.openTasksOn(date: LocalDate, today: LocalDate): List<OpenTasks> =
        myParticipations()
            .filter { date in it.window }
            .mapNotNull { participation ->
                val challenge = challenge(participation.challengeId) ?: return@mapNotNull null
                val open = dayTasksOf(participation, challenge, date, today).filterNot { it.isComplete }
                if (open.isEmpty()) null else OpenTasks(participation, challenge, open)
            }

    private fun build(slot: NotificationSlot, openOfDay: List<OpenTasks>, timeZone: TimeZone): PlannedNotification? {
        if (slot.kind == NotificationKind.EVENT) return null
        val groups = when (slot.kind) {
            NotificationKind.REMINDER -> openOfDay.filter { it.participation.id == slot.participationId }
            else -> openOfDay
        }
        val open = groups.flatMap { group -> group.tasks.map { group to it } }
        if (open.isEmpty()) return null

        val count = open.size
        val tasksWord = if (count == 1) "task" else "tasks"
        val (title, text) = when (slot.kind) {
            NotificationKind.MORNING -> "Good morning!" to "$count $tasksWord for today."
            NotificationKind.REMINDER -> groups.first().challenge.title to "$count $tasksWord still open today."
            NotificationKind.COUNTDOWN -> "The day ends soon" to "$count $tasksWord left before midnight."
            NotificationKind.EVENT -> return null
        }
        val showChallenge = groups.size > 1
        val lines = open.take(MAX_LINES).map { (group, task) -> task.line(group.challenge, showChallenge) }
            .let { if (count > MAX_LINES) it + "… and ${count - MAX_LINES} more" else it }
        val openTasks = open.map { (group, task) ->
            val pid = group.participation.id
            OpenTask(
                key = "$pid:${task.task.id}",
                participationId = pid,
                title = task.task.title,
                challenge = group.challenge.title,
                progress = task.progressText(),
                // A timed task is done by logging time; everything else can be ticked off from the notification.
                done = if (task.task.timed) {
                    null
                } else {
                    NotificationAction.MarkTaskDone(pid, task.task.id, slot.date, "Done: ${task.task.title}".take(30))
                },
                timer = if (task.task.timed) NotificationAction.ToggleTimer(pid, task.task.id, slot.date, "Timer") else null,
                runningSince = task.runningSince,
                notesEnabled = group.challenge.notesEnabled,
                photosEnabled = group.challenge.photosEnabled,
            )
        }
        val actions = openTasks.mapNotNull { it.done }.take(MAX_ACTIONS)
        return PlannedNotification(
            slot = slot,
            fireAtMillis = fireAtMillis(slot, timeZone),
            title = title,
            text = text,
            lines = lines,
            actions = actions,
            countdownToMillis = if (slot.kind == NotificationKind.COUNTDOWN) endOfDayMillis(slot.date, timeZone) else null,
            openTasks = openTasks,
        )
    }

    fun fireAtMillis(slot: NotificationSlot, timeZone: TimeZone): Long =
        LocalDateTime(slot.date, LocalTime(slot.minuteOfDay / 60, slot.minuteOfDay % 60))
            .toInstant(timeZone)
            .toEpochMilliseconds()

    fun endOfDayMillis(date: LocalDate, timeZone: TimeZone): Long =
        date.plus(1, DateTimeUnit.DAY).atStartOfDayIn(timeZone).toEpochMilliseconds()

    private fun LocalState.myParticipations(): List<Participation> {
        val me = currentUserId ?: return emptyList()
        return participations.filter { it.userId == me && !it.left && challenge(it.challengeId) != null && hasChecklist(it) }
    }

    private fun DayTask.line(challenge: Challenge, showChallenge: Boolean): String {
        val amount = progressText()?.let { " ($it)" } ?: ""
        val prefix = if (showChallenge) "${challenge.title}: " else ""
        return "$prefix${task.title}$amount"
    }

    /** "12/30 min", "3/10 pages"; `null` for checkbox tasks. */
    private fun DayTask.progressText(): String? =
        if (task.isMeasurable) "${amount ?: 0}/$dueAmount${task.unit?.let { " $it" } ?: if (task.timed) " min" else ""}" else null
}
