package tech.hookin.challengor.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import tech.hookin.challengor.domain.MAX_TIMED_TARGET_MINUTES
import tech.hookin.challengor.domain.ONGOING_END
import tech.hookin.challengor.domain.TIME_UNIT
import tech.hookin.challengor.domain.validate
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.model.newId

/**
 * How a personal task is measured: a checkbox ([None]), an amount per day, or time per day.
 * Same options as challenge tasks.
 */
sealed interface TaskMeasure {
    data object None : TaskMeasure

    /** E.g. 20 pages a day. */
    data class Amount(val target: Int, val unit: String) : TaskMeasure

    /** Tracked with the timer, [minutes] a day. */
    data class Time(val minutes: Int) : TaskMeasure
}

/**
 * A user's own everyday tasks, outside of any challenge. They live in one hidden challenge per user
 * ([Challenge.personal], open-ended, repeating daily) with an automatic participation, so completions,
 * time entries, the streak and its freezes work just like for challenges. The challenge is created
 * with the first task.
 */
class PersonalTaskRepository(
    private val store: LocalStore,
    private val clock: AppClock,
) {
    /**
     * Adds a task that counts from today on. Returns `null` if the title is blank or the rule or
     * measure is invalid. A `null` [recurrence] means every day.
     */
    fun addTask(
        userId: String,
        title: String,
        recurrence: Recurrence? = null,
        measure: TaskMeasure = TaskMeasure.None,
    ): TaskTemplate? {
        val clean = title.trim()
        if (clean.isEmpty() || recurrence?.validate() != null || measure.problem() != null) return null
        if (store.current.account(userId) == null) return null
        val (challenge, _) = ensurePersonalChallenge(userId)
        val now = clock.nowMillis()
        val position = (store.current.tasksOf(challenge.id).maxOfOrNull { it.position } ?: -1) + 1
        val task = TaskTemplate(
            id = newId(),
            challengeId = challenge.id,
            dayIndex = null,
            title = clean,
            position = position,
            updatedAt = now,
            recurrence = recurrence.normalized(),
            activeFrom = clock.today(),
        ).withMeasure(measure)
        store.update { it.copy(tasks = it.tasks + task) }
        return task
    }

    /**
     * Changes a personal task of [userId]. Entries already made for it are kept; a changed rule also
     * applies to earlier days. Returns `false` if the task isn't theirs or the input is invalid.
     */
    fun editTask(
        userId: String,
        taskId: String,
        title: String,
        recurrence: Recurrence?,
        measure: TaskMeasure = TaskMeasure.None,
    ): Boolean {
        val clean = title.trim()
        if (clean.isEmpty() || recurrence?.validate() != null || measure.problem() != null) return false
        val task = ownTask(userId, taskId) ?: return false
        val updated = task.copy(title = clean, recurrence = recurrence.normalized(), updatedAt = clock.nowMillis())
            .withMeasure(measure)
        store.update { state -> state.copy(tasks = state.tasks.map { if (it.id == taskId) updated else it }) }
        return true
    }

    /**
     * Removes a personal task from today on. Earlier days keep it, so the streak doesn't change
     * after the fact; a task added today is removed completely.
     */
    fun deleteTask(userId: String, taskId: String): Boolean {
        val task = ownTask(userId, taskId) ?: return false
        val today = clock.today()
        val yesterday = today.minus(1, DateTimeUnit.DAY)
        val now = clock.nowMillis()
        val ended = if ((task.activeFrom ?: LocalDate.fromEpochDays(0)) >= today) {
            task.copy(deleted = true, updatedAt = now)
        } else {
            task.copy(activeUntil = minOf(task.activeUntil ?: yesterday, yesterday), updatedAt = now)
        }
        store.update { state -> state.copy(tasks = state.tasks.map { if (it.id == taskId) ended else it }) }
        return true
    }

    /** The personal tasks of [userId] that still count today or later, in display order. */
    fun tasksOf(userId: String): List<TaskTemplate> = store.current.personalTasksOf(userId, clock.today())

    /** The hidden challenge and participation of [userId], created on first use. */
    fun ensurePersonalChallenge(userId: String): Pair<Challenge, Participation> {
        val state = store.current
        val today = clock.today()
        val now = clock.nowMillis()
        val challenge = state.personalChallengeOf(userId) ?: Challenge(
            id = newId(),
            creatorId = userId,
            title = PERSONAL_TITLE,
            description = "",
            topics = emptyList(),
            visibility = Visibility.LINK_ONLY,
            scheduleMode = ScheduleMode.DAILY_REPEAT,
            timing = Timing.Ongoing(today),
            createdAt = now,
            updatedAt = now,
            notesEnabled = false,
            photosEnabled = false,
            personal = true,
        )
        val participation = state.activeParticipation(challenge.id, userId) ?: Participation(
            id = newId(),
            challengeId = challenge.id,
            userId = userId,
            startDate = today,
            endDate = ONGOING_END,
            joinedAt = now,
            updatedAt = now,
        )
        store.update { current ->
            current.copy(
                challenges = if (current.challenges.any { it.id == challenge.id }) current.challenges else current.challenges + challenge,
                participations = if (current.participations.any { it.id == participation.id }) {
                    current.participations
                } else {
                    current.participations + participation
                },
            )
        }
        return challenge to participation
    }

    private fun ownTask(userId: String, taskId: String): TaskTemplate? {
        val state = store.current
        val challenge = state.personalChallengeOf(userId) ?: return null
        return state.tasksOf(challenge.id).find { it.id == taskId }
    }

    private fun TaskTemplate.withMeasure(measure: TaskMeasure): TaskTemplate = when (measure) {
        TaskMeasure.None -> copy(target = null, unit = null, timed = false)
        is TaskMeasure.Amount -> copy(target = measure.target, unit = measure.unit.trim(), timed = false)
        is TaskMeasure.Time -> copy(target = measure.minutes, unit = TIME_UNIT, timed = true)
    }

    private fun TaskMeasure.problem(): String? = when (this) {
        TaskMeasure.None -> null
        is TaskMeasure.Amount -> if (target <= 0 || unit.isBlank()) "Enter a positive target and a unit" else null
        is TaskMeasure.Time -> if (minutes !in 1..MAX_TIMED_TARGET_MINUTES) "A day only has 24 hours" else null
    }

    /** Every day is stored as no rule, like for challenge tasks. */
    private fun Recurrence?.normalized(): Recurrence? = if (this == Recurrence.Daily) null else this

    companion object {
        /** Name of the personal challenge, e.g. in the time statistics. */
        const val PERSONAL_TITLE = "Everyday"
    }
}
