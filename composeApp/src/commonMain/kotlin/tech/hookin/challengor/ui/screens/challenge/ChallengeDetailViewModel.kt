package tech.hookin.challengor.ui.screens.challenge

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.challengeColorsOf
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.SampleData
import tech.hookin.challengor.data.account
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.isOpenToJoin
import tech.hookin.challengor.data.tasksOf
import tech.hookin.challengor.domain.window
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.CatchUpMode
import tech.hookin.challengor.model.ReminderSettings
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.UserProfile
import tech.hookin.challengor.ui.components.diary.DiaryActions
import tech.hookin.challengor.ui.components.diary.DiaryDay
import tech.hookin.challengor.ui.components.diary.DiaryTimelapse
import tech.hookin.challengor.data.framesOf
import tech.hookin.challengor.data.timelapsesOf
import tech.hookin.challengor.data.workTimelapsesOf
import tech.hookin.challengor.ui.components.worklapse.WorkLapseItem
import tech.hookin.challengor.ui.components.diary.Journey
import tech.hookin.challengor.ui.components.diary.diaryActionsFor
import tech.hookin.challengor.ui.components.diary.diaryOf
import tech.hookin.challengor.ui.components.diary.journeyOf
import tech.hookin.challengor.ui.screens.today.DayChecklist
import tech.hookin.challengor.ui.screens.today.TimerActions
import tech.hookin.challengor.ui.screens.today.checklistFor
import tech.hookin.challengor.ui.screens.today.timerActionsFor
import tech.hookin.challengor.ui.uiStateOf

data class ChallengeDetailUiState(
    val today: LocalDate,
    val challenge: Challenge? = null,
    val creator: UserProfile? = null,
    val isCreator: Boolean = false,
    val participants: List<UserProfile> = emptyList(),
    /** Daily tasks under key `null`, day-plan tasks under their day index. */
    val tasksByDay: Map<Int?, List<TaskTemplate>> = emptyMap(),
    val canJoin: Boolean = false,
    /** Pre-made challenge that comes with the app; joining it costs one short video ad. */
    val isSample: Boolean = false,
    /** Set when the viewer takes part: the checklist of [selectedDay] incl. overall progress. */
    val checklist: DayChecklist? = null,
    /** The viewer's diary of this challenge: days with a note or photo, newest first. */
    val diary: List<DiaryDay> = emptyList(),
    /** All the viewer's photos of this challenge, oldest first; empty unless they take part. */
    val journey: Journey = Journey(),
    /** The viewer's timelapses of this challenge, newest first. */
    val timelapses: List<DiaryTimelapse> = emptyList(),
    /** The viewer's work timelapses of this challenge, newest first. */
    val workLapses: List<WorkLapseItem> = emptyList(),
    /** The challenge's colour for the viewer: [pickedColor] or the automatic one. */
    val colorIndex: Int = 0,
    /** The colour the viewer picked themselves; `null` = automatic. */
    val pickedColor: Int? = null,
    /** Set for a tracking-only project the viewer takes part in, instead of [checklist]. */
    val tracking: TrackingProject? = null,
) {
    /** The challenge has a task tracked with a timer, so it has time statistics. */
    val hasTimedTasks: Boolean get() = tracking != null || tasksByDay.values.any { tasks -> tasks.any { it.timed && it.isMeasurable } }
}

/** A tracking-only project as the viewer sees it: the tracker switches and the time per task. */
data class TrackingProject(
    /** Its tasks are offered in the tracker. */
    val inTracker: Boolean,
    val totalMillis: Long,
    val tasks: List<TrackingProjectTask>,
)

data class TrackingProjectTask(val id: String, val title: String, val hidden: Boolean, val trackedMillis: Long)

class ChallengeDetailViewModel(
    private val container: AppContainer,
    private val challengeId: String,
    private val userId: String,
) : ViewModel() {
    private val selectedDay = MutableStateFlow<LocalDate?>(null)

    val uiState = uiStateOf(
        combine(container.store.state, selectedDay, ::build),
        build(container.store.current, null),
    )

    fun selectDay(date: LocalDate) {
        selectedDay.value = date
    }

    fun join() {
        container.challenges.join(challengeId, userId)
        selectedDay.value = null
    }

    fun leave() = container.challenges.leave(challengeId, userId)

    fun setCatchUp(mode: CatchUpMode) {
        val checklist = uiState.value.checklist ?: return
        container.challenges.setCatchUp(checklist.participation.id, mode)
    }

    /** Switches the project (or one of its tasks) off or on in the viewer's tracker. */
    fun setInTracker(on: Boolean) = container.challenges.setTrackerHidden(userId, challengeId, hidden = !on)

    fun setTaskInTracker(taskId: String, on: Boolean) =
        container.challenges.setTaskHiddenInTracker(userId, challengeId, taskId, hidden = !on)

    /** The viewer's own colour for this challenge; `null` goes back to the automatic one. */
    fun setColor(colorIndex: Int?) {
        container.challenges.setColor(userId, challengeId, colorIndex)
    }

    fun setReminders(reminders: ReminderSettings) {
        val checklist = uiState.value.checklist ?: return
        container.challenges.setReminders(checklist.participation.id, reminders)
    }

    /** Starts over with a fresh window from today. Returns `false` if the challenge can't be joined anymore. */
    fun restart(): Boolean {
        val restarted = container.challenges.restart(challengeId, userId) != null
        if (restarted) selectedDay.value = null
        return restarted
    }

    fun setDone(taskId: String, done: Boolean) {
        val checklist = uiState.value.checklist ?: return
        container.challenges.setTaskDone(checklist.participation.id, taskId, checklist.date, done)
    }

    fun logAmount(taskId: String, amount: Int) {
        val checklist = uiState.value.checklist ?: return
        container.challenges.logAmount(checklist.participation.id, taskId, checklist.date, amount)
    }

    fun timerActions(checklist: DayChecklist): TimerActions =
        timerActionsFor(container, userId, checklist.participation.id, checklist.date)

    /** Note and photos of the selected day; `null` while it can't be edited. */
    fun diaryActions(checklist: DayChecklist): DiaryActions? =
        if (checklist.editable) diaryActionsFor(container, viewModelScope, checklist.participation.id, checklist.date) else null

    fun deletePhoto(photoId: String) {
        viewModelScope.launch { container.diary.deletePhoto(photoId) }
    }

    /** Returns `true` if the challenge was deleted. */
    fun delete(): Boolean = container.challenges.delete(challengeId, userId)

    private fun trackingProjectOf(state: LocalState, participation: Participation): TrackingProject {
        val mine = state.participations.filter { it.userId == userId && it.challengeId == challengeId }.mapTo(HashSet()) { it.id }
        val byTask = state.timeEntries.filter { !it.deleted && it.participationId in mine }
            .groupBy { it.taskTemplateId }
            .mapValues { (_, entries) -> entries.sumOf { it.durationMillis } }
        return TrackingProject(
            inTracker = !participation.trackerHidden,
            totalMillis = byTask.values.sum(),
            tasks = state.tasksOf(challengeId).sortedBy { it.position }.map {
                TrackingProjectTask(it.id, it.title, it.id in participation.hiddenTaskIds, byTask[it.id] ?: 0L)
            },
        )
    }

    private fun build(state: LocalState, selected: LocalDate?): ChallengeDetailUiState {
        val today = container.clock.today()
        val challenge = state.challenge(challengeId) ?: return ChallengeDetailUiState(today)
        val participation = state.activeParticipation(challengeId, userId)
        val participantIds = state.participations
            .filter { it.challengeId == challengeId && !it.left }
            .map { it.userId }
            .distinct()

        // Default to today, or the nearest day inside the participant's window.
        val day = participation?.let { p ->
            (selected ?: today).takeIf { it in p.window } ?: if (today < p.startDate) p.startDate else p.endDate
        }

        return ChallengeDetailUiState(
            today = today,
            challenge = challenge,
            creator = state.account(challenge.creatorId)?.toProfile(),
            isCreator = challenge.creatorId == userId,
            participants = participantIds.mapNotNull { state.account(it)?.toProfile() },
            tasksByDay = state.tasksOf(challengeId).sortedBy { it.position }.groupBy { it.dayIndex },
            canJoin = participation == null && challenge.isOpenToJoin(today),
            isSample = SampleData.isSample(challenge.id),
            checklist = if (participation != null && day != null && !challenge.trackingOnly) state.checklistFor(participation, day, today) else null,
            tracking = participation?.takeIf { challenge.trackingOnly }?.let { trackingProjectOf(state, it) },
            diary = participation?.let { state.diaryOf(it, today) }.orEmpty(),
            journey = participation?.let { state.journeyOf(it, today) } ?: Journey(),
            timelapses = participation?.let { p -> state.timelapsesOf(p.id).map { DiaryTimelapse(it, state.framesOf(it)) } }.orEmpty(),
            workLapses = participation?.let { p ->
                state.workTimelapsesOf(p.id).map { w -> WorkLapseItem(w, state.tasks.find { it.id == w.taskId }?.title.orEmpty()) }
            }.orEmpty(),
            colorIndex = state.challengeColorsOf(userId)[challengeId] ?: 0,
            pickedColor = participation?.colorIndex,
        )
    }
}
