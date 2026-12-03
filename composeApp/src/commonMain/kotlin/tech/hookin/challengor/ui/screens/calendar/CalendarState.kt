@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.ui.screens.calendar

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.calendarEventsOf
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.challengeColorsOf
import tech.hookin.challengor.data.tasksOf
import tech.hookin.challengor.data.canDeleteTimeEntry
import tech.hookin.challengor.data.canEditTimeEntry
import tech.hookin.challengor.data.runningTimerOf
import tech.hookin.challengor.data.timeEntriesOfUser
import tech.hookin.challengor.domain.Coverage
import tech.hookin.challengor.domain.TimeSpan
import tech.hookin.challengor.domain.coverage
import tech.hookin.challengor.domain.dayBounds
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.ui.screens.stats.NO_CHALLENGE_TITLE
import tech.hookin.challengor.ui.screens.stats.RUNNING_ENTRY_ID
import tech.hookin.challengor.ui.screens.today.tracker.TrackerLookup
import tech.hookin.challengor.ui.screens.today.tracker.TrackerTask
import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.EventOccurrence
import tech.hookin.challengor.domain.canEditDay
import tech.hookin.challengor.domain.occurrencesIn
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.ui.screens.today.DayTask
import tech.hookin.challengor.ui.screens.today.dayTasksOf
import tech.hookin.challengor.ui.utils.monthName
import tech.hookin.challengor.ui.utils.monthShort
import kotlin.time.ExperimentalTime

enum class CalendarMode(val label: String) {
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month"),
}

/**
 * A challenge task due on one day, as on Today. The calendar counts them per day and lists them in the
 * day's task sheet. [editable] follows Today's rule: only today and earlier days of the participant's window.
 */
data class CalendarTask(
    val participation: Participation,
    val challenge: Challenge,
    val dayTask: DayTask,
    val date: LocalDate,
    val editable: Boolean,
) {
    val link: TaskLink get() = TaskLink(participation.id, dayTask.task.id)
    val title: String get() = dayTask.task.title
    val isComplete: Boolean get() = dayTask.isComplete

    /** Ticking it off from the calendar; timed tasks are done by logging time, so they open the timer instead. */
    val checkable: Boolean get() = editable && !dayTask.task.timed
}

/**
 * Time the user tracked, with the tracker or a task's timer, as a block in the calendar. [running] is the
 * timer still going: its [entry] is a stand-in that ends when the state was built; the grid lets it grow.
 */
data class TrackedBlock(
    val entry: TimeEntry,
    /** The task it counts for, `null` for time without a challenge. */
    val task: TrackerTask?,
    val running: Boolean,
    /** It can still be changed (its day isn't locked). */
    val editable: Boolean,
    /** It can be deleted, also when its day is locked. */
    val deletable: Boolean = editable,
) {
    /** The task, or what was typed for time without a challenge. */
    val title: String get() = task?.title ?: entry.description.ifBlank { NO_CHALLENGE_TITLE }

    /** The challenge's title, `null` for time without a challenge. */
    val challengeTitle: String? get() = task?.challengeTitle

    /** Index into the challenge palette; `null` for time without a challenge. */
    val colorIndex: Int? get() = task?.colorIndex

    val startMillis: Long get() = entry.startedAt

    /** When it ended, or for the running timer [nowMillis]. */
    fun endMillis(nowMillis: Long): Long =
        if (running) maxOf(nowMillis, entry.startedAt) else entry.startedAt + entry.durationMillis
}

/** A task the user may link an event to, for the event sheet's picker. */
data class LinkableTask(
    val link: TaskLink,
    val title: String,
    /** The challenge's title. */
    val group: String,
    val timed: Boolean,
    /** Minutes a day of a timed task, a sensible event length. */
    val targetMinutes: Int?,
)

/** [done] of [total] tasks due on a day; the calendar shows it as one badge instead of a row per task. */
data class TaskCount(val done: Int, val total: Int) {
    val isEmpty: Boolean get() = total == 0
    val allDone: Boolean get() = total > 0 && done == total

    /** "2/5", the badge's text. */
    val label: String get() = "$done/$total"
}

data class CalendarUiState(
    val today: LocalDate,
    val mode: CalendarMode,
    /** The selected day; the week or month shown contains it. */
    val anchor: LocalDate,
    val timeZone: TimeZone,
    /** The days shown: 1, 7 (Monday first) or 42 (a 6-week month grid). */
    val days: List<LocalDate>,
    val occurrences: List<EventOccurrence> = emptyList(),
    val tasksByDate: Map<LocalDate, List<CalendarTask>> = emptyMap(),
    val linkable: List<LinkableTask> = emptyList(),
    /** The user's events by id, for opening one. */
    val events: Map<String, CalendarEvent> = emptyMap(),
    /** Time tracked within the shown days whose time of day is known, oldest first. */
    val tracked: List<TrackedBlock> = emptyList(),
    /** All time tracked per day, also what was only typed in as minutes, as in the statistics. */
    val trackedMillisByDate: Map<LocalDate, Long> = emptyMap(),
    /** The user's colour of each challenge they take part in, by participation id (see `challengeColor`). */
    val challengeColors: Map<String, Int> = emptyMap(),
) {
    /** The colour of the challenge an event's task belongs to, for an event without its own colour. */
    fun colorOfLink(link: TaskLink?): Int? = link?.let { challengeColors[it.participationId] }

    /** Tracked time that overlaps [date]; an entry past midnight shows on both days. */
    fun trackedOn(date: LocalDate): List<TrackedBlock> {
        val (start, end) = dayBounds(date, timeZone)
        return tracked.filter { overlaps(it, start.toEpochMilliseconds(), end.toEpochMilliseconds()) }
    }

    /** Time tracked for [date], counted like in the statistics: by the day an entry belongs to. */
    fun trackedMillisOn(date: LocalDate): Long = trackedMillisByDate[date] ?: 0L

    fun occurrencesOn(date: LocalDate): List<EventOccurrence> = occurrences.filter { it.covers(date) }

    /**
     * How much of a timed event linked to a task the time tracked for that task covered, the running
     * timer up to [nowMillis]; `null` for all-day events and events without a task.
     */
    fun coverageOf(occurrence: EventOccurrence, nowMillis: Long): Coverage? {
        val link = occurrence.event.link?.takeUnless { occurrence.allDay } ?: return null
        val spans = tracked
            .filter { it.entry.participationId == link.participationId && it.entry.taskTemplateId == link.taskTemplateId }
            .map { TimeSpan(it.startMillis, it.endMillis(nowMillis)) }
        return coverage(occurrence.start.toEpochMilliseconds(), occurrence.end.toEpochMilliseconds(), spans)
    }

    fun tasksOn(date: LocalDate): List<CalendarTask> = tasksByDate[date].orEmpty()

    /** How many of [date]'s tasks are done, for the day's count badge. */
    fun taskCountOn(date: LocalDate): TaskCount = tasksOn(date).let { tasks -> TaskCount(tasks.count { it.isComplete }, tasks.size) }

    /** "November 2026", or "Nov – Dec 2026" for a week across two months. */
    val title: String
        get() = when (mode) {
            CalendarMode.MONTH -> monthTitle(anchor)
            CalendarMode.DAY -> monthTitle(anchor)
            CalendarMode.WEEK -> {
                val first = days.first()
                val last = days.last()
                if (first.month == last.month) monthTitle(first) else rangeTitle(first, last)
            }
        }
}

private fun monthTitle(date: LocalDate) = "${monthName(date.month.ordinal + 1)} ${date.year}"

private fun rangeTitle(first: LocalDate, last: LocalDate): String {
    val a = monthShort(first.month.ordinal + 1)
    val b = monthShort(last.month.ordinal + 1)
    return if (first.year == last.year) "$a – $b ${last.year}" else "$a ${first.year} – $b ${last.year}"
}

/** The Monday on or before [date]. */
fun weekStart(date: LocalDate): LocalDate = date.minus(date.dayOfWeek.isoDayNumber - DayOfWeek.MONDAY.isoDayNumber, DateTimeUnit.DAY)

/** The days a [mode] shows around [anchor]. */
fun visibleDays(mode: CalendarMode, anchor: LocalDate): List<LocalDate> = when (mode) {
    CalendarMode.DAY -> listOf(anchor)
    CalendarMode.WEEK -> DateWindow(weekStart(anchor), weekStart(anchor).plus(6, DateTimeUnit.DAY)).dates()
    CalendarMode.MONTH -> {
        val first = weekStart(LocalDate(anchor.year, anchor.month, 1))
        DateWindow(first, first.plus(41, DateTimeUnit.DAY)).dates()
    }
}

/** The anchor one page further ([steps] > 0) or back. */
fun shiftAnchor(mode: CalendarMode, anchor: LocalDate, steps: Int): LocalDate = when (mode) {
    CalendarMode.DAY -> anchor.plus(steps, DateTimeUnit.DAY)
    CalendarMode.WEEK -> anchor.plus(steps * 7, DateTimeUnit.DAY)
    CalendarMode.MONTH -> LocalDate(anchor.year, anchor.month, 1).plus(steps, DateTimeUnit.MONTH)
}

/**
 * The challenge tasks due for [userId] on [date], the same ones Today lists for that day (see
 * `todayUiState`): every challenge taken part in whose window contains [date]. Built from
 * [dayTasksOf], without Today's slower progress and streak.
 */
fun LocalState.calendarTasksOn(userId: String, date: LocalDate, today: LocalDate): List<CalendarTask> =
    participations
        .filter { it.userId == userId && !it.left }
        .flatMap { participation ->
            val challenge = challenge(participation.challengeId)?.takeUnless { it.personal || it.trackingOnly } ?: return@flatMap emptyList()
            val editable = canEditDay(participation, date, today)
            dayTasksOf(participation, challenge, date, today).map { CalendarTask(participation, challenge, it, date, editable) }
        }

/** The tasks [userId] can plan into the calendar: those of the challenges they take part in, grouped by challenge. */
fun LocalState.linkableTasksOf(userId: String, today: LocalDate): List<LinkableTask> {
    val mine = participations
        .filter { it.userId == userId && !it.left && !it.trackerHidden && today <= it.endDate && challenge(it.challengeId)?.personal == false }
        .groupBy { it.challengeId }
        .map { (_, entries) -> entries.maxBy { it.joinedAt } }
    return mine.flatMap { participation ->
        val challenge = challenge(participation.challengeId) ?: return@flatMap emptyList()
        tasksOf(challenge.id).filter { it.id !in participation.hiddenTaskIds }
            .sortedWith(compareBy({ it.dayIndex ?: -1 }, { it.position })).map { task ->
            LinkableTask(
                link = TaskLink(participation.id, task.id),
                title = task.title,
                group = challenge.title,
                timed = task.timed,
                targetMinutes = task.target?.takeIf { task.timed },
            )
        }
    }
}

private fun overlaps(block: TrackedBlock, fromMillis: Long, toMillis: Long): Boolean {
    val end = block.entry.startedAt + block.entry.durationMillis
    // A block of no length still shows where it started.
    return block.startMillis < toMillis && (end > fromMillis || (end == block.startMillis && block.startMillis >= fromMillis))
}

/**
 * The time [userId] tracked between [from] and [to] (both days included in [timeZone]): their time
 * entries and the running timer, each with the task it counts for and its colour, oldest first.
 * Minutes that were only typed in have no time of day, so they get no block (see [TimeEntry.hasTimeOfDay]).
 */
fun LocalState.trackedBlocksOf(
    userId: String,
    from: LocalDate,
    to: LocalDate,
    timeZone: TimeZone,
    today: LocalDate,
    nowMillis: Long,
): List<TrackedBlock> {
    val lookup = TrackerLookup(this, userId)
    fun taskOf(participationId: String?, taskId: String?): TrackerTask? =
        if (participationId != null && taskId != null) lookup.taskOf(participationId, taskId) else null

    val entries = timeEntriesOfUser(userId).filter { it.hasTimeOfDay }.map { entry ->
        TrackedBlock(entry, taskOf(entry.participationId, entry.taskTemplateId), running = false, editable = canEditTimeEntry(entry, userId, today, nowMillis), deletable = canDeleteTimeEntry(entry, userId, nowMillis))
    }
    val running = runningTimerOf(userId)?.let { timer ->
        val entry = TimeEntry(
            id = RUNNING_ENTRY_ID,
            participationId = timer.participationId,
            taskTemplateId = timer.taskTemplateId,
            date = timer.date,
            startedAt = timer.startedAt,
            durationMillis = (nowMillis - timer.startedAt).coerceAtLeast(0),
            updatedAt = nowMillis,
            userId = timer.userId,
            description = timer.description,
        )
        TrackedBlock(entry, taskOf(timer.participationId, timer.taskTemplateId), running = true, editable = false)
    }
    val fromMillis = dayBounds(from, timeZone).first.toEpochMilliseconds()
    val toMillis = dayBounds(to, timeZone).second.toEpochMilliseconds()
    return (entries + listOfNotNull(running))
        .filter { overlaps(it, fromMillis, toMillis) }
        .sortedBy { it.startMillis }
}

/** All time [userId] tracked per day of [window], counted by the day an entry belongs to, incl. the running timer. */
fun LocalState.trackedMillisByDate(userId: String, window: DateWindow, nowMillis: Long): Map<LocalDate, Long> {
    val running = runningTimerOf(userId)?.let { it.date to (nowMillis - it.startedAt).coerceAtLeast(0) }
    return (timeEntriesOfUser(userId).map { it.date to it.durationMillis } + listOfNotNull(running))
        .filter { (date, _) -> date in window }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, list) -> list.sum() }
}

/** Builds the Calendar tab's state for [userId]. */
fun LocalState.calendarUiState(
    userId: String,
    today: LocalDate,
    mode: CalendarMode,
    anchor: LocalDate,
    timeZone: TimeZone,
    nowMillis: Long,
): CalendarUiState {
    val days = visibleDays(mode, anchor)
    val events = calendarEventsOf(userId)
    return CalendarUiState(
        today = today,
        mode = mode,
        anchor = anchor,
        timeZone = timeZone,
        days = days,
        occurrences = occurrencesIn(events, DateWindow(days.first(), days.last()), timeZone),
        tasksByDate = days.associateWith { calendarTasksOn(userId, it, today) },
        linkable = linkableTasksOf(userId, today),
        events = events.associateBy { it.id },
        tracked = trackedBlocksOf(userId, days.first(), days.last(), timeZone, today, nowMillis),
        trackedMillisByDate = trackedMillisByDate(userId, DateWindow(days.first(), days.last()), nowMillis),
        challengeColors = participationColorsOf(userId),
    )
}

/** [userId]'s colour of each challenge, by the id of every participation in it (also left or ended ones). */
private fun LocalState.participationColorsOf(userId: String): Map<String, Int> {
    val colors = challengeColorsOf(userId)
    return participations
        .filter { it.userId == userId }
        .mapNotNull { participation -> colors[participation.challengeId]?.let { participation.id to it } }
        .toMap()
}
