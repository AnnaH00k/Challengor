package tech.hookin.challengor.ui.screens.today.tracker

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.challengeColorsOf
import tech.hookin.challengor.data.canEditTimeEntry
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.runningTimerOf
import tech.hookin.challengor.data.tasksOf
import tech.hookin.challengor.data.timeEntriesOfUser
import tech.hookin.challengor.domain.StatsPeriod
import tech.hookin.challengor.domain.TimeLogDay
import tech.hookin.challengor.domain.canEditDay
import tech.hookin.challengor.domain.groupTimeLogByDay
import tech.hookin.challengor.domain.isActiveFrom
import tech.hookin.challengor.domain.planStart
import tech.hookin.challengor.domain.rangeContaining
import tech.hookin.challengor.domain.tasksForDay
import tech.hookin.challengor.domain.weekTotalMillis
import tech.hookin.challengor.domain.window
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.TimeEntry

/** Title shown for entries whose task was removed from its challenge. */
const val REMOVED_TASK_TITLE = "Removed task"

/** Title of an entry without a task that has no description either. */
const val NO_DESCRIPTION_TITLE = "No description"

/** How many days of entries the tracker shows at first; "Show older" adds as many again. */
const val TRACKER_DAYS_PAGE = 14

/**
 * A task of a challenge (the "project", in Clockify's words) that time can be tracked for.
 * [colorIndex] follows the same order as the time statistics.
 */
data class TrackerTask(
    val participationId: String,
    val challengeId: String,
    val challengeTitle: String,
    val taskId: String,
    val title: String,
    /** Only timed tasks turn the tracked time into their logged amount. */
    val timed: Boolean,
    val colorIndex: Int,
)

/** The running timer, with the task it runs for, or none ([task] `null`) and just a [description]. */
data class TrackerRunning(val task: TrackerTask?, val description: String, val date: LocalDate, val startedAt: Long) {
    val title: String get() = task?.title ?: description.ifBlank { NO_DESCRIPTION_TITLE }

    fun elapsedMillis(now: Long): Long = (now - startedAt).coerceAtLeast(0)
}

/** One row of the entries list. */
data class TrackerEntry(
    val entry: TimeEntry,
    /** `null` for time tracked without a challenge. */
    val task: TrackerTask?,
    /** It can still be edited or deleted. */
    val editable: Boolean,
    /** The same task (or description) can be started again today. */
    val canContinue: Boolean,
) {
    val endedAt: Long get() = entry.startedAt + entry.durationMillis

    val title: String get() = task?.title ?: entry.description.ifBlank { NO_DESCRIPTION_TITLE }
}

data class TrackerUiState(
    val today: LocalDate,
    val running: TrackerRunning? = null,
    /** Today's tasks over all active challenges: what the picker offers. */
    val tasks: List<TrackerTask> = emptyList(),
    /** Saved time of the current week (Monday to Sunday), without the running timer. */
    val weekSavedMillis: Long = 0,
    /** Days with entries, newest first, limited to the days shown. */
    val days: List<TimeLogDay<TrackerEntry>> = emptyList(),
    /** There are older days than the ones in [days]. */
    val hasMore: Boolean = false,
) {
    /** The week's total including the running timer, if it runs for a day of this week. */
    fun weekTotalMillis(now: Long): Long {
        val running = running?.takeIf { it.date in StatsPeriod.WEEK.rangeContaining(today) }
        return weekSavedMillis + (running?.elapsedMillis(now) ?: 0)
    }

    /** Tasks whose title contains [query], for the suggestions under the text field. */
    fun suggestionsFor(query: String, limit: Int = 6): List<TrackerTask> {
        val text = query.trim()
        if (text.isEmpty()) return emptyList()
        return tasks.filter { it.title.contains(text, ignoreCase = true) }.take(limit)
    }
}

/** Builds the tracker of [userId] at [now], showing the newest [dayLimit] days of entries. */
fun LocalState.trackerUiState(
    userId: String,
    today: LocalDate,
    now: Long,
    dayLimit: Int = TRACKER_DAYS_PAGE,
): TrackerUiState {
    val lookup = TrackerLookup(this, userId)
    val running = runningTimerOf(userId)?.let { timer ->
        val task = if (timer.isAssigned) lookup.taskOf(timer.participationId!!, timer.taskTemplateId!!) ?: return@let null else null
        TrackerRunning(task, timer.description, timer.date, timer.startedAt)
    }
    val entries = timeEntriesOfUser(userId).filter { !it.isAssigned || it.participationId in lookup.participations }
    val rows = entries.map { entry ->
        val task = if (entry.isAssigned) lookup.taskOf(entry.participationId!!, entry.taskTemplateId!!) else null
        val canContinue = if (task == null) {
            entry.description.isNotBlank()
        } else {
            val participation = lookup.participations.getValue(task.participationId)
            val template = tasks.find { it.id == task.taskId }
            canEditDay(participation, today, today) && template != null && !template.deleted && template.isActiveFrom(today)
        }
        TrackerEntry(
            entry = entry,
            task = task,
            editable = canEditTimeEntry(entry, userId, today, now),
            canContinue = canContinue,
        )
    }
    val days = groupTimeLogByDay(rows) { it.entry }
    return TrackerUiState(
        today = today,
        running = running,
        tasks = trackerTasksOn(userId, today, today),
        weekSavedMillis = weekTotalMillis(entries, today),
        days = days.take(dayLimit),
        hasMore = days.size > dayLimit,
    )
}

/**
 * The tasks [userId] can track time for on [date]: that day's tasks of every challenge they take part
 * in, each challenge in the order of the time statistics' colours.
 */
fun LocalState.trackerTasksOn(userId: String, date: LocalDate, today: LocalDate): List<TrackerTask> {
    val lookup = TrackerLookup(this, userId)
    return participations
        .filter { it.userId == userId && canEditDay(it, date, today) }
        .mapNotNull { participation -> challenge(participation.challengeId)?.takeIf { !it.personal }?.let { participation to it } }
        .sortedBy { lookup.orderOf(it.second.id) }
        .flatMap { (participation, challenge) ->
            if (date !in participation.window) return@flatMap emptyList()
            val dayIndex = challenge.timing.planStart(participation).daysUntil(date)
            val own = completions.filter { it.participationId == participation.id }
            tasksForDay(challenge.scheduleMode, tasksOf(challenge.id), dayIndex, date, own)
                .map { lookup.trackerTask(participation, it) }
        }
}

/** Resolves participations, challenges and tasks of one user for the tracker. */
internal class TrackerLookup(private val state: LocalState, userId: String) {
    val participations: Map<String, Participation> = state.participations
        .filter { it.userId == userId && state.challenge(it.challengeId) != null }
        .associateBy { it.id }

    // Challenges in the order they were joined.
    private val order: List<String> =
        participations.values.sortedBy { it.joinedAt }.map { it.challengeId }.distinct()

    // The same colours as in the time statistics and the calendar.
    private val colors: Map<String, Int> = state.challengeColorsOf(userId)

    fun orderOf(challengeId: String): Int = order.indexOf(challengeId).let { if (it >= 0) it else order.size }

    fun colorIndexOf(challengeId: String): Int = colors[challengeId] ?: 0

    fun trackerTask(participation: Participation, task: TaskTemplate?, taskId: String = task?.id.orEmpty()): TrackerTask {
        val challenge = state.challenge(participation.challengeId)
        return TrackerTask(
            participationId = participation.id,
            challengeId = participation.challengeId,
            challengeTitle = challenge?.title.orEmpty(),
            taskId = taskId,
            title = task?.title ?: REMOVED_TASK_TITLE,
            timed = task?.timed == true,
            colorIndex = colorIndexOf(participation.challengeId),
        )
    }

    fun taskOf(participationId: String, taskId: String): TrackerTask? {
        val participation = participations[participationId] ?: return null
        return trackerTask(participation, state.tasks.find { it.id == taskId }, taskId)
    }
}
