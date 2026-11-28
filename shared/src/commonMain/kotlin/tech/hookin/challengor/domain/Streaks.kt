package tech.hookin.challengor.domain

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import tech.hookin.challengor.model.MAX_STREAK_FREEZES

/** How one calendar day counts for the overall streak. */
enum class StreakDay {
    /** Every task of at least one challenge was done on the day itself. */
    DONE,

    /** Nothing was fully done, but a streak freeze bridged the day. */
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
 * @property freezesAvailable Freezes earned (by watching an ad) and not used yet, at most [MAX_STREAK_FREEZES].
 */
data class StreakInfo(
    val current: Int,
    val longest: Int,
    val todayDone: Boolean,
    val freezeUsedThisWeek: Boolean,
    val freezesAvailable: Int,
    val days: Map<LocalDate, StreakDay>,
    val today: LocalDate,
    val milestones: List<LocalDate> = emptyList(),
    /** Freezes used per ISO week, keyed by the week's Monday. */
    val freezesUsedByWeek: Map<LocalDate, Int> = emptyMap(),
) {
    /** Another freeze can be earned: fewer than [MAX_STREAK_FREEZES] are waiting to be used. */
    val canEarnFreeze: Boolean get() = freezesAvailable < MAX_STREAK_FREEZES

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
        fun empty(today: LocalDate, freezesAvailable: Int = 0) = StreakInfo(
            current = 0,
            longest = 0,
            todayDone = false,
            freezeUsedThisWeek = false,
            freezesAvailable = freezesAvailable,
            days = emptyMap(),
            today = today,
        )
    }
}

/** The Monday of [date]'s ISO week. */
fun weekStart(date: LocalDate): LocalDate = date.minus(date.dayOfWeek.isoDayNumber - 1, DateTimeUnit.DAY)

/**
 * Builds the streak over all of a user's challenges.
 *
 * A day counts when at least one challenge was done [DayOutcome.ON_TIME]. Today being still open
 * doesn't break the streak. Days on which no challenge had anything due are neutral.
 *
 * A missed day is bridged by a freeze, but only when there is a streak to keep:
 * - Before [weeklyFreezesUntil] (the day the app switched to earned freezes) the old rule applies:
 *   each ISO week (Monday to Sunday) has one automatic freeze, so streaks from back then stay as they were.
 * - From then on the oldest unused freeze of [earnedFreezes] (the days they were earned) that was
 *   earned on or before the missed day is used. Without one, the streak starts over.
 */
object StreakCalculator {

    fun calculate(
        progresses: List<ChallengeProgress>,
        today: LocalDate,
        earnedFreezes: List<LocalDate> = emptyList(),
        weeklyFreezesUntil: LocalDate? = null,
    ): StreakInfo {
        // Always taking the oldest one means the used freezes are the first ones of this list.
        val earned = earnedFreezes.sorted()
        var earnedUsed = 0
        val outcomesByDate = progresses
            .flatMap { it.days }
            .filter { it.date <= today }
            .groupBy({ it.date }, { it.outcome })
        if (outcomesByDate.isEmpty()) return StreakInfo.empty(today, earned.size)

        var current = 0
        val milestones = mutableListOf<LocalDate>()
        val weeklyUsed = mutableMapOf<LocalDate, Int>()
        val freezesUsed = mutableMapOf<LocalDate, Int>()
        val days = mutableMapOf<LocalDate, StreakDay>()

        // Uses a freeze for the missed [date] if there is one; `false` means the streak breaks.
        fun freeze(date: LocalDate): Boolean {
            if (current == 0) return false
            val week = weekStart(date)
            if (weeklyFreezesUntil != null && date < weeklyFreezesUntil) {
                val used = weeklyUsed[week] ?: 0
                if (used >= LEGACY_FREEZES_PER_WEEK) return false
                weeklyUsed[week] = used + 1
            } else {
                if (earnedUsed >= earned.size || earned[earnedUsed] > date) return false
                earnedUsed++
            }
            freezesUsed[week] = (freezesUsed[week] ?: 0) + 1
            return true
        }

        for (date in outcomesByDate.keys.sorted()) {
            val outcomes = outcomesByDate.getValue(date)
            val day = when {
                DayOutcome.ON_TIME in outcomes -> {
                    current++
                    if (current > milestones.size) milestones += date
                    StreakDay.DONE
                }
                date == today -> if (DayOutcome.OPEN in outcomes) StreakDay.OPEN else StreakDay.NEUTRAL
                outcomes.any { it.isMiss } -> if (freeze(date)) {
                    StreakDay.FROZEN
                } else {
                    current = 0
                    StreakDay.MISSED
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
            freezesAvailable = earned.size - earnedUsed,
            days = days,
            today = today,
            milestones = milestones,
            freezesUsedByWeek = freezesUsed.toMap(),
        )
    }

    /** Automatic freezes per week under the old rule, see [calculate]. */
    private const val LEGACY_FREEZES_PER_WEEK = 1

    /** Something was due on a past day and not everything was done on the day itself. */
    private val DayOutcome.isMiss: Boolean
        get() = this == DayOutcome.MISSED || this == DayOutcome.PARTLY_DONE ||
            this == DayOutcome.SPREAD || this == DayOutcome.OPEN
}
