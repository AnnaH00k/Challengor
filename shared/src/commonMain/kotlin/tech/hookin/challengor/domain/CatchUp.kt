package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import tech.hookin.challengor.model.CatchUpMode
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskTemplate

/**
 * What comes back today from earlier days, on top of today's own targets. Only measurable tasks
 * (an amount or a timer) can be caught up: a checkbox can't be split, so a missed one just stays missed.
 */
data class CatchUpPlan(
    /** Extra amount per normalized unit (see [normalizeUnit]) on top of today's daily targets. */
    val extraByUnit: Map<String, Int> = emptyMap(),
) {
    val isEmpty: Boolean get() = extraByUnit.values.all { it == 0 }

    companion object {
        val NONE = CatchUpPlan()
    }
}

/** The last day the missed work of [date] may be spread over, never after [windowEnd]. */
fun CatchUpMode.deadline(date: LocalDate, windowEnd: LocalDate): LocalDate {
    val last = when (this) {
        CatchUpMode.OFF, CatchUpMode.NEXT_DAY -> date.plus(1, DateTimeUnit.DAY)
        CatchUpMode.NEXT_WEEK -> date.plus(7, DateTimeUnit.DAY)
        CatchUpMode.REST_OF_CHALLENGE -> windowEnd
    }
    return minOf(last, windowEnd)
}

/** How one day went, judged by what was done on that very day. */
enum class DayOutcome {
    /** Not reached yet. */
    UPCOMING,

    /** Nothing to do. */
    REST,

    /** Today, and not everything is done yet. */
    OPEN,

    /** Every box ticked (also if ticked later – a forgotten tick) and every amount reached on the day itself. */
    ON_TIME,

    /**
     * Every box ticked, but a measurable task fell short on the day: part of it was done that day,
     * or it was made up on other days (by working ahead or with surplus later). Only amounts can be spread.
     */
    SPREAD,

    /** Only part of the day was done: a box left open, or an amount left at zero and never made up. */
    PARTLY_DONE,

    /** Nothing was done on the day and nothing was made up. */
    MISSED,
}

/**
 * Whether someone did the challenge consistently or reached it by spreading missed work over other days.
 * Only past days (and today, once it is done) count.
 */
data class SpreadStats(
    val onTimeDays: Int = 0,
    val spreadDays: Int = 0,
    val partlyDoneDays: Int = 0,
    val missedDays: Int = 0,
    /** Amount that was made up on other days, per display unit, e.g. "words" to 2400. */
    val amountSpread: Map<String, Long> = emptyMap(),
    val longestOnTimeStreak: Int = 0,
    /** On-time days in a row up to today. An unfinished today doesn't break it. */
    val currentOnTimeStreak: Int = 0,
) {
    val countedDays: Int get() = onTimeDays + spreadDays + partlyDoneDays + missedDays
    val isConsistent: Boolean get() = countedDays > 0 && onTimeDays == countedDays
    val hasSpread: Boolean get() = spreadDays > 0
}

/** Missed amount of one shortfall day, to be paid back by [deadline]. */
internal class Debt(val origin: LocalDate, var remaining: Long, val deadline: LocalDate)

/** Replay of one amount goal (one unit): what is still owed, and which short days were made up. */
internal class AmountLedger(
    val debts: List<Debt>,
    /** How much each short day fell below its own target. */
    val shortfalls: Map<LocalDate, Long>,
    /** Short days whose shortfall was covered by working ahead or by surplus on later days. */
    val madeUp: Set<LocalDate>,
)

/**
 * Goes through the [targets] of one unit (date to daily target, sorted by date) before [until].
 * Each day's amount pays its own target first; any surplus pays off older debts (oldest first)
 * and is otherwise kept as a buffer that covers later short days.
 */
internal fun replayAmounts(
    targets: List<Pair<LocalDate, Long>>,
    amountOn: (LocalDate) -> Long,
    until: LocalDate,
    deadlineOf: (LocalDate) -> LocalDate,
): AmountLedger {
    val debts = mutableListOf<Debt>()
    val shortfalls = mutableMapOf<LocalDate, Long>()
    val madeUp = mutableSetOf<LocalDate>()
    var buffer = 0L
    for ((date, target) in targets) {
        if (date >= until) break
        val logged = amountOn(date)
        val own = minOf(logged, target)
        var surplus = logged - own
        val iterator = debts.iterator()
        while (surplus > 0 && iterator.hasNext()) {
            val debt = iterator.next()
            val paid = minOf(debt.remaining, surplus)
            debt.remaining -= paid
            surplus -= paid
            if (debt.remaining == 0L) {
                madeUp += debt.origin
                iterator.remove()
            }
        }
        buffer += surplus

        var short = target - own
        if (short > 0) {
            shortfalls[date] = short
            val covered = minOf(buffer, short)
            buffer -= covered
            short -= covered
            if (short == 0L) madeUp += date else debts += Debt(date, short, deadlineOf(date))
        }
    }
    return AmountLedger(debts, shortfalls, madeUp)
}

private fun ceilDiv(a: Long, b: Long): Long = (a + b - 1) / b

/** Today's share of a debt: everything once its deadline is reached, else an even part of the days left. */
private fun installment(debt: Debt, today: LocalDate, daysLeft: (LocalDate, LocalDate) -> Int): Long {
    if (debt.deadline <= today) return debt.remaining
    val left = daysLeft(today, debt.deadline)
    return if (left <= 0) debt.remaining else ceilDiv(debt.remaining, left.toLong())
}

object CatchUpPlanner {

    /** What of the earlier days of [participation] is due again on [today], following its [CatchUpMode]. */
    fun plan(
        challenge: Challenge,
        templates: List<TaskTemplate>,
        participation: Participation,
        completions: List<TaskCompletion>,
        today: LocalDate,
    ): CatchUpPlan {
        val mode = participation.catchUp
        val window = participation.window
        if (mode == CatchUpMode.OFF || participation.left || today !in window) return CatchUpPlan.NONE

        val ownTemplates = templates.filter { it.challengeId == challenge.id }
        val entries = completions
            .filter { it.participationId == participation.id }
            .associateBy { it.taskTemplateId to it.date }
        // Open-ended challenges are only looked at up to today; recurrence decides the days.
        val taskDays = occurrencesOf(challenge, ownTemplates, participation, completions, challenge.timing.trackedWindow(participation, today))
            .map { it.task to it }
        fun deadlineOf(date: LocalDate) = mode.deadline(date, window.end)

        // Amount goals: replay every unit up to yesterday and take today's share of what's still owed.
        val extra = taskDays
            .filter { (task, _) -> task.isMeasurable }
            .groupBy { (task, _) -> normalizeUnit(task.unit) }
            .mapValues { (_, days) ->
                val targets = days.groupBy({ it.second.date }, { it.first.target!!.toLong() })
                    .map { (date, list) -> date to list.sum() }
                    .sortedBy { it.first }
                val scheduled = targets.map { it.first }
                if (today !in scheduled) return@mapValues 0
                val amounts = days.groupBy(
                    { it.second.date },
                    { (task, occurrence) ->
                        if (occurrence.missed) 0 else entries[task.id to occurrence.date]?.amount?.coerceAtLeast(0) ?: 0
                    },
                )
                val ledger = replayAmounts(targets, { amounts[it]?.sum()?.toLong() ?: 0L }, today, ::deadlineOf)
                ledger.debts.sumOf { debt ->
                    installment(debt, today) { from, to -> scheduled.count { it in from..to } }
                }.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }
            .filterValues { it > 0 }

        return CatchUpPlan(extra)
    }
}
