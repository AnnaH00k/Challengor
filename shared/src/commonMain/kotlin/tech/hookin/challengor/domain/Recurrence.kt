package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskTemplate

// When repeating tasks are due. Everything here is pure, so the Today list, progress, streak,
// catch-up and (later) the calendar all agree on the same rules.

/** The span a times-per-period rule counts in. Weeks run Monday to Sunday, like the statistics. */
enum class RecurrencePeriod {
    WEEK,
    MONTH,
    ;

    val statsPeriod: StatsPeriod
        get() = when (this) {
            WEEK -> StatsPeriod.WEEK
            MONTH -> StatsPeriod.MONTH
        }

    /** The week or calendar month containing [date]. */
    fun rangeContaining(date: LocalDate): DateWindow = statsPeriod.rangeContaining(date)
}

/** [RecurrencePeriod.WEEK] or [RecurrencePeriod.MONTH] for times-per-period rules, `null` for fixed-day rules. */
val Recurrence.period: RecurrencePeriod?
    get() = when (this) {
        is Recurrence.TimesPerWeek -> RecurrencePeriod.WEEK
        is Recurrence.TimesPerMonth -> RecurrencePeriod.MONTH
        else -> null
    }

/** How many times per [period] the task is due, `null` for fixed-day rules. */
val Recurrence.timesPerPeriod: Int?
    get() = when (this) {
        is Recurrence.TimesPerWeek -> n
        is Recurrence.TimesPerMonth -> n
        else -> null
    }

/** The participant picks the days themselves ([Recurrence.TimesPerWeek], [Recurrence.TimesPerMonth]). */
val Recurrence?.isFlexible: Boolean get() = this?.period != null

/**
 * Whether the calendar alone puts a task with this rule on [date]. Times-per-period rules are on
 * every day (until their quota is reached, see [isDueOn]). `null` means every day.
 */
fun Recurrence?.fallsOn(date: LocalDate): Boolean = when (this) {
    null, Recurrence.Daily -> true
    is Recurrence.Weekdays -> date.dayOfWeek in days
    is Recurrence.EveryNDays -> n <= 1 || anchor.daysUntil(date).mod(n) == 0
    is Recurrence.TimesPerWeek, is Recurrence.TimesPerMonth -> true
}

/**
 * Whether a task with this rule shows on [date], given the [doneDates] on which it was done
 * (by one participant). A times-per-period task shows on every day of its period until it was done
 * that many times on or before [date], and always on a day it was done, so ticking it off doesn't
 * make it vanish at once.
 */
fun isDueOn(recurrence: Recurrence?, date: LocalDate, doneDates: Set<LocalDate>): Boolean {
    val period = recurrence?.period ?: return recurrence.fallsOn(date)
    if (date in doneDates) return true
    val range = period.rangeContaining(date)
    val doneSoFar = doneDates.count { it in range && it <= date }
    return doneSoFar < (recurrence?.timesPerPeriod ?: return true)
}

/** The task counts on [date]: on or after [TaskTemplate.activeFrom] and on or before [TaskTemplate.activeUntil]. */
fun TaskTemplate.isActiveOn(date: LocalDate): Boolean =
    (activeFrom == null || date >= activeFrom) && (activeUntil == null || date <= activeUntil)

/** The task still counts on [date] or later (it wasn't ended before [date]). */
fun TaskTemplate.isActiveFrom(date: LocalDate): Boolean = activeUntil == null || activeUntil >= date

/**
 * Whether this task shows on [date] for a participant who did it on [doneDates]. Tasks of one plan
 * day ([TaskTemplate.dayIndex] set) only check the active range: their day is matched by [tasksForDay].
 * Repeating tasks (`dayIndex == null`, in either schedule mode) follow their [TaskTemplate.recurrence].
 */
fun TaskTemplate.isDueOn(date: LocalDate, doneDates: Set<LocalDate>): Boolean =
    !deleted && isActiveOn(date) && (dayIndex != null || isDueOn(recurrence, date, doneDates))

/** How far a times-per-period task got in the period containing a day, e.g. 2 of 3 this week. */
data class PeriodProgress(
    val period: RecurrencePeriod,
    val range: DateWindow,
    val done: Int,
    val target: Int,
) {
    val isReached: Boolean get() = done >= target
    val remaining: Int get() = (target - done).coerceAtLeast(0)
}

/** Progress in the whole period containing [date] (all its days, also later ones), or `null` for fixed-day rules. */
fun periodProgress(recurrence: Recurrence?, date: LocalDate, doneDates: Set<LocalDate>): PeriodProgress? {
    val period = recurrence?.period ?: return null
    val range = period.rangeContaining(date)
    return PeriodProgress(period, range, doneDates.count { it in range }, recurrence?.timesPerPeriod ?: return null)
}

/** Dates with a done completion per task id. Pass the completions of one participation. */
fun doneDatesByTask(completions: Iterable<TaskCompletion>): Map<String, Set<LocalDate>> =
    completions.filter { it.done }.groupBy({ it.taskTemplateId }, { it.date }).mapValues { (_, dates) -> dates.toSet() }

/**
 * The tasks due on [date] (plan day [dayIndex]), in display order, for a participant whose
 * [completions] (of this participation) are given. Unlike the plain [tasksForDay] this respects
 * [TaskTemplate.recurrence] and the active range. Recurrence applies to repeating tasks
 * ([TaskTemplate.dayIndex] `null`): all tasks of a [ScheduleMode.DAILY_REPEAT] challenge and the
 * "Repeating tasks" of a [ScheduleMode.DAY_PLAN] one.
 */
fun tasksForDay(
    mode: ScheduleMode,
    templates: List<TaskTemplate>,
    dayIndex: Int,
    date: LocalDate,
    completions: Iterable<TaskCompletion>,
): List<TaskTemplate> {
    val done = doneDatesByTask(completions)
    return tasksForDay(mode, templates, dayIndex).filter { it.isDueOn(date, done[it.id].orEmpty()) }
}

/**
 * One time a task counts in a participant's progress.
 *
 * @property missed A times-per-period quota left open: counted on the last day of its period (within
 *   the window) with nothing logged, so the shortfall shows as missed there and on no other day.
 */
data class Occurrence(
    val task: TaskTemplate,
    val date: LocalDate,
    val dayIndex: Int,
    val missed: Boolean = false,
)

/**
 * Every time a task of [challenge] counts for [participation] on a day in [dates] (usually
 * [trackedWindow]), oldest first.
 *
 * - Fixed-day rules (every day, weekdays, every n days) and tasks of one plan day count on each day they fall on.
 *   Repeating tasks of a day plan follow their rule like those of a repeating challenge.
 * - A times-per-period task counts on the days it was done, up to its quota per period (clipped to
 *   the participant's window and the task's active range: joining on a Saturday with 3× per week asks
 *   for at most 2). Whatever is still open when the period ends counts as [Occurrence.missed] on its last day,
 *   so days in between are never missed and a running period never is.
 */
fun occurrencesOf(
    challenge: Challenge,
    templates: List<TaskTemplate>,
    participation: Participation,
    completions: List<TaskCompletion>,
    dates: DateWindow,
): List<Occurrence> {
    val own = templates.filter { it.challengeId == challenge.id && !it.deleted }
    val window = participation.window
    val planStart = challenge.timing.planStart(participation)
    val done = doneDatesByTask(completions.filter { it.participationId == participation.id })
    // Only repeating tasks (no plan day) follow a rule; a task of one plan day is just due on that day.
    val (flexible, fixed) = own.partition { it.dayIndex == null && it.recurrence.isFlexible }

    val result = mutableListOf<Occurrence>()
    // A repeating challenge has the same candidates every day: work them out once, not per day.
    val everyDay = if (challenge.scheduleMode == ScheduleMode.DAILY_REPEAT) tasksForDay(challenge.scheduleMode, fixed, 0) else null
    if (everyDay == null || everyDay.isNotEmpty()) {
        for (date in dates.dates()) {
            val dayIndex = planStart.daysUntil(date)
            (everyDay ?: tasksForDay(challenge.scheduleMode, fixed, dayIndex))
                .filter { it.isActiveOn(date) && (it.dayIndex != null || it.recurrence.fallsOn(date)) }
                .forEach { result += Occurrence(it, date, dayIndex) }
        }
    }

    for (task in flexible) {
        val period = task.recurrence?.period ?: continue
        val quota = task.recurrence?.timesPerPeriod ?: continue
        val first = maxOf(window.start, dates.start, task.activeFrom ?: dates.start)
        val last = minOf(window.end, dates.end, task.activeUntil ?: dates.end)
        if (last < first) continue
        val taskDone = done[task.id].orEmpty()
        var range = period.rangeContaining(first)
        while (range.start <= last) {
            // The part of this period the participant (and the task) was there for.
            val from = maxOf(range.start, window.start, task.activeFrom ?: range.start)
            val to = minOf(range.end, window.end, task.activeUntil ?: range.end)
            if (from <= to) {
                val required = minOf(quota, DateWindow(from, to).dayCount)
                val counted = taskDone.filter { it in from..to }.sorted().take(required)
                counted.filter { it in dates }.forEach { result += Occurrence(task, it, planStart.daysUntil(it)) }
                if (to in dates) {
                    repeat(required - counted.size) { result += Occurrence(task, to, planStart.daysUntil(to), missed = true) }
                }
            }
            range = period.rangeContaining(range.end.plus(1, DateTimeUnit.DAY))
        }
    }
    return result.sortedWith(compareBy<Occurrence> { it.date }.thenBy { it.task.position })
}

/**
 * How often a repeating task with [recurrence] is due in [window], for planning totals.
 * Times-per-period rules count their quota per (partial) period, at most one per day.
 */
fun plannedOccurrences(recurrence: Recurrence?, window: DateWindow): Int {
    val period = recurrence?.period ?: return window.dates().count { recurrence.fallsOn(it) }
    val quota = recurrence?.timesPerPeriod ?: return 0
    var count = 0
    var range = period.rangeContaining(window.start)
    while (range.start <= window.end) {
        val from = maxOf(range.start, window.start)
        val to = minOf(range.end, window.end)
        count += minOf(quota, DateWindow(from, to).dayCount)
        range = period.rangeContaining(range.end.plus(1, DateTimeUnit.DAY))
    }
    return count
}

/** Most times per week / month a rule can ask for. */
const val MAX_TIMES_PER_WEEK = 7
const val MAX_TIMES_PER_MONTH = 31
const val MAX_EVERY_N_DAYS = 365

/** Returns a user-facing problem with the rule, or `null` if it can be saved. */
fun Recurrence.validate(): String? = when (this) {
    Recurrence.Daily -> null
    is Recurrence.Weekdays -> if (days.isEmpty()) "Pick at least one weekday" else null
    is Recurrence.TimesPerWeek -> if (n !in 1..MAX_TIMES_PER_WEEK) "Pick 1 to $MAX_TIMES_PER_WEEK times per week" else null
    is Recurrence.TimesPerMonth -> if (n !in 1..MAX_TIMES_PER_MONTH) "Pick 1 to $MAX_TIMES_PER_MONTH times per month" else null
    is Recurrence.EveryNDays -> if (n !in 1..MAX_EVERY_N_DAYS) "Repeat every 1 to $MAX_EVERY_N_DAYS days" else null
}
