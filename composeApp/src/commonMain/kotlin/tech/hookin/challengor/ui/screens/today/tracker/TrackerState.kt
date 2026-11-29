package tech.hookin.challengor.ui.screens.today.tracker

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.TaskMeasure
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.personalParticipationOf
import tech.hookin.challengor.data.runningTimerOf
import tech.hookin.challengor.data.tasksOf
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

/** How many days of entries the tracker shows at first; "Show older" adds as many again. */
const val TRACKER_DAYS_PAGE = 14

/**
 * A task that time can be tracked for: one of a challenge (the "project", in Clockify's words)
 * or one of the user's everyday tasks. [colorIndex] follows the same order as the time statistics.
 */
data class TrackerTask(
    val participationId: String,
    val challengeId: String,
    val challengeTitle: String,
    val taskId: String,
    val title: String,
    /** Only timed tasks turn the tracked time into their logged amount. */
    val timed: Boolean,
    val personal: Boolean,
    val colorIndex: Int,
)

/** The running timer, with the task it runs for. */
data class TrackerRunning(val task: TrackerTask, val date: LocalDate, val startedAt: Long) {
    fun elapsedMillis(now: Long): Long = (now - startedAt).coerceAtLeast(0)
}

/** One row of the entries list. */
data class TrackerEntry(
    val entry: TimeEntry,
    val task: TrackerTask,
    /** Its day can still be changed, so it can be edited or deleted. */
    val editable: Boolean,
    /** The same task can be started again today. */
    val canContinue: Boolean,
) {
    val endedAt: Long get() = entry.startedAt + entry.durationMillis
}

data class TrackerUiState(
    val today: LocalDate,
    val running: TrackerRunning? = null,
    /** Today's tasks over all active challenges, then the everyday tasks: what the picker offers. */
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

    /** The task titled exactly [title] (ignoring case and outer spaces), if there is one. */
    fun exactMatch(title: String): TrackerTask? = tasks.firstOrNull { it.title.equals(title.trim(), ignoreCase = true) }
}

/** Builds the tracker of [userId], showing the newest [dayLimit] days of entries. */
fun LocalState.trackerUiState(userId: String, today: LocalDate, dayLimit: Int = TRACKER_DAYS_PAGE): TrackerUiState {
    val lookup = TrackerLookup(this, userId)
    val running = runningTimerOf(userId)?.let { timer ->
        lookup.taskOf(timer.participationId, timer.taskTemplateId)?.let { TrackerRunning(it, timer.date, timer.startedAt) }
    }
    val entries = timeEntries.filter { !it.deleted && it.participationId in lookup.participations }
    val rows = entries.mapNotNull { entry ->
        val participation = lookup.participations.getValue(entry.participationId)
        val task = lookup.taskOf(entry.participationId, entry.taskTemplateId) ?: return@mapNotNull null
        val template = tasks.find { it.id == entry.taskTemplateId }
        TrackerEntry(
            entry = entry,
            task = task,
            editable = canEditDay(participation, entry.date, today),
            canContinue = canEditDay(participation, today, today) &&
                template != null && !template.deleted && template.isActiveFrom(today),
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
 * in, then their everyday tasks, each challenge in the order of the time statistics' colours.
 */
fun LocalState.trackerTasksOn(userId: String, date: LocalDate, today: LocalDate): List<TrackerTask> {
    val lookup = TrackerLookup(this, userId)
    return participations
        .filter { it.userId == userId && canEditDay(it, date, today) }
        .mapNotNull { participation -> challenge(participation.challengeId)?.let { participation to it } }
        .sortedWith(compareBy({ it.second.personal }, { lookup.colorIndexOf(it.second.id) }))
        .flatMap { (participation, challenge) ->
            if (date !in participation.window) return@flatMap emptyList()
            val dayIndex = challenge.timing.planStart(participation).daysUntil(date)
            val own = completions.filter { it.participationId == participation.id }
            tasksForDay(challenge.scheduleMode, tasksOf(challenge.id), dayIndex, date, own)
                .map { lookup.trackerTask(participation, it) }
        }
}

/** Resolves participations, challenges and tasks of one user for the tracker. */
private class TrackerLookup(private val state: LocalState, userId: String) {
    val participations: Map<String, Participation> = state.participations
        .filter { it.userId == userId && state.challenge(it.challengeId) != null }
        .associateBy { it.id }

    // Same order as TimeStatsViewModel, so a challenge has the same colour in both places.
    private val colorOrder: List<String> =
        participations.values.sortedBy { it.joinedAt }.map { it.challengeId }.distinct()

    fun colorIndexOf(challengeId: String): Int = colorOrder.indexOf(challengeId).let { if (it >= 0) it else colorOrder.size }

    fun trackerTask(participation: Participation, task: TaskTemplate?, taskId: String = task?.id.orEmpty()): TrackerTask {
        val challenge = state.challenge(participation.challengeId)
        return TrackerTask(
            participationId = participation.id,
            challengeId = participation.challengeId,
            challengeTitle = challenge?.title.orEmpty(),
            taskId = taskId,
            title = task?.title ?: REMOVED_TASK_TITLE,
            timed = task?.timed == true,
            personal = challenge?.personal == true,
            colorIndex = colorIndexOf(participation.challengeId),
        )
    }

    fun taskOf(participationId: String, taskId: String): TrackerTask? {
        val participation = participations[participationId] ?: return null
        return trackerTask(participation, state.tasks.find { it.id == taskId }, taskId)
    }
}

/**
 * Starts the timer for what the user typed into "What are you working on?": today's task with exactly
 * that title, or else a new everyday task (every day, a simple checkbox) created for it.
 * Returns the task that runs now, or `null` if [title] is blank or the timer couldn't start.
 */
fun AppContainer.startTrackingByTitle(userId: String, title: String): TrackerTask? {
    val clean = title.trim()
    if (clean.isEmpty()) return null
    val today = clock.today()
    val existing = store.current.trackerTasksOn(userId, today, today).firstOrNull { it.title.equals(clean, ignoreCase = true) }
    val task = existing ?: run {
        val created = personalTasks.addTask(userId, clean, recurrence = null, measure = TaskMeasure.None) ?: return null
        val participation = store.current.personalParticipationOf(userId) ?: return null
        TrackerLookup(store.current, userId).trackerTask(participation, created)
    }
    return if (challenges.startTimer(task.participationId, task.taskId, today)) task else null
}
