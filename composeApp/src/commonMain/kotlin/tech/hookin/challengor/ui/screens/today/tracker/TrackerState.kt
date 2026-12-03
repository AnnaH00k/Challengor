package tech.hookin.challengor.ui.screens.today.tracker

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.challengeColorsOf
import tech.hookin.challengor.data.canDeleteTimeEntry
import tech.hookin.challengor.data.canEditTimeEntry
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.latestParticipationsOf
import tech.hookin.challengor.data.runningTimerOf
import tech.hookin.challengor.data.tasksOf
import tech.hookin.challengor.data.trackTargetOf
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

/** How many weeks of entries the tracker shows at first; "Show 2 more weeks" adds as many again. */
const val TRACKER_WEEKS_PAGE = 2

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
    /** A task of a tracking-only project: its name is the entry's description and can be typed. */
    val trackingOnly: Boolean = false,
) {
    /** The project this task belongs to, if it is a project's task. */
    val project: TrackerProject? get() = if (trackingOnly) TrackerProject(participationId, challengeId, challengeTitle, colorIndex) else null
}

/** The task or its challenge contains [query], ignoring case. */
fun TrackerTask.matches(query: String): Boolean =
    title.contains(query, ignoreCase = true) || challengeTitle.contains(query, ignoreCase = true)

/**
 * A tracking-only project (e.g. "Minijob") that a typed description can be tracked in: the description
 * becomes one of its tasks, like Clockify's description within a project.
 */
data class TrackerProject(val participationId: String, val challengeId: String, val title: String, val colorIndex: Int)

/**
 * [userId]'s tracking-only projects that time of [date] can go to (switched on in the tracker), the
 * most recently used first. [entries] are the user's time entries, for that order.
 */
fun LocalState.trackerProjectsOn(
    userId: String,
    date: LocalDate,
    today: LocalDate,
    entries: List<TimeEntry> = timeEntriesOfUser(userId),
    lookup: TrackerLookup = TrackerLookup(this, userId),
): List<TrackerProject> {
    val lastUsed = HashMap<String, Long>()
    for (entry in entries) {
        val challengeId = lookup.participations[entry.participationId]?.challengeId ?: continue
        if (entry.startedAt > (lastUsed[challengeId] ?: Long.MIN_VALUE)) lastUsed[challengeId] = entry.startedAt
    }
    return latestParticipationsOf(userId)
        .filter { !it.left && !it.trackerHidden && canEditDay(it, date, today) }
        .mapNotNull { p ->
            challenge(p.challengeId)?.takeIf { it.trackingOnly }
                ?.let { TrackerProject(p.id, it.id, it.title, lookup.colorIndexOf(it.id)) }
        }
        .sortedWith(compareByDescending<TrackerProject> { lastUsed[it.challengeId] ?: Long.MIN_VALUE }.thenBy { it.title.lowercase() })
}

/** How many recently tracked tasks the picker shows on top. */
const val RECENT_TASKS = 5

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
    /** It can still be edited (its day isn't locked). */
    val editable: Boolean,
    /** The same task (or description) can be started again today. */
    val canContinue: Boolean,
    /** It can be deleted: any finished entry of the user's own, also of an ended challenge. */
    val deletable: Boolean = editable,
) {
    val endedAt: Long get() = entry.startedAt + entry.durationMillis

    val title: String get() = task?.title ?: entry.description.ifBlank { NO_DESCRIPTION_TITLE }
}

/**
 * The entries of one day that are for the same task (or, without a challenge, the same description),
 * shown as one row that opens to the single entries, like Clockify. [entries] are newest first.
 */
data class TrackerGroup(val key: String, val entries: List<TrackerEntry>) {
    /** The newest entry, which stands for the group. */
    val latest: TrackerEntry get() = entries.first()
    val task: TrackerTask? get() = latest.task
    val title: String get() = latest.title
    val count: Int get() = entries.size
    val totalMillis: Long get() = entries.sumOf { it.entry.durationMillis }
    val startedAt: Long get() = entries.minOf { it.entry.startedAt }
    val endedAt: Long get() = entries.maxOf { it.endedAt }

    /** Every entry has a time of day, so a first start and a last end can be shown. */
    val hasTimeOfDay: Boolean get() = entries.all { it.entry.hasTimeOfDay }
}

/** Puts a day's [items] together by task (or description), in the order of each group's newest entry. */
fun groupEntries(items: List<TrackerEntry>): List<TrackerGroup> =
    items.groupBy { row ->
        val task = row.task
        if (task != null) "task:${task.participationId}:${task.taskId}" else "text:${row.entry.description.trim().lowercase()}"
    }.map { (key, rows) -> TrackerGroup(key, rows) }

data class TrackerUiState(
    val today: LocalDate,
    val running: TrackerRunning? = null,
    /** Today's tasks over all active challenges: what the picker offers. */
    val tasks: List<TrackerTask> = emptyList(),
    /** Up to [RECENT_TASKS] of [tasks], most recently tracked first. */
    val recent: List<TrackerTask> = emptyList(),
    /** Tracking-only projects a typed description can be tracked in, most recently used first. */
    val projects: List<TrackerProject> = emptyList(),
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

    /**
     * Tasks whose title or challenge contains [query], for the suggestions under the text field; only
     * those of [challengeId] (a chosen project) if given, matched by title then.
     */
    fun suggestionsFor(query: String, limit: Int = 6, challengeId: String? = null): List<TrackerTask> {
        val text = query.trim()
        if (text.isEmpty()) return emptyList()
        return tasks.asSequence()
            .filter { if (challengeId == null) it.matches(text) else it.challengeId == challengeId && it.title.contains(text, ignoreCase = true) }
            .take(limit)
            .toList()
    }
}

/** Builds the tracker of [userId] at [now], showing the entries of the last [weeks] weeks (up to today). */
fun LocalState.trackerUiState(
    userId: String,
    today: LocalDate,
    now: Long,
    weeks: Int = TRACKER_WEEKS_PAGE,
): TrackerUiState {
    val lookup = TrackerLookup(this, userId)
    val running = runningTimerOf(userId)?.let { timer ->
        val pid = timer.participationId
        val taskId = timer.taskTemplateId
        val task = if (pid != null && taskId != null) lookup.taskOf(pid, taskId) ?: return@let null else null
        TrackerRunning(task, timer.description, timer.date, timer.startedAt)
    }
    val entries = timeEntriesOfUser(userId).filter { !it.isAssigned || it.participationId in lookup.participations }
    // Only the shown weeks get rows: a long history (e.g. imported from Clockify) mustn't be built every time.
    val firstShown = today.minus(weeks * 7 - 1, DateTimeUnit.DAY)
    val rows = entries.filter { it.date >= firstShown }.map { entry ->
        val pid = entry.participationId
        val taskId = entry.taskTemplateId
        val task = if (pid != null && taskId != null) lookup.taskOf(pid, taskId) else null
        val canContinue = if (task == null) {
            entry.description.isNotBlank()
        } else {
            val participation = lookup.participations.getValue(task.participationId)
            val template = lookup.task(task.taskId)
            canEditDay(participation, today, today) && template != null && !template.deleted && template.isActiveFrom(today)
        }
        TrackerEntry(
            entry = entry,
            task = task,
            editable = canEditTimeEntry(entry, userId, today, now),
            canContinue = canContinue,
            deletable = canDeleteTimeEntry(entry, userId, now),
        )
    }
    val tasks = trackerTasksOn(userId, today, today, lookup)
    val pickable = tasks.associateBy { it.participationId to it.taskId }
    val recent = entries.asSequence()
        .filter { it.isAssigned }
        .sortedByDescending { it.startedAt }
        .mapNotNull { pickable[it.participationId to it.taskTemplateId] }
        .distinct()
        .take(RECENT_TASKS)
        .toList()
    val projects = trackerProjectsOn(userId, today, today, entries, lookup)
    return TrackerUiState(
        today = today,
        running = running,
        tasks = tasks,
        recent = recent,
        projects = projects,
        weekSavedMillis = weekTotalMillis(entries, today),
        days = groupTimeLogByDay(rows) { it.entry },
        hasMore = entries.any { it.date < firstShown },
    )
}

/**
 * The tasks [userId] can track time for on [date]: that day's tasks of every challenge they take part
 * in, and every task of their tracking-only projects, each challenge in the order of the time
 * statistics' colours. Challenges and tasks the user switched off in the tracker are left out.
 */
fun LocalState.trackerTasksOn(
    userId: String,
    date: LocalDate,
    today: LocalDate,
    lookup: TrackerLookup = TrackerLookup(this, userId),
): List<TrackerTask> {
    return participations
        .filter { it.userId == userId && !it.trackerHidden && canEditDay(it, date, today) }
        .mapNotNull { participation -> challenge(participation.challengeId)?.takeIf { !it.personal }?.let { participation to it } }
        .sortedBy { lookup.orderOf(it.second.id) }
        .flatMap { (participation, challenge) ->
            if (date !in participation.window) return@flatMap emptyList()
            val tasks = if (challenge.trackingOnly) {
                // A project's tasks are never "due": all of them can be tracked any day.
                tasksOf(challenge.id).sortedBy { it.position }
            } else {
                val dayIndex = challenge.timing.planStart(participation).daysUntil(date)
                val own = index.completionsByParticipation[participation.id].orEmpty()
                tasksForDay(challenge.scheduleMode, tasksOf(challenge.id), dayIndex, date, own)
            }
            tasks
                .filter { it.id !in participation.hiddenTaskIds }
                // A task linked to one of another challenge is tracked there, so it's listed only once.
                .filter { trackTargetOf(participation.id, it.id).taskId == it.id }
                .map { lookup.trackerTask(participation, it) }
        }
}

/** One challenge in the tracker's "Manage tasks" list, with its switch and its tasks' switches. */
data class TrackerSwitchGroup(
    val challengeId: String,
    val title: String,
    val colorIndex: Int,
    val trackingOnly: Boolean,
    /** The whole challenge is switched off in the tracker. */
    val hidden: Boolean,
    val tasks: List<TrackerSwitchTask>,
)

data class TrackerSwitchTask(val taskId: String, val title: String, val hidden: Boolean)

/**
 * Every challenge [userId] takes part in (not left), with the switches of the tracker: switched-on
 * challenges first, each group sorted by title.
 */
fun LocalState.trackerSwitchesOf(userId: String): List<TrackerSwitchGroup> {
    val colors = challengeColorsOf(userId)
    return latestParticipationsOf(userId)
        .filter { !it.left }
        .mapNotNull { participation ->
            val challenge = challenge(participation.challengeId)?.takeIf { !it.personal } ?: return@mapNotNull null
            TrackerSwitchGroup(
                challengeId = challenge.id,
                title = challenge.title,
                colorIndex = colors[challenge.id] ?: 0,
                trackingOnly = challenge.trackingOnly,
                hidden = participation.trackerHidden,
                tasks = tasksOf(challenge.id).sortedBy { it.position }
                    .filter { trackTargetOf(participation.id, it.id).taskId == it.id }
                    .map { TrackerSwitchTask(it.id, it.title, it.id in participation.hiddenTaskIds) },
            )
        }
        .sortedWith(compareBy({ it.hidden }, { it.title.lowercase() }))
}

/** Resolves participations, challenges and tasks of one user for the tracker; build it once per state. */
class TrackerLookup(private val state: LocalState, userId: String) {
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
            trackingOnly = challenge?.trackingOnly == true,
        )
    }

    private val tasksById: Map<String, TaskTemplate> by lazy { state.tasks.associateBy { it.id } }

    fun task(taskId: String): TaskTemplate? = tasksById[taskId]

    fun taskOf(participationId: String, taskId: String): TrackerTask? {
        val participation = participations[participationId] ?: return null
        return trackerTask(participation, tasksById[taskId], taskId)
    }
}
