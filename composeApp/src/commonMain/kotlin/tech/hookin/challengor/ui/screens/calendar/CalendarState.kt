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
import tech.hookin.challengor.data.personalChallengeOf
import tech.hookin.challengor.data.personalTasksOf
import tech.hookin.challengor.data.tasksOf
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

enum class CalendarMode(val label: String) {
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month"),
}

/**
 * A challenge or personal task due on one day, as on Today, shown in the calendar's all-day strip.
 * [editable] follows Today's rule: only today and earlier days of the participant's window.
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
    val personal: Boolean get() = challenge.personal

    /** Ticking it off from the calendar; timed tasks are done by logging time, so they open the timer instead. */
    val checkable: Boolean get() = editable && !dayTask.task.timed
}

/** A task the user may link an event to, for the event sheet's picker. */
data class LinkableTask(
    val link: TaskLink,
    val title: String,
    /** The challenge's title, or "Everyday" for personal tasks. */
    val group: String,
    val timed: Boolean,
    /** Minutes a day of a timed task, a sensible event length. */
    val targetMinutes: Int?,
)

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
) {
    fun occurrencesOn(date: LocalDate): List<EventOccurrence> = occurrences.filter { it.covers(date) }

    fun tasksOn(date: LocalDate): List<CalendarTask> = tasksByDate[date].orEmpty()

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
 * The challenge and personal tasks due for [userId] on [date], the same ones Today lists for that
 * day (see `todayUiState`): every challenge taken part in whose window contains [date], then the
 * everyday tasks. Built from [dayTasksOf], without Today's slower progress and streak.
 */
fun LocalState.calendarTasksOn(userId: String, date: LocalDate, today: LocalDate): List<CalendarTask> {
    val all = participations.filter { it.userId == userId && !it.left && challenge(it.challengeId) != null }
    val personalId = personalChallengeOf(userId)?.id
    val (personal, mine) = all.partition { challenge(it.challengeId)?.personal == true }
    val personalParticipation = personal.filter { it.challengeId == personalId }.maxByOrNull { it.joinedAt }
    return (mine + listOfNotNull(personalParticipation)).flatMap { participation ->
        val challenge = challenge(participation.challengeId) ?: return@flatMap emptyList()
        val editable = canEditDay(participation, date, today)
        dayTasksOf(participation, challenge, date, today).map { CalendarTask(participation, challenge, it, date, editable) }
    }
}

/** The tasks [userId] can plan into the calendar: those of the challenges they take part in and their everyday tasks. */
fun LocalState.linkableTasksOf(userId: String, today: LocalDate): List<LinkableTask> {
    val mine = participations
        .filter { it.userId == userId && !it.left && challenge(it.challengeId) != null && today <= it.endDate }
        .groupBy { it.challengeId }
        .map { (_, entries) -> entries.maxBy { it.joinedAt } }
    return mine.flatMap { participation ->
        val challenge = challenge(participation.challengeId)!!
        val tasks = if (challenge.personal) personalTasksOf(userId, today) else tasksOf(challenge.id).sortedWith(
            compareBy({ it.dayIndex ?: -1 }, { it.position }),
        )
        tasks.map { task ->
            LinkableTask(
                link = TaskLink(participation.id, task.id),
                title = task.title,
                group = if (challenge.personal) "Everyday" else challenge.title,
                timed = task.timed,
                targetMinutes = task.target?.takeIf { task.timed },
            )
        }
    }.sortedBy { if (it.group == "Everyday") 0 else 1 }
}

/** Builds the Calendar tab's state for [userId]. */
fun LocalState.calendarUiState(
    userId: String,
    today: LocalDate,
    mode: CalendarMode,
    anchor: LocalDate,
    timeZone: TimeZone,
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
    )
}
