package tech.hookin.challengor.domain

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.model.Recurrence

/** The choices of the "Repeats" picker. */
enum class RepeatKind {
    DAILY,
    WEEKDAYS,
    TIMES_PER_WEEK,
    TIMES_PER_MONTH,
    EVERY_N_DAYS,
}

/**
 * A [Recurrence] as entered in a form: the [count] is text so it can be empty while typing.
 * [anchor] is kept from an existing every-n-days rule; new ones start on the day given to [toRecurrence].
 */
data class RecurrenceDraft(
    val kind: RepeatKind = RepeatKind.DAILY,
    val days: Set<DayOfWeek> = emptySet(),
    val count: String = "",
    val anchor: LocalDate? = null,
) {
    val countValue: Int? get() = count.trim().toIntOrNull()

    /** The rule to store, `null` for every day. Invalid input gives a rule that [validate] rejects. */
    fun toRecurrence(defaultAnchor: LocalDate): Recurrence? = when (kind) {
        RepeatKind.DAILY -> null
        RepeatKind.WEEKDAYS -> Recurrence.Weekdays(days)
        RepeatKind.TIMES_PER_WEEK -> Recurrence.TimesPerWeek(countValue ?: 0)
        RepeatKind.TIMES_PER_MONTH -> Recurrence.TimesPerMonth(countValue ?: 0)
        RepeatKind.EVERY_N_DAYS -> Recurrence.EveryNDays(countValue ?: 0, anchor ?: defaultAnchor)
    }

    /** Returns a user-facing problem, or `null` if the rule can be saved. */
    fun validate(): String? = toRecurrence(PLACEHOLDER_ANCHOR)?.validate()

    companion object {
        private val PLACEHOLDER_ANCHOR = LocalDate(2000, 1, 1)

        /** The form contents of a stored rule. */
        fun from(recurrence: Recurrence?): RecurrenceDraft = when (recurrence) {
            null, Recurrence.Daily -> RecurrenceDraft()
            is Recurrence.Weekdays -> RecurrenceDraft(RepeatKind.WEEKDAYS, days = recurrence.days)
            is Recurrence.TimesPerWeek -> RecurrenceDraft(RepeatKind.TIMES_PER_WEEK, count = recurrence.n.toString())
            is Recurrence.TimesPerMonth -> RecurrenceDraft(RepeatKind.TIMES_PER_MONTH, count = recurrence.n.toString())
            is Recurrence.EveryNDays -> RecurrenceDraft(RepeatKind.EVERY_N_DAYS, count = recurrence.n.toString(), anchor = recurrence.anchor)
        }
    }
}

/** Short text for a rule, e.g. "Every day", "Mo, We, Fr", "3× per week", "Every 2 days". */
fun Recurrence?.describe(): String = when (this) {
    null, Recurrence.Daily -> "Every day"
    is Recurrence.Weekdays -> if (days.size == 7) "Every day" else DayOfWeek.entries.filter { it in days }.joinToString(", ") { it.shortName }
    is Recurrence.TimesPerWeek -> "$n× per week"
    is Recurrence.TimesPerMonth -> "$n× per month"
    is Recurrence.EveryNDays -> if (n == 1) "Every day" else "Every $n days"
}

/** Two-letter weekday name, Mo … Su. */
val DayOfWeek.shortName: String
    get() = when (this) {
        DayOfWeek.MONDAY -> "Mo"
        DayOfWeek.TUESDAY -> "Tu"
        DayOfWeek.WEDNESDAY -> "We"
        DayOfWeek.THURSDAY -> "Th"
        DayOfWeek.FRIDAY -> "Fr"
        DayOfWeek.SATURDAY -> "Sa"
        DayOfWeek.SUNDAY -> "Su"
    }
