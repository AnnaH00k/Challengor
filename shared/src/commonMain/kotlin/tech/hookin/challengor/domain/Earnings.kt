package tech.hookin.challengor.domain

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.model.HourlyRate
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.TimeEntry

/**
 * Money earned with billable time, Clockify-style. Nothing of it is stored: it is worked out from an
 * entry's length and the hourly rate valid on its day, so a changed rate fixes every report at once.
 */
object Earnings {
    private const val MILLIS_PER_HOUR = 3_600_000L

    /** [rates] in the order they start: "since always" first. */
    fun sorted(rates: List<HourlyRate>): List<HourlyRate> =
        rates.sortedWith(compareBy(nullsFirst()) { it.from })

    /** The rate valid on [date]: the one that started last on or before it; `null` before the first one. */
    fun rateOn(rates: List<HourlyRate>, date: LocalDate): Long? =
        rates.filter { it.from == null || it.from <= date }
            .maxWithOrNull(compareBy(nullsFirst()) { it.from })
            ?.centsPerHour

    /** The rate valid today or the latest one, for showing "17,00 € / h". */
    fun currentRate(rates: List<HourlyRate>, today: LocalDate): Long? = rateOn(rates, today)

    /** The entry is billed: its own switch if set, else the one of its challenge; time without a challenge isn't. */
    fun isBillable(entry: TimeEntry, participation: Participation?): Boolean =
        participation != null && (entry.billable ?: participation.billable)

    /** Cents earned for [durationMillis] at [centsPerHour], rounded to the nearest cent. */
    fun cents(durationMillis: Long, centsPerHour: Long): Long =
        (durationMillis * centsPerHour + MILLIS_PER_HOUR / 2) / MILLIS_PER_HOUR

    /** What [entry] earned; 0 if it isn't billable or no rate was set for its day. */
    fun earnedCents(entry: TimeEntry, participation: Participation?): Long {
        if (participation == null || !isBillable(entry, participation)) return 0
        val rate = rateOn(participation.rates, entry.date) ?: return 0
        return cents(entry.durationMillis, rate)
    }

    /**
     * [rates] with a new rate of [centsPerHour]. With [replaceAll] it becomes the only rate, for all time.
     * Otherwise it starts on [from] (`null` = since always) and earlier time keeps its rate: a raise.
     * A rate that started on the same day is replaced.
     */
    fun withRate(rates: List<HourlyRate>, centsPerHour: Long, from: LocalDate?, replaceAll: Boolean = false): List<HourlyRate> {
        if (replaceAll) return listOf(HourlyRate(null, centsPerHour))
        return sorted(rates.filter { it.from != from } + HourlyRate(from, centsPerHour))
    }

    /** [rates] without the one starting on [from]. */
    fun withoutRate(rates: List<HourlyRate>, from: LocalDate?): List<HourlyRate> = rates.filter { it.from != from }
}
