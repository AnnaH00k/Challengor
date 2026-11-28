package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/** How one calendar day counts for the overall streak. */
enum class StreakDay {
    /** Every task of at least one challenge was done on the day itself. */
    DONE,

    /** Nothing was fully done, but the week's streak freeze bridged the day. */
    FROZEN,

    /** Nothing was fully done and no freeze was left: the streak starts over. */
    MISSED,

    /** No running challenge had anything due (rest days, no participation). Neither counts nor breaks. */
    NEUTRAL,

    /** Today, and not done yet. Doesn't break the streak (yet). */
    OPEN,
}

/**
 * The user's streak over all challenges.
 *
 * @property current Done days in a row up to today. Frozen and neutral days keep it but don't add to it.
 * @property longest The best [current] ever reached.
 * @property milestones The day the streak first reached 1, 2, 3, … days: `milestones[n - 1]` is when
 *   a streak of n days was first reached. Its size is [longest].
 * @property days How each day up to [today] counted, see [StreakDay]. Days before the first challenge are left out.
 */
data class StreakInfo(
    val current: Int,
    val longest: Int,
    val todayDone: Boolean,
    val freezeUsedThisWeek: Boolean,
    val freezesLeftThisWeek: Int,
    val days: Map<LocalDate, StreakDay>,
    val today: LocalDate,
    val milestones: List<LocalDate> = emptyList(),
    /** Freezes used per ISO week, keyed by the week's Monday. */
    val freezesUsedByWeek: Map<LocalDate, Int> = emptyMap(),
    val freezesPerWeek: Int = 1,
) {
    /** Today has something due that isn't done yet. */
    val todayOpen: Boolean get() = days[today] == StreakDay.OPEN

    /** There is a streak to lose and today still needs doing. */
    val atRisk: Boolean get() = current > 0 && todayOpen

    /** Monday to Sunday of today's week. Days still ahead are `null`, days without data [StreakDay.NEUTRAL]. */
    val week: List<Pair<LocalDate, StreakDay?>> get() = weekOf(today)

    /**
     * Monday to Sunday of the week containing [date], which may lie in the past or future.
     * Days after the real [today] are `null`, days without data [StreakDay.NEUTRAL].
     */
    fun weekOf(date: LocalDate): List<Pair<LocalDate, StreakDay?>> {
        val monday = weekStart(date)
        return (0 until 7).map { offset ->
            val day = monday.plus(offset, DateTimeUnit.DAY)
            day to if (day > today) null else days[day] ?: StreakDay.NEUTRAL
        }
    }

    /** Freezes used in the week containing [date]. */
    fun freezesUsedInWeekOf(date: LocalDate): Int = freezesUsedByWeek[weekStart(date)] ?: 0

    companion object {
        fun empty(today: LocalDate, freezesPerWeek: Int = 1) = StreakInfo(
            current = 0,
            longest = 0,
            todayDone = false,
            freezeUsedThisWeek = false,
            freezesLeftThisWeek = freezesPerWeek,
            days = emptyMap(),
            today = today,
            freezesPerWeek = freezesPerWeek,
        )
    }
}

/** The Monday of [date]'s ISO week. */
fun weekStart(date: LocalDate): LocalDate = date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

/**
 * Builds the streak over all of a user's challenges.
 *
 * A day counts when at least one challenge was done [DayOutcome.ON_TIME]. Today being still open
 * doesn't break the streak. Days on which no challenge had anything due are neutral. Each ISO week
 * (Monday to Sunday) has [freezesPerWeek] automatic freezes: the first missed day of a week is
 * bridged, the next one resets the streak. A freeze is only used when there is a streak to keep.
 */
object StreakCalculator {

    fun calculate(
        progresses: List<ChallengeProgress>,
        today: LocalDate,
        freezesPerWeek: Int = 1,
    ): StreakInfo {
        val outcomesByDate = progresses
            .flatMap { it.days }
            .filter { it.date <= today }
            .groupBy({ it.date }, { it.outcome })
        if (outcomesByDate.isEmpty()) return StreakInfo.empty(today, freezesPerWeek)

        var current = 0
        val milestones = mutableListOf<LocalDate>()
        val freezesUsed = mutableMapOf<LocalDate, Int>()
        val days = mutableMapOf<LocalDate, StreakDay>()

        for (date in outcomesByDate.keys.sorted()) {
            val outcomes = outcomesByDate.getValue(date)
            val day = when {
                DayOutcome.ON_TIME in outcomes -> {
                    current++
                    if (current > milestones.size) milestones += date
                    StreakDay.DONE
                }
                date == today -> if (DayOutcome.OPEN in outcomes) StreakDay.OPEN else StreakDay.NEUTRAL
                outcomes.any { it.isMiss } -> {
                    val week = weekStart(date)
                    val used = freezesUsed[week] ?: 0
                    if (current > 0 && used < freezesPerWeek) {
                        freezesUsed[week] = used + 1
                        StreakDay.FROZEN
                    } else {
                        current = 0
                        StreakDay.MISSED
                    }
                }
                else -> StreakDay.NEUTRAL
            }
            days[date] = day
        }

        val usedThisWeek = freezesUsed[weekStart(today)] ?: 0
        return StreakInfo(
            current = current,
            longest = milestones.size,
            todayDone = days[today] == StreakDay.DONE,
            freezeUsedThisWeek = usedThisWeek > 0,
            freezesLeftThisWeek = (freezesPerWeek - usedThisWeek).coerceAtLeast(0),
            days = days,
            today = today,
            milestones = milestones,
            freezesUsedByWeek = freezesUsed.toMap(),
            freezesPerWeek = freezesPerWeek,
        )
    }

    /** Something was due on a past day and not everything was done on the day itself. */
    private val DayOutcome.isMiss: Boolean
        get() = this == DayOutcome.MISSED || this == DayOutcome.PARTLY_DONE ||
            this == DayOutcome.SPREAD || this == DayOutcome.OPEN
}
