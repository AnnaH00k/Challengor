package tech.hookin.challengor.ui.screens.today.tracker

import tech.hookin.challengor.data.tasksOf
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.challengeColorsOf
import tech.hookin.challengor.data.entryBillable
import tech.hookin.challengor.data.timeEntryProblem
import tech.hookin.challengor.ui.WhileShown
import tech.hookin.challengor.ui.uiStateOf

/**
 * The Today tab's tracker mode, Clockify-style: one timer for a task of today or for no challenge at
 * all (just a description), the week's total and the entries by day, which can be continued, edited,
 * assigned to a task or deleted. The running time is ticked by the screen (see [now]), so the state
 * only changes with the data.
 */
class TrackerViewModel(
    private val container: AppContainer,
    private val userId: String,
) : ViewModel() {
    private val weeks = MutableStateFlow(TRACKER_WEEKS_PAGE)

    val uiState = uiStateOf(
        combine(container.store.state, weeks) { state, shown -> state.trackerUiState(userId, container.clock.today(), now(), shown) },
        container.store.current.trackerUiState(userId, container.clock.today(), now(), weeks.value),
    )

    /** The tracker's switches; only followed while the "Manage tasks" sheet shows. */
    val switches = uiStateOf(container.store, WhileShown) { it.trackerSwitchesOf(userId) }

    fun now(): Long = container.clock.nowMillis()

    /** Switches a challenge off (or on) in the tracker; its tasks leave (or return to) the picker. */
    fun setChallengeHidden(challengeId: String, hidden: Boolean) =
        container.challenges.setTrackerHidden(userId, challengeId, hidden)

    /** Switches one task off (or on) in the tracker. */
    fun setTaskHidden(challengeId: String, taskId: String, hidden: Boolean) =
        container.challenges.setTaskHiddenInTracker(userId, challengeId, taskId, hidden)

    /** Starts the timer for [task] on today; stops any other running timer first. */
    fun start(task: TrackerTask): Boolean =
        container.challenges.startTimer(task.participationId, task.taskId, container.clock.today())

    /**
     * Starts the timer for [description] in a tracking-only [project]: on its task of that name, made
     * if it doesn't exist yet.
     */
    fun startInProject(project: TrackerProject, description: String): Boolean {
        val taskId = container.challenges.taskForDescription(project.participationId, description) ?: return false
        return container.challenges.startTimer(project.participationId, taskId, container.clock.today())
    }

    /**
     * Changes what the running timer runs for, keeping its start: a checklist [task], a [project]
     * (the [description] is its task, found or made) or, with neither, the [description] alone.
     */
    fun retarget(task: TrackerTask?, project: TrackerProject?, description: String): Boolean {
        val target = task ?: project?.let { projectTask(it, description) ?: return false }
        return container.challenges.retargetTimer(userId, target?.participationId, target?.taskId, description)
    }

    /** A project of that name (new or the user's own), switched on in the tracker; its challenge id. */
    fun addProject(name: String): String? = container.challenges.createProject(userId, name)?.id

    /** Starts a timer without a challenge for what the user typed; no task is created. */
    fun startUnassigned(description: String): Boolean =
        container.challenges.startUnassignedTimer(userId, description)

    fun stop() {
        container.challenges.stopTimer(userId)
    }

    /** Starts the entry's task, or its description without a challenge, again for today. */
    fun continueEntry(entry: TrackerEntry): Boolean =
        entry.task?.let(::start) ?: startUnassigned(entry.entry.description)

    fun deleteEntry(entryId: String) {
        container.challenges.deleteTimeEntry(entryId)
    }

    /** Whether an entry is billed; `null` hides the switch (its project isn't billed). */
    fun entryBillable(entryId: String): Boolean? = container.store.current.entryBillable(entryId)

    fun setEntryBillable(entryId: String, billable: Boolean) {
        container.challenges.setEntryBillable(userId, entryId, billable)
    }

    /** The projects an entry of [date] can be put in by its description. */
    fun projectsOn(date: LocalDate): List<TrackerProject> =
        container.store.current.trackerProjectsOn(userId, date, container.clock.today())

    /** The project's task for [description], made if needed; see [projectTask]. */
    fun projectTask(project: TrackerProject, description: String): TrackerTask? = container.projectTask(project, description)

    /** The tasks an entry of [date] can be assigned to. */
    fun tasksOn(date: LocalDate): List<TrackerTask> =
        container.store.current.trackerTasksOn(userId, date, container.clock.today())

    /** Why these times can't be saved, or `null`. */
    fun problemWith(startedAt: Long, durationMillis: Long): String? =
        if (durationMillis == 0L) "The end must be after the start" else timeEntryProblem(startedAt, durationMillis, now())

    /** Saves the changed entry, for [task] or for no task (`null`); `false` if it couldn't be saved. */
    fun updateEntry(entryId: String, task: TrackerTask?, description: String, date: LocalDate, startedAt: Long, durationMillis: Long): Boolean =
        container.challenges.updateTimeEntry(
            userId = userId,
            entryId = entryId,
            startedAt = startedAt,
            durationMillis = durationMillis,
            taskTemplateId = task?.taskId,
            participationId = task?.participationId,
            date = date,
            unassign = task == null,
            description = description,
        ) != null

    fun addManualEntry(task: TrackerTask?, description: String, date: LocalDate, startedAt: Long, durationMillis: Long): Boolean =
        container.challenges.addManualEntry(
            userId, task?.participationId, task?.taskId, date, startedAt, durationMillis, description,
        ) != null

    /** What the settings sheet of an entry of [task] shows, read fresh from the store. */
    fun settingsOf(task: TrackerTask): EntrySettings? {
        val state = container.store.current
        val challenge = state.challenge(task.challengeId) ?: return null
        val template = state.tasks.find { it.id == task.taskId && !it.deleted }
        return EntrySettings(
            challengeId = challenge.id,
            challengeTitle = challenge.title,
            taskId = task.taskId,
            taskTitle = template?.title,
            trackingOnly = challenge.trackingOnly,
            canRename = challenge.creatorId == userId && !challenge.personal,
            pickedColor = state.participations
                .filter { it.userId == userId && it.challengeId == challenge.id && it.colorIndex != null }
                .maxByOrNull { it.joinedAt }?.colorIndex,
            colorIndex = state.challengeColorsOf(userId)[challenge.id] ?: 0,
        )
    }

    fun renameChallenge(challengeId: String, title: String): Boolean = container.challenges.renameChallenge(userId, challengeId, title)

    fun renameTask(taskId: String, title: String): Boolean = container.challenges.renameTask(userId, taskId, title)

    /** The user's own colour for a challenge: a palette index, a custom ARGB colour (negative) or `null` = automatic. */
    fun setColor(challengeId: String, colorIndex: Int?) = container.challenges.setColor(userId, challengeId, colorIndex)

    /** Shows two more weeks of older entries. */
    fun showOlder() = weeks.update { it + TRACKER_WEEKS_PAGE }
}

/**
 * The task of [project] that [description] stands for, made if it doesn't exist yet, for saving an
 * entry there; `null` if the description is blank or the project can't take time any more.
 */
internal fun AppContainer.projectTask(project: TrackerProject, description: String): TrackerTask? {
    val taskId = challenges.taskForDescription(project.participationId, description) ?: return null
    val title = store.current.tasksOf(project.challengeId).find { it.id == taskId }?.title ?: description.trim()
    return TrackerTask(
        participationId = project.participationId,
        challengeId = project.challengeId,
        challengeTitle = project.title,
        taskId = taskId,
        title = title,
        timed = false,
        colorIndex = project.colorIndex,
        trackingOnly = true,
    )
}
