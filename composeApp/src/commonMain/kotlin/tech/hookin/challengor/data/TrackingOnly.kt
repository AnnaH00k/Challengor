package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import tech.hookin.challengor.domain.ONGOING_END
import tech.hookin.challengor.model.newId
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Timing

// Tracking-only challenges: long-term projects whose tasks are picked in the tracker, with no daily
// checklist. See Challenge.trackingOnly.

/** A project with no time tracked for this many days starts switched off in the tracker after an import. */
const val TRACKER_INACTIVE_DAYS = 60

/** Prefix of the ids of challenges made by the Clockify import. */
internal const val CLOCKIFY_CHALLENGE_PREFIX = "clockify-c-"

/** Whether [participation]'s challenge has a daily checklist, i.e. belongs on Today, in Moments and in the streak. */
fun LocalState.hasChecklist(participation: Participation): Boolean = challenge(participation.challengeId)?.trackingOnly != true

/**
 * Schema 7: challenges imported from Clockify before tracking-only challenges existed become tracking-only.
 * They turn open-ended (from their first day), their tasks lose the "never due" range they were given
 * to stay off Today, and projects with no time in the last [TRACKER_INACTIVE_DAYS] days start switched
 * off in the tracker.
 */
internal fun LocalState.withTrackingOnlyClockify(today: LocalDate): LocalState {
    val ids = challenges.filter { it.id.startsWith(CLOCKIFY_CHALLENGE_PREFIX) && !it.trackingOnly }.mapTo(HashSet()) { it.id }
    if (ids.isEmpty()) return this
    val participationIds = participations.filter { it.challengeId in ids }.mapTo(HashSet()) { it.id }
    val lastDay = timeEntries.filter { !it.deleted && it.participationId in participationIds }
        .groupBy { it.participationId }
        .mapValues { (_, entries) -> entries.maxOf { it.date } }
    val firstDay = participations.filter { it.id in participationIds }.groupBy { it.challengeId }
        .mapValues { (_, list) -> list.minOf { it.startDate } }
    return copy(
        challenges = challenges.map { challenge ->
            if (challenge.id !in ids) return@map challenge
            val start = firstDay[challenge.id] ?: (challenge.timing as? Timing.Fixed)?.startDate ?: today
            challenge.copy(trackingOnly = true, timing = Timing.Ongoing(start))
        },
        participations = participations.map { p ->
            if (p.id !in participationIds) return@map p
            val last = lastDay[p.id]
            p.copy(endDate = ONGOING_END, trackerHidden = last == null || last.daysUntil(today) > TRACKER_INACTIVE_DAYS)
        },
        tasks = tasks.map { task ->
            val from = task.activeFrom
            val until = task.activeUntil
            val neverActive = from != null && until != null && until < from
            if (task.challengeId in ids && neverActive) task.copy(activeFrom = null, activeUntil = null) else task
        },
    )
}

/** Runs of whitespace, collapsed to one space when names are compared (Clockify import, tracker). */
internal val SPACES = Regex("""\s+""")

/** A description as a project task's name: spaces collapsed, trimmed, as long as a title may be. */
internal fun projectTaskName(text: String): String = text.replace(SPACES, " ").trim().take(ImportLimits.MAX_TITLE_LENGTH)

/**
 * Finds the task of project [challengeId] named like [title] (ignoring case and extra spaces) or adds
 * it, and switches it back on in [userId]'s tracker if they had switched it off. Returns the changed
 * state and the task's id; `null` if [title] is blank or the challenge isn't a tracking-only project
 * (a new task would change a daily checklist).
 */
internal fun LocalState.withProjectTask(
    challengeId: String,
    userId: String,
    title: String,
    now: Long,
    newTaskId: (name: String) -> String = { newId() },
): Pair<LocalState, String>? {
    val name = projectTaskName(title)
    if (name.isEmpty() || challenge(challengeId)?.trackingOnly != true) return null
    val tasks = tasksOf(challengeId)
    val existing = tasks.find { projectTaskName(it.title).equals(name, ignoreCase = true) }
    val task = existing ?: TaskTemplate(
        id = newTaskId(name),
        challengeId = challengeId,
        dayIndex = null,
        title = name,
        position = (tasks.maxOfOrNull { it.position } ?: -1) + 1,
        updatedAt = now,
    )
    val updated = copy(
        tasks = if (existing == null) this.tasks + task else this.tasks,
        participations = participations.map {
            if (it.userId == userId && it.challengeId == challengeId && task.id in it.hiddenTaskIds) {
                it.copy(hiddenTaskIds = it.hiddenTaskIds - task.id, updatedAt = now)
            } else {
                it
            }
        },
    )
    return updated to task.id
}

/**
 * Schema 8: in a project an entry's description *is* its task. Entries and running timers of
 * tracking-only projects that still carry a description of their own move to the project's task of
 * that name (made if needed) and keep no separate description. Checklist challenges are left alone.
 * New tasks get ids from the project and the name ([schema8TaskId]), so every device makes the same ones.
 */
internal fun LocalState.withDescriptionsAsTasks(now: Long): LocalState {
    var state = this
    fun taskTitle(taskId: String?) = taskId?.let { state.index.tasksById[it]?.title }
    fun projectOf(participationId: String?) =
        participationId?.let { state.index.participationsById[it] }?.takeIf { state.challenge(it.challengeId)?.trackingOnly == true }

    val entryIds = timeEntries.filter { it.isAssigned && it.description.isNotBlank() && projectOf(it.participationId) != null }.map { it.id }
    for (id in entryIds) {
        val entry = state.timeEntries.first { it.id == id }
        val participation = projectOf(entry.participationId) ?: continue
        val sameName = projectTaskName(entry.description).equals(projectTaskName(taskTitle(entry.taskTemplateId).orEmpty()), ignoreCase = true)
        val (moved, taskId) = if (sameName) {
            state to (entry.taskTemplateId ?: continue)
        } else {
            state.withProjectTask(participation.challengeId, participation.userId, entry.description, now) { schema8TaskId(participation.challengeId, it) } ?: continue
        }
        state = moved.copy(timeEntries = moved.timeEntries.map { if (it.id == id) it.copy(taskTemplateId = taskId, description = "", updatedAt = now) else it })
    }
    for (timer in runningTimers.filter { it.isAssigned && it.description.isNotBlank() }) {
        val participation = projectOf(timer.participationId) ?: continue
        val sameName = projectTaskName(timer.description).equals(projectTaskName(taskTitle(timer.taskTemplateId).orEmpty()), ignoreCase = true)
        val (moved, taskId) = if (sameName) {
            state to (timer.taskTemplateId ?: continue)
        } else {
            state.withProjectTask(participation.challengeId, participation.userId, timer.description, now) { schema8TaskId(participation.challengeId, it) } ?: continue
        }
        state = moved.withRunningTimers(moved.runningTimers.map { if (it == timer) it.copy(taskTemplateId = taskId, description = "") else it }, now)
    }
    return state
}

/** The id of the task named [name] that the schema 8 step adds to project [challengeId]; the same on every device. */
internal fun schema8TaskId(challengeId: String, name: String): String = hashedId("t8", challengeId, name.lowercase())
