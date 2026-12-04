package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import tech.hookin.challengor.model.CatchUpMode
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Timing
import kotlin.math.floor
import kotlin.math.min

enum class ProgressStatus {
    /** The window has not started yet. */
    UPCOMING,

    /** Running and not everything is done yet. */
    ACTIVE,

    /** Every checkbox task is done and every amount goal is reached. */
    COMPLETED_SUCCESS,

    /** The window is over and something was missed. */
    COMPLETED_PARTIAL,

    /** The participant left before finishing. */
    ABANDONED,
    ;

    /** Over, whether everything was reached or not. */
    val isFinished: Boolean get() = this == COMPLETED_SUCCESS || this == COMPLETED_PARTIAL
}

data class DayProgress(
    val date: LocalDate,
    val dayIndex: Int,
    /** Tasks due on this day. */
    val total: Int,
    /** Checkbox tasks done plus measurable tasks whose daily target was reached on this day. */
    val done: Int,
    /** How many of [total] are measurable tasks. */
    val measurable: Int = 0,
    /** Logged amount per unit on this day (measurable tasks only). */
    val amounts: Map<String, Int> = emptyMap(),
    /** Daily target per unit on this day (measurable tasks only). */
    val targets: Map<String, Int> = emptyMap(),
    /**
     * At the end of this day the participant was behind: a checkbox task was left open,
     * or the running total of an amount goal was below plan. Made-up amounts don't count as behind.
     */
    val isBehind: Boolean = false,
    /** How the day went judged by what was done on the day itself, see [DayOutcome]. */
    val outcome: DayOutcome = DayOutcome.UPCOMING,
) {
    /** Something was left over but made up on other days. */
    val wasSpread: Boolean get() = outcome == DayOutcome.SPREAD
    val isRestDay: Boolean get() = total == 0
    val isMeasurableOnly: Boolean get() = total > 0 && measurable == total
    val isComplete: Boolean get() = total > 0 && done == total
}

/**
 * An amount goal, e.g. 100,000 words, summed over the whole challenge so short days can be made up.
 * Timed tasks are the exception while catch-up is off: each day counts at most its own minutes, so one
 * long day can't finish the challenge (see `ProgressCalculator.calculate`).
 */
data class GoalProgress(
    val unit: String,
    val goal: Long,
    val achieved: Long,
    /** What should have been reached by today. */
    val dueGoal: Long,
) {
    val isReached: Boolean get() = achieved >= goal
    /** For progress bars, at most 1.0. */
    val fraction: Float get() = if (goal == 0L) 0f else min(achieved, goal).toFloat() / goal

    /** Can go above 100 when more than planned was done. */
    val percent: Int get() = if (goal == 0L) 0 else (achieved * 100 / goal).toInt()

    /** How much more than the whole goal was done. */
    val extra: Long get() = (achieved - goal).coerceAtLeast(0)

    /** Positive: ahead of plan, negative: behind. */
    val aheadBy: Long get() = achieved - dueGoal
}

data class ChallengeProgress(
    /** Task-days over the whole window. */
    val total: Int,
    /** Task-days credited; measurable tasks are credited proportionally to their goal. */
    val credited: Float,
    /** Task-days up to and including today. */
    val dueTotal: Int,
    val dueCredited: Float,
    val status: ProgressStatus,
    val days: List<DayProgress>,
    val goals: List<GoalProgress> = emptyList(),
    val spread: SpreadStats = SpreadStats(),
) {
    /** Whole task-days done. */
    val done: Int get() = floor(credited + EPSILON).toInt()

    /** Share of the whole challenge done, 0.0 to 1.0, for progress rings. */
    val fraction: Float get() = if (total == 0) 0f else min(credited / total, 1f)

    /** Rounded down, so 99.6 % never shows as 100 %. Goes above 100 when more than planned was done. */
    val percent: Int get() = if (total == 0) 0 else floor(credited * 100 / total + EPSILON).toInt()

    /** How much of what was due so far is done. 100 when nothing was due yet. */
    val onTrackPercent: Int
        get() = if (dueTotal == 0) 100 else floor(dueCredited * 100 / dueTotal + EPSILON).toInt()

    val isSuccess: Boolean get() = status == ProgressStatus.COMPLETED_SUCCESS

    private companion object {
        const val EPSILON = 1e-4f
    }
}

/** Units are compared case-insensitively, so "Words" and "words" are one goal. */
fun normalizeUnit(unit: String?): String = unit?.trim()?.lowercase().orEmpty()

private typealias TaskDay = Occurrence

/** The daily amount a measurable task asks for; 0 for a checkbox task (only measurable ones are summed). */
internal val TaskTemplate.goal: Int get() = target ?: 0

object ProgressCalculator {

    fun calculate(
        challenge: Challenge,
        templates: List<TaskTemplate>,
        participation: Participation,
        completions: List<TaskCompletion>,
        today: LocalDate,
    ): ChallengeProgress {
        val ownTemplates = templates.filter { it.challengeId == challenge.id }
        val entries = completions
            .filter { it.participationId == participation.id }
            .associateBy { it.taskTemplateId to it.date }
        val planStart = challenge.timing.planStart(participation)
        // Open-ended challenges roll along up to today; recurrence decides which days a task counts on.
        val window = challenge.timing.trackedWindow(participation, today)
        val taskDays = occurrencesOf(challenge, ownTemplates, participation, completions, window)
        fun isDone(td: TaskDay) = !td.missed && entries[td.task.id to td.date]?.done == true
        fun amountOf(td: TaskDay) = amountOf(entries, td)
        // Without catch-up every day stands on its own for time: extra minutes don't fill other days.
        val capDaily = participation.catchUp == CatchUpMode.OFF
        fun countedAmountOf(td: TaskDay): Int =
            if (capDaily && td.task.timed) min(amountOf(td), td.task.goal) else amountOf(td)

        val (measurable, checkbox) = taskDays.partition { it.task.isMeasurable }
        val byUnit = measurable.groupBy { normalizeUnit(it.task.unit) }

        val goals = byUnit.map { (unit, days) ->
            GoalProgress(
                unit = days.first().task.unit?.trim().orEmpty().ifEmpty { unit },
                goal = days.sumOf { it.task.goal.toLong() },
                achieved = days.sumOf { countedAmountOf(it).toLong() },
                dueGoal = days.filter { it.date <= today }.sumOf { it.task.goal.toLong() },
            )
        }

        fun credited(include: (TaskDay) -> Boolean): Float {
            val checkboxCredit = checkbox.count { include(it) && isDone(it) }.toFloat()
            val amountCredit = byUnit.values.sumOf { days ->
                val counted = days.filter(include)
                val goal = counted.sumOf { it.task.goal.toLong() }
                if (goal == 0L) {
                    0.0
                } else {
                    // Everything logged counts, also amounts from days ahead: that's the buffer.
                    // Not capped, so doing more than planned shows as more than 100 %.
                    val achieved = days.sumOf { countedAmountOf(it).toLong() }
                    achieved.toDouble() / goal * counted.size
                }
            }.toFloat()
            return checkboxCredit + amountCredit
        }

        val outcomes = outcomes(taskDays, byUnit, checkbox, entries, today, ::countedAmountOf)

        // Grouped once: looking through every occurrence for every day is quadratic for long windows.
        val taskDaysByDate = taskDays.groupBy { it.date }
        // Per unit, the days on which the amounts logged so far fall short of the targets so far.
        val behindByUnit = byUnit.mapValues { (_, unitDays) ->
            var amount = 0L
            var target = 0L
            unitDays.groupBy { it.date }.entries.sortedBy { it.key }.mapNotNullTo(HashSet()) { (date, onDate) ->
                amount += onDate.sumOf { countedAmountOf(it).toLong() }
                target += onDate.sumOf { it.task.goal.toLong() }
                date.takeIf { amount < target }
            }
        }

        val days = window.dates().map { date ->
            val todays = taskDaysByDate[date].orEmpty()
            DayProgress(
                date = date,
                dayIndex = planStart.daysUntil(date),
                total = todays.size,
                done = todays.count { td ->
                    if (td.task.isMeasurable) amountOf(td) >= td.task.goal else isDone(td)
                },
                measurable = todays.count { it.task.isMeasurable },
                amounts = todays.filter { it.task.isMeasurable }
                    .groupBy { normalizeUnit(it.task.unit) }
                    .mapValues { (_, list) -> list.sumOf(::amountOf) },
                targets = todays.filter { it.task.isMeasurable }
                    .groupBy { normalizeUnit(it.task.unit) }
                    .mapValues { (_, list) -> list.sumOf { it.task.goal } },
                isBehind = todays.any { !it.task.isMeasurable && !isDone(it) } ||
                    behindByUnit.values.any { date in it },
                outcome = outcomes.byDate[date] ?: DayOutcome.REST,
            )
        }

        val total = taskDays.size
        val allChecked = checkbox.all(::isDone)
        val status = when {
            // Open-ended: never over, so never finished.
            challenge.timing is Timing.Ongoing -> when {
                participation.left -> ProgressStatus.ABANDONED
                today < participation.startDate -> ProgressStatus.UPCOMING
                else -> ProgressStatus.ACTIVE
            }
            total > 0 && allChecked && goals.all { it.isReached } -> ProgressStatus.COMPLETED_SUCCESS
            participation.left -> ProgressStatus.ABANDONED
            today < participation.startDate -> ProgressStatus.UPCOMING
            today > participation.endDate -> ProgressStatus.COMPLETED_PARTIAL
            else -> ProgressStatus.ACTIVE
        }

        return ChallengeProgress(
            total = total,
            credited = credited { true },
            dueTotal = taskDays.count { it.date <= today },
            dueCredited = credited { it.date <= today },
            status = status,
            days = days,
            goals = goals,
            spread = outcomes.stats,
        )
    }

    private class Outcomes(val byDate: Map<LocalDate, DayOutcome>, val stats: SpreadStats)

    /** Nothing is logged on a missed times-per-period occurrence. */
    private fun amountOf(entries: Map<Pair<String, LocalDate>, TaskCompletion>, td: TaskDay): Int =
        if (td.missed) 0 else entries[td.task.id to td.date]?.amount?.coerceAtLeast(0) ?: 0

    /** Judges every day by what was done on the day itself, and sums that up into [SpreadStats]. */
    private fun outcomes(
        taskDays: List<TaskDay>,
        byUnit: Map<String, List<TaskDay>>,
        checkbox: List<TaskDay>,
        entries: Map<Pair<String, LocalDate>, TaskCompletion>,
        today: LocalDate,
        /** What a task-day adds to its goal, see `countedAmountOf` in [calculate]. */
        countedAmountOf: (TaskDay) -> Int,
    ): Outcomes {
        // Replay amounts up to and including today: today's surplus can still make up earlier days.
        val tomorrow = today.plus(1, DateTimeUnit.DAY)
        val ledgers = byUnit.mapValues { (_, days) ->
            val targets = days.groupBy({ it.date }, { it.task.goal.toLong() })
                .map { (date, list) -> date to list.sum() }
                .sortedBy { it.first }
            val amounts = days.groupBy({ it.date }, countedAmountOf)
            replayAmounts(targets, { amounts[it]?.sum()?.toLong() ?: 0L }, tomorrow) { it }
        }

        val boxesByDate = checkbox.groupBy { it.date }
        val loggedByUnit = byUnit.mapValues { (_, days) ->
            days.groupBy { it.date }.mapValues { (_, onDate) -> onDate.sumOf { amountOf(entries, it) } }
        }
        val byDate = taskDays.map { it.date }.distinct().associateWith { date ->
            val boxes = boxesByDate[date].orEmpty()
            // A box ticked later still counts: it was just a forgotten tick. Boxes can't be spread.
            val ticked = boxes.count { !it.missed && entries[it.task.id to it.date]?.done == true }
            val shortUnits = ledgers.filter { (_, ledger) -> date in ledger.shortfalls }
            fun loggedOn(unit: String) = loggedByUnit.getValue(unit)[date] ?: 0
            // A short amount is "spread" if some of it was done that day or it was made up on other days.
            val spreadUnits = shortUnits.count { (unit, ledger) -> loggedOn(unit) > 0 || date in ledger.madeUp }
            val didSomething = ticked > 0 || spreadUnits > 0 ||
                byUnit.keys.any { it !in shortUnits && loggedOn(it) > 0 }
            when {
                date > today -> DayOutcome.UPCOMING
                ticked == boxes.size && shortUnits.isEmpty() -> DayOutcome.ON_TIME
                date == today -> DayOutcome.OPEN
                !didSomething -> DayOutcome.MISSED
                ticked == boxes.size && spreadUnits == shortUnits.size -> DayOutcome.SPREAD
                else -> DayOutcome.PARTLY_DONE
            }
        }

        var longest = 0
        var current = 0
        byDate.entries.sortedBy { it.key }.forEach { (_, outcome) ->
            when (outcome) {
                DayOutcome.ON_TIME -> { current++; longest = maxOf(longest, current) }
                DayOutcome.SPREAD, DayOutcome.PARTLY_DONE, DayOutcome.MISSED -> current = 0
                else -> Unit
            }
        }

        val pastSpread = byDate.filterValues { it == DayOutcome.SPREAD }.keys
        val stats = SpreadStats(
            onTimeDays = byDate.values.count { it == DayOutcome.ON_TIME },
            spreadDays = pastSpread.size,
            partlyDoneDays = byDate.values.count { it == DayOutcome.PARTLY_DONE },
            missedDays = byDate.values.count { it == DayOutcome.MISSED },
            amountSpread = ledgers.mapNotNull { (unit, ledger) ->
                val moved = ledger.shortfalls.filterKeys { it in ledger.madeUp }.values.sum()
                if (moved == 0L) null else byUnit.getValue(unit).first().task.unit?.trim().orEmpty().ifEmpty { unit } to moved
            }.toMap(),
            longestOnTimeStreak = longest,
            currentOnTimeStreak = current,
        )
        return Outcomes(byDate, stats)
    }
}
