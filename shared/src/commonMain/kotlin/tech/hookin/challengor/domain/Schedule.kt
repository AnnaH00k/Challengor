package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Timing

const val MAX_CHALLENGE_DAYS = 366

/** End date of participations in an open-ended ([Timing.Ongoing]) challenge. Use [trackedWindow] to iterate days. */
val ONGOING_END: LocalDate = LocalDate(9999, 12, 31)

/** A range of calendar days, both ends inclusive. */
data class DateWindow(val start: LocalDate, val end: LocalDate) {
    init {
        require(end >= start) { "end ($end) is before start ($start)" }
    }

    val dayCount: Int get() = start.daysUntil(end) + 1

    operator fun contains(date: LocalDate): Boolean = date in start..end

    fun dates(): List<LocalDate> = List(dayCount) { start.plus(it, DateTimeUnit.DAY) }
}

val Participation.window: DateWindow get() = DateWindow(startDate, endDate)

/** Returns an error message, or `null` if the timing is valid. */
fun Timing.validate(): String? = when (this) {
    is Timing.Relative ->
        if (durationDays !in 1..MAX_CHALLENGE_DAYS) "A challenge must last between 1 and $MAX_CHALLENGE_DAYS days" else null

    is Timing.Fixed -> when {
        endDate < startDate -> "The end date must not be before the start date"
        DateWindow(startDate, endDate).dayCount > MAX_CHALLENGE_DAYS -> "A challenge must last between 1 and $MAX_CHALLENGE_DAYS days"
        else -> null
    }

    is Timing.Ongoing -> null
}

/** Number of days in the plan, i.e. how many day lists a [ScheduleMode.DAY_PLAN] challenge has. */
val Timing.planDays: Int
    get() = when (this) {
        is Timing.Relative -> durationDays
        is Timing.Fixed -> DateWindow(startDate, endDate).dayCount
        // Open-ended: there is no plan length, so no day plan and no totals.
        is Timing.Ongoing -> 0
    }

/**
 * The window of someone joining on [joinDate], or `null` if a fixed-date challenge is already over.
 * Late joiners of a fixed-date challenge only count from the day they joined; to start them on day one
 * (e.g. when tracked time can fill the earlier days), pass the challenge's start as [joinDate].
 */
fun Timing.windowFor(joinDate: LocalDate): DateWindow? = when (this) {
    is Timing.Relative -> DateWindow(joinDate, joinDate.plus(durationDays - 1, DateTimeUnit.DAY))
    is Timing.Fixed -> if (joinDate > endDate) null else DateWindow(maxOf(startDate, joinDate), endDate)
    is Timing.Ongoing -> DateWindow(maxOf(startDate, joinDate), ONGOING_END)
}

/** Day 0 of the plan. For fixed dates the plan is tied to the calendar, also for late joiners. */
fun Timing.planStart(participation: Participation): LocalDate = when (this) {
    is Timing.Relative -> participation.startDate
    is Timing.Fixed -> startDate
    is Timing.Ongoing -> participation.startDate
}

/**
 * The days of [participation] worth looking at on [today]: its whole window, except for open-ended
 * challenges, which roll along and end today (or on their first day, while that is still ahead).
 */
fun Timing.trackedWindow(participation: Participation, today: LocalDate): DateWindow = when (this) {
    is Timing.Ongoing -> DateWindow(
        participation.startDate,
        maxOf(participation.startDate, minOf(participation.endDate, today)),
    )
    else -> participation.window
}

/**
 * The tasks on plan day [dayIndex], in display order, by schedule mode only. It doesn't look at
 * [TaskTemplate.recurrence] or the active range; use the overload taking a date and completions for that.
 *
 * A day plan can also have repeating tasks ([TaskTemplate.dayIndex] `null`): they are candidates on
 * every plan day (whether they are due is up to their recurrence) and come before the day's own to-dos.
 */
fun tasksForDay(mode: ScheduleMode, templates: List<TaskTemplate>, dayIndex: Int): List<TaskTemplate> =
    templates
        .filter { !it.deleted }
        .filter {
            when (mode) {
                ScheduleMode.DAILY_REPEAT -> it.dayIndex == null
                ScheduleMode.DAY_PLAN -> it.dayIndex == dayIndex || (it.dayIndex == null && dayIndex >= 0)
            }
        }
        .sortedWith(compareBy<TaskTemplate> { it.dayIndex != null }.thenBy { it.position })

/**
 * A participant may tick tasks of today and of earlier days (to catch up),
 * but not of future days, and nothing anymore once the window is over or they left.
 */
fun canEditDay(participation: Participation, date: LocalDate, today: LocalDate): Boolean =
    !participation.left &&
        date in participation.window &&
        date <= today &&
        today <= participation.endDate
