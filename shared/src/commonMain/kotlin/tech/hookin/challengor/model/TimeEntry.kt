package tech.hookin.challengor.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/**
 * A stretch of time tracked by [userId], from the timer or added by hand. It either counts for a task
 * of a challenge ([participationId] and [taskTemplateId]; only timed tasks ([TaskTemplate.timed]) turn
 * it into their logged amount) or for no challenge at all: an unassigned entry with just a [description].
 * It counts for [date] (the day it was started for), even if it ran past midnight.
 * Deletion is soft so the change can sync later.
 */
@Serializable
data class TimeEntry(
    val id: String,
    /** `null` for an unassigned entry, see [isAssigned]. */
    val participationId: String? = null,
    /** `null` for an unassigned entry; set together with [participationId]. */
    val taskTemplateId: String? = null,
    val date: LocalDate,
    /** Epoch millis; for manual entries the moment they were added. */
    val startedAt: Long,
    val durationMillis: Long,
    /** Added by hand instead of with the timer. */
    val manual: Boolean = false,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /** Who tracked it. Empty only in data stored before schema 6, which the migration fills in. */
    val userId: String = "",
    /** What was worked on, e.g. "Emails"; the title of unassigned entries, which have no task. */
    val description: String = "",
    /**
     * Only a length was logged (e.g. 30 minutes typed in), not when it was done; [startedAt] is just
     * the moment it was logged. Such time counts in the statistics but gets no slot in the calendar.
     */
    val untimed: Boolean = false,
    /**
     * Whether this time is billed: `null` follows the challenge's [Participation.billable],
     * `false` = switched off for just this entry, `true` = billable on its own (e.g. imported so).
     */
    val billable: Boolean? = null,
) {
    /** Counts for a task of a challenge, not just for the user. */
    val isAssigned: Boolean get() = participationId != null && taskTemplateId != null

    /**
     * It is known when this was done, so it has a place in the calendar. Minutes typed in before
     * [untimed] existed are told apart by ending after they were logged, which real times can't.
     */
    val hasTimeOfDay: Boolean get() = !untimed && !(manual && startedAt + durationMillis > updatedAt)
}

/**
 * A timer that is currently running, for a task of a challenge or, with both ids `null`, for no
 * challenge with just a [description]. Each user has at most one.
 */
@Serializable
data class RunningTimer(
    val participationId: String? = null,
    val taskTemplateId: String? = null,
    val date: LocalDate,
    val startedAt: Long,
    /** Who runs it. Empty only in data stored before schema 6, which the migration fills in. */
    val userId: String = "",
    val description: String = "",
) {
    /** Runs for a task of a challenge. */
    val isAssigned: Boolean get() = participationId != null && taskTemplateId != null
}

const val MILLIS_PER_MINUTE = 60_000L

/** Longest description of a time entry, e.g. what was typed into the tracker. */
const val MAX_ENTRY_DESCRIPTION_LENGTH = 80
