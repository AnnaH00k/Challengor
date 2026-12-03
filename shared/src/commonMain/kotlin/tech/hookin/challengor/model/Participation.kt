package tech.hookin.challengor.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** A user taking part in a challenge, within their own date window (both dates inclusive). */
@Serializable
data class Participation(
    val id: String,
    val challengeId: String,
    val userId: String,
    val startDate: LocalDate,
    val endDate: LocalDate,
    val joinedAt: Long,
    val updatedAt: Long,
    val left: Boolean = false,
    /** How missed work is carried over to later days. Off by default, so days stand on their own. */
    val catchUp: CatchUpMode = CatchUpMode.OFF,
    /** The participant's own reminders for this challenge. Off by default; the morning overview covers all challenges. */
    val reminders: ReminderSettings = ReminderSettings(),
    /** The participant's own colour for this challenge, an index into the app's challenge palette; `null` = automatic. */
    val colorIndex: Int? = null,
    /** The participant switched the challenge off in the tracker: its tasks aren't offered there. Its time still counts. */
    val trackerHidden: Boolean = false,
    /** Tasks the participant switched off in the tracker, by id. Their time still counts. */
    val hiddenTaskIds: Set<String> = emptySet(),
    /**
     * What counts for a task of this challenge that allows it ([TaskTemplate.ownSources]), by that
     * task's id: the participant's own other challenges and tasks whose tracked time also fills it.
     */
    val countedFrom: Map<String, CountedSources> = emptyMap(),
    /** The participant bills their time on this challenge: its entries are billable unless switched off one by one. */
    val billable: Boolean = false,
    /** The participant's hourly rates, each valid from its day on; see `Earnings`. Kept when billing is switched off. */
    val rates: List<HourlyRate> = emptyList(),
)

/**
 * An hourly rate in cents of the app's currency, valid from [from] until the next rate starts.
 * `null` [from] = since always. A raise is a new rate from a later day, so past time keeps its old rate.
 */
@Serializable
data class HourlyRate(
    val from: LocalDate? = null,
    val centsPerHour: Long,
)

/**
 * The participant's own challenges (all their tasks) and single tasks whose tracked time counts for a
 * task of another challenge. The time stays saved where it was tracked, so it is never counted twice.
 */
@Serializable
data class CountedSources(
    val challengeIds: Set<String> = emptySet(),
    val taskIds: Set<String> = emptySet(),
) {
    val isEmpty: Boolean get() = challengeIds.isEmpty() && taskIds.isEmpty()
}

/**
 * When to remind a participant of one challenge's open tasks.
 *
 * @property minutesOfDay Local times as minutes after midnight, e.g. 8 * 60 for 08:00.
 * @property weekdays ISO day numbers (1 = Monday … 7 = Sunday) on which to remind.
 */
@Serializable
data class ReminderSettings(
    val enabled: Boolean = false,
    val minutesOfDay: List<Int> = listOf(DEFAULT_REMINDER_MINUTE),
    val weekdays: Set<Int> = ALL_WEEKDAYS,
) {
    /** Times sorted, duplicates and invalid ones removed, at most [MAX_REMINDERS_PER_DAY]. */
    fun normalized(): ReminderSettings = copy(
        minutesOfDay = minutesOfDay.filter { it in 0 until MINUTES_PER_DAY }.distinct().sorted().take(MAX_REMINDERS_PER_DAY),
        weekdays = weekdays.filterTo(mutableSetOf()) { it in 1..7 },
    )

    companion object {
        const val DEFAULT_REMINDER_MINUTE = 18 * 60
        const val MAX_REMINDERS_PER_DAY = 4
        const val MINUTES_PER_DAY = 24 * 60
        val ALL_WEEKDAYS: Set<Int> = (1..7).toSet()
    }
}
