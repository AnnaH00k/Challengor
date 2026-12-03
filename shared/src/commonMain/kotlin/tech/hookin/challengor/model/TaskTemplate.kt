package tech.hookin.challengor.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

/** A task that belongs to a challenge. Participants tick it off per day via [TaskCompletion]. */
@Serializable
data class TaskTemplate(
    val id: String,
    val challengeId: String,
    /**
     * `null` = a repeating task, due by [recurrence]: every task of a [ScheduleMode.DAILY_REPEAT]
     * challenge, and the "Repeating tasks" of a [ScheduleMode.DAY_PLAN] one (on plan days only).
     * Otherwise the 0-based day of the challenge this task belongs to ([ScheduleMode.DAY_PLAN]).
     */
    val dayIndex: Int?,
    val title: String,
    /** Sort order within a day. */
    val position: Int,
    val updatedAt: Long,
    val deleted: Boolean = false,
    /**
     * Daily target of a measurable task, e.g. 1000 (words). `null` = a simple checkbox task.
     * Amounts count towards the challenge-wide goal, so a short day can be made up later.
     */
    val target: Int? = null,
    /** Unit of [target], e.g. "words" or "km". */
    val unit: String? = null,
    /**
     * A measurable task tracked with a timer: [target] is in minutes and the logged amount
     * is the total of the participant's [TimeEntry]s of that day.
     */
    val timed: Boolean = false,
    /**
     * How often a repeating task ([dayIndex] `null`) is due; `null` = every day.
     * Ignored for tasks of one plan day, see `tech.hookin.challengor.domain.isDueOn`.
     */
    val recurrence: Recurrence? = null,
    /** First day the task counts, e.g. the day a personal task was added. `null` = from the start. */
    val activeFrom: LocalDate? = null,
    /** Last day the task counts, e.g. the day before a personal task was removed. `null` = no end. */
    val activeUntil: LocalDate? = null,
    /**
     * A task of another challenge whose tracked time this task counts (e.g. a long-term project task
     * used in a 24-day challenge). Time is saved on that task; this one's day result follows it:
     * minutes if [timed], otherwise ticked once any time was tracked. Only for participants who are
     * also in that other challenge; for everyone else this is a normal task.
     */
    val linkedTaskId: String? = null,
    /**
     * Participants may choose which of their own other challenges or tasks count for this one
     * ([Participation.countedFrom]): time tracked there also fills this task's day result. Only for
     * [timed] tasks that aren't linked ([linkedTaskId]).
     */
    val ownSources: Boolean = false,
) {
    val isMeasurable: Boolean get() = target != null
}
