package tech.hookin.challengor.ui.screens.today

import tech.hookin.challengor.data.hasChecklist
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.PhotoError
import tech.hookin.challengor.data.catchUpPlanOf
import tech.hookin.challengor.domain.PeriodProgress
import tech.hookin.challengor.domain.doneDatesByTask
import tech.hookin.challengor.domain.periodProgress

import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.countedEntries
import tech.hookin.challengor.data.noteOf
import tech.hookin.challengor.data.photosOf
import tech.hookin.challengor.data.progressOf
import tech.hookin.challengor.data.timeEntriesOf
import tech.hookin.challengor.data.trackTargetOf
import tech.hookin.challengor.data.tasksOf
import tech.hookin.challengor.domain.CatchUpPlan
import tech.hookin.challengor.domain.ChallengeProgress
import tech.hookin.challengor.domain.canEditDay
import tech.hookin.challengor.domain.normalizeUnit
import tech.hookin.challengor.domain.planStart
import tech.hookin.challengor.domain.tasksForDay
import tech.hookin.challengor.domain.window
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.model.completionId
import tech.hookin.challengor.ui.components.diary.DiaryActions
import tech.hookin.challengor.ui.components.diary.diaryActionsFor
import tech.hookin.challengor.ui.uiStateOf
import tech.hookin.challengor.data.streakOf
import tech.hookin.challengor.domain.StreakInfo

/**
 * A task of one day with what the participant did: ticked, or the logged [amount] for measurable tasks.
 * Timed tasks also carry their time [entries] and, while the timer runs, when it started ([runningSince]).
 */
data class DayTask(
    val task: TaskTemplate,
    val done: Boolean,
    val amount: Int? = null,
    val entries: List<TimeEntry> = emptyList(),
    val runningSince: Long? = null,
    /** Amount carried over from earlier days, due on top of the daily target (catch-up only). */
    val catchUp: Int = 0,
    /** For a times-per-week or -month task: how often it was done in this day's period, e.g. 2 of 3. */
    val period: PeriodProgress? = null,
) {
    /** What has to be logged today: the daily target plus anything carried over. */
    val dueAmount: Int get() = (task.target ?: 0) + catchUp

    /** Checkbox ticked, or the daily target (plus catch-up) reached. */
    val isComplete: Boolean
        get() = if (task.isMeasurable) (amount ?: 0) >= dueAmount else done
}

data class DayChecklist(
    val challenge: Challenge,
    val participation: Participation,
    val progress: ChallengeProgress,
    val date: LocalDate,
    val tasks: List<DayTask>,
    val editable: Boolean,
    /** The day's diary line, empty if none. */
    val note: String = "",
    /** The day's progress photos, oldest first. */
    val photos: List<ProgressPhoto> = emptyList(),
) {
    val allDone: Boolean get() = tasks.isNotEmpty() && tasks.all { it.isComplete }

    /** The viewer created this challenge, so they may delete it. */
    val isOwn: Boolean get() = challenge.creatorId == participation.userId

    /** 1-based day of the participant's own window. */
    val dayNumber: Int get() = participation.startDate.daysUntil(date) + 1
}

data class TodayUiState(
    val today: LocalDate,
    val selectedDate: LocalDate = today,
    /** Checklists of [selectedDate]. */
    val active: List<DayChecklist> = emptyList(),
    val upcoming: List<DayChecklist> = emptyList(),
    /** Whether the user takes part in any challenge at all. */
    val hasParticipations: Boolean = false,
    /**
     * Leftover of the removed everyday tasks: a personal challenge's day, if one still exists (the
     * schema 6 migration removes them). Not shown on Today and not counted; only the calendar's
     * consistency test still reads it, until the calendar drops its personal tasks too.
     */
    val personal: DayChecklist? = null,
    /** The user's streak over all challenges. */
    val streak: StreakInfo = StreakInfo.empty(today),
) {
    val isTodaySelected: Boolean get() = selectedDate == today
    val tasksDone: Int get() = active.sumOf { item -> item.tasks.count { it.isComplete } }
    val tasksTotal: Int get() = active.sumOf { it.tasks.size }

    /** Checklists still to do, and rest days (nothing to tick); shown first. */
    val open: List<DayChecklist> get() = active.filterNot { it.allDone }

    /** Checklists ticked off completely; tucked away in the collapsible "Done" section. */
    val finished: List<DayChecklist> get() = active.filter { it.allDone }

    /** Every task of the day is done, which is worth a celebration. */
    val allDayDone: Boolean get() = tasksTotal > 0 && tasksDone == tasksTotal

    /** Not taking part in any challenge yet. */
    val isEmpty: Boolean get() = !hasParticipations
}

/** Builds the Today tab's state for [userId], showing [selectedDate]. */
fun LocalState.todayUiState(
    userId: String,
    today: LocalDate,
    selectedDate: LocalDate,
): TodayUiState {
    // Personal challenges are gone since schema 6; the filter keeps an odd leftover out of Today.
    // Tracking-only challenges have no checklist; their tasks are picked in the tracker.
    val all = participations.filter { it.userId == userId && !it.left && challenge(it.challengeId) != null && hasChecklist(it) }
    val (personal, mine) = all.partition { challenge(it.challengeId)?.personal == true }
    return TodayUiState(
        today = today,
        selectedDate = selectedDate,
        active = mine
            .filter { selectedDate in it.window }
            .mapNotNull { checklistFor(it, selectedDate, today) }
            // Open tasks first, then rest days (nothing to do), then what's done.
            .sortedBy { if (it.allDone) 2 else if (it.tasks.isEmpty()) 1 else 0 },
        upcoming = if (selectedDate != today) emptyList() else mine
            .filter { it.startDate > today }
            .sortedBy { it.startDate }
            .mapNotNull { checklistFor(it, it.startDate, today) },
        hasParticipations = mine.isNotEmpty(),
        personal = personal.maxByOrNull { it.joinedAt }?.let { checklistFor(it, selectedDate, today) },
        streak = streakOf(userId, today),
    )
}

/** The tasks a participant has to do on [date] in one challenge. */
fun LocalState.checklistFor(participation: Participation, date: LocalDate, today: LocalDate): DayChecklist? {
    val challenge = challenge(participation.challengeId) ?: return null
    val progress = progressOf(participation, today) ?: return null
    return DayChecklist(
        challenge = challenge,
        participation = participation,
        progress = progress,
        date = date,
        tasks = dayTasksOf(participation, challenge, date, today),
        editable = canEditDay(participation, date, today),
        note = noteOf(participation.id, date)?.text.orEmpty(),
        photos = photosOf(participation.id, date),
    )
}

class TodayViewModel(
    private val container: AppContainer,
    /** The signed-in user; the tracker mode of the tab works for them too. */
    val userId: String,
) : ViewModel() {

    private val selectedDate = MutableStateFlow(container.clock.today())

    private fun build(state: LocalState, date: LocalDate) =
        state.todayUiState(userId, container.clock.today(), date)

    val uiState = uiStateOf(
        combine(container.store.state, selectedDate, ::build),
        build(container.store.current, selectedDate.value),
    )

    /** Moves the selection [days] days forward (or back, if negative). */
    fun shiftDays(days: Int) {
        selectedDate.value = selectedDate.value.plus(days, DateTimeUnit.DAY)
    }

    fun selectDate(date: LocalDate) {
        selectedDate.value = date
    }

    fun goToToday() {
        selectedDate.value = container.clock.today()
    }

    /** Adds a streak freeze, after the rewarded ad; does nothing at the cap. */
    fun earnFreeze() {
        container.gamification.earnFreeze(userId)
    }

    fun setDone(participationId: String, taskId: String, date: LocalDate, done: Boolean) {
        container.challenges.setTaskDone(participationId, taskId, date, done)
    }

    fun logAmount(participationId: String, taskId: String, date: LocalDate, amount: Int) {
        container.challenges.logAmount(participationId, taskId, date, amount)
    }

    fun timerActions(participationId: String, date: LocalDate) =
        timerActionsFor(container, userId, participationId, date)

    fun setNote(participationId: String, date: LocalDate, text: String) {
        container.diary.setNote(participationId, date, text)
    }

    /** Stores the photo in the background; [onError] says why it couldn't be added. */
    fun addPhoto(participationId: String, date: LocalDate, bytes: ByteArray, onError: (PhotoError) -> Unit = {}) =
        diaryActions(participationId, date).addPhoto(bytes, onError)

    fun deletePhoto(photoId: String) {
        viewModelScope.launch { container.diary.deletePhoto(photoId) }
    }

    fun diaryActions(participationId: String, date: LocalDate): DiaryActions =
        diaryActionsFor(container, viewModelScope, participationId, date)
}

/** Starting, stopping and editing the time entries of timed tasks of one participation and day. */
data class TimerActions(
    val participationId: String,
    val date: LocalDate,
    val start: (taskId: String) -> Unit,
    val stop: () -> Unit,
    val addMinutes: (taskId: String, minutes: Int) -> Unit,
    val deleteEntry: (entryId: String) -> Unit,
    val now: () -> Long,
)

fun timerActionsFor(container: AppContainer, userId: String, participationId: String, date: LocalDate) = TimerActions(
    participationId = participationId,
    date = date,
    start = { container.challenges.startTimer(participationId, it, date) },
    stop = { container.challenges.stopTimer(userId) },
    addMinutes = { taskId, minutes -> container.challenges.addManualMinutes(participationId, taskId, date, minutes) },
    deleteEntry = { container.challenges.deleteTimeEntry(it) },
    now = container.clock::nowMillis,
)

/**
 * The tasks of one participant's day with what was done, without the (slower) overall progress
 * that [checklistFor] adds. Empty outside the participant's window.
 */
fun LocalState.dayTasksOf(participation: Participation, challenge: Challenge, date: LocalDate, today: LocalDate): List<DayTask> {
    if (date !in participation.window) return emptyList()
    val dayIndex = challenge.timing.planStart(participation).daysUntil(date)
    val own = index.completionsByParticipation[participation.id].orEmpty()
    val tasks = tasksForDay(challenge.scheduleMode, tasksOf(challenge.id), dayIndex, date, own)
    if (tasks.isEmpty()) return emptyList()
    val doneDates = doneDatesByTask(own)
    val entries = completions
        .filter { it.participationId == participation.id && it.date == date }
        .associateBy { it.id }
    val editable = canEditDay(participation, date, today)
    // Catch-up only shows on the actual day: earlier days just show what was due back then.
    val plan = if (date == today && editable) catchUpPlanOf(participation, today) else CatchUpPlan.NONE
    // Extra amount of a unit goes onto the first task of that unit today.
    val extraTaskIds = plan.extraByUnit.mapNotNull { (unit, extra) ->
        tasks.firstOrNull { it.isMeasurable && normalizeUnit(it.unit) == unit }?.let { it.id to extra }
    }.toMap()
    return tasks.map { task ->
        val entry = entries[completionId(participation.id, task.id, date)]
        // A task linked to one of another challenge shows the time tracked there.
        val tracked = trackTargetOf(participation.id, task.id)
        DayTask(
            task,
            done = entry?.done == true,
            amount = entry?.amount,
            entries = when {
                !task.timed -> emptyList()
                tracked.taskId != task.id -> timeEntriesOf(tracked.participationId, tracked.taskId, date)
                // Its own time plus the time of what the participant chose to count for it.
                else -> countedEntries(participation, task.id, date)
            },
            runningSince = runningTimers
                .find { it.participationId == tracked.participationId && it.taskTemplateId == tracked.taskId && it.date == date }
                ?.startedAt,
            catchUp = extraTaskIds[task.id] ?: 0,
            // Repeating tasks (no plan day) show how far their week or month got, in either schedule mode.
            period = if (task.dayIndex == null) periodProgress(task.recurrence, date, doneDates[task.id].orEmpty()) else null,
        )
    }
}
