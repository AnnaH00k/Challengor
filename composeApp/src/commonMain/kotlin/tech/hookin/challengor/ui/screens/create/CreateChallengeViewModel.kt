package tech.hookin.challengor.ui.screens.create

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.countedSourcesOf
import tech.hookin.challengor.data.participantCount
import tech.hookin.challengor.data.tasksOf
import tech.hookin.challengor.data.topicCounts
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.RecurrenceDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.domain.planDays
import tech.hookin.challengor.domain.validate
import tech.hookin.challengor.model.CountedSources
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.ui.navigation.DemoLaunch
import tech.hookin.challengor.ui.screens.challenge.CountedChoices
import tech.hookin.challengor.ui.screens.challenge.countedChoicesFor

enum class TimingKind { RELATIVE, FIXED, ONGOING }

data class CreateChallengeUiState(
    val draft: ChallengeDraft,
    val timingKind: TimingKind = TimingKind.RELATIVE,
    /** Kept as text so the field can be empty while typing. */
    val durationText: String = DEFAULT_DURATION.toString(),
    val fixedStart: LocalDate,
    val fixedEnd: LocalDate,
    /** Day of the plan being edited (day-plan mode). */
    val selectedDay: Int = 0,
    /** Shown after a failed save attempt. */
    val error: String? = null,
    /** Set when an existing challenge is edited instead of a new one created. */
    val editingId: String? = null,
    /** People taking part in the edited challenge; changes affect their progress. */
    val participantCount: Int = 0,
    /** The user takes part in other challenges whose time could count here ("Use existing tasks"). */
    val hasCountedOptions: Boolean = false,
    /** Topics of public challenges, most used first, to suggest while typing. */
    val knownTopics: List<String> = emptyList(),
) {
    /** Known topics to offer as chips for what is typed so far. */
    val topicSuggestions: List<String> get() = suggestedTopics(knownTopics, draft.topicsInput)

    val isEditing: Boolean get() = editingId != null

    /** Number of days to edit, or 0 while the timing is invalid. */
    val planDays: Int get() = if (draft.timing.validate() == null) draft.timing.planDays else 0

    /** Key in [ChallengeDraft.tasks] of the per-day list the task editor currently works on. */
    val taskKey: Int? get() = if (draft.scheduleMode == ScheduleMode.DAILY_REPEAT) null else selectedDay

    val currentTasks: List<TaskDraft> get() = draft.tasks[taskKey].orEmpty()

    /** The repeating tasks (key `null`): all tasks of a repeating challenge, the extra list of a day plan. */
    val repeatingTasks: List<TaskDraft> get() = draft.tasks[null].orEmpty()

    fun dayHasTasks(day: Int): Boolean = draft.tasks[day].orEmpty().any { it.title.isNotBlank() }
}

private const val DEFAULT_DURATION = 30
private const val DEFAULT_FIXED_DAYS = 7
private const val MAX_TARGET_DIGITS = 6
private const val MAX_HOUR_DIGITS = 2

/** Creates a challenge, or edits the one with [editChallengeId] (creator only). */
class CreateChallengeViewModel(
    private val container: AppContainer,
    private val userId: String,
    editChallengeId: String? = null,
) : ViewModel() {

    /** Debug screenshot: the screen opens scrolled to the tasks, once. */
    var demoScrollToTasks: Boolean = false

    private val _uiState = MutableStateFlow(initialState(editChallengeId))
    val uiState: StateFlow<CreateChallengeUiState> = _uiState.asStateFlow()

    fun setTitle(value: String) = updateDraft { copy(title = value) }
    fun setDescription(value: String) = updateDraft { copy(description = value) }
    fun setTopics(value: String) = updateDraft { copy(topicsInput = value) }
    fun addTopic(topic: String) = updateDraft { copy(topicsInput = withTopic(topicsInput, topic)) }
    fun removeTopic(topic: String) = updateDraft { copy(topicsInput = withoutTopic(topicsInput, topic)) }
    fun setVisibility(value: Visibility) = updateDraft { copy(visibility = value) }

    fun setNotesEnabled(enabled: Boolean) = updateDraft { copy(notesEnabled = enabled) }

    fun setPhotosEnabled(enabled: Boolean) = updateDraft { copy(photosEnabled = enabled) }

    fun setScheduleMode(mode: ScheduleMode) = _uiState.update { state ->
        val key = if (mode == ScheduleMode.DAILY_REPEAT) null else 0
        var tasks = state.draft.tasks
        // A day plan keeps the repeating tasks typed so far, but no empty placeholder rows.
        if (mode == ScheduleMode.DAY_PLAN) tasks = tasks + (null to tasks[null].orEmpty().filter { it.title.isNotBlank() })
        if (tasks[key].isNullOrEmpty()) tasks = tasks + (key to listOf(TaskDraft()))
        // A day plan needs a known number of days, so it can't run without an end.
        val kind = if (mode == ScheduleMode.DAY_PLAN && state.timingKind == TimingKind.ONGOING) TimingKind.RELATIVE else state.timingKind
        state.copy(draft = state.draft.copy(scheduleMode = mode, tasks = tasks), timingKind = kind, selectedDay = 0, error = null)
            .withTiming()
    }

    /**
     * A project for time tracking: one open-ended list of plain tasks (no targets or repeat rules),
     * not on Today. Switching it on turns the form into that shape; switching off leaves it editable.
     */
    fun setTrackingOnly(on: Boolean) = _uiState.update { state ->
        if (!on) return@update state.copy(draft = state.draft.copy(trackingOnly = false), error = null).withTiming()
        val plain = state.draft.tasks[null].orEmpty().map { it.copy(measured = false, timed = false, repeat = RecurrenceDraft()) }
        state.copy(
            draft = state.draft.copy(
                trackingOnly = true,
                scheduleMode = ScheduleMode.DAILY_REPEAT,
                tasks = mapOf(null to plain.ifEmpty { listOf(TaskDraft()) }),
                notesEnabled = false,
                photosEnabled = false,
            ),
            timingKind = TimingKind.ONGOING,
            selectedDay = 0,
            error = null,
        ).withTiming()
    }

    fun setTimingKind(kind: TimingKind) = _uiState.update { it.copy(timingKind = kind).withTiming() }

    fun setDuration(text: String) {
        if (text.all(Char::isDigit) && text.length <= 3) _uiState.update { it.copy(durationText = text).withTiming() }
    }

    fun setFixedStart(date: LocalDate) = _uiState.update { state ->
        state.copy(fixedStart = date, fixedEnd = maxOf(date, state.fixedEnd)).withTiming()
    }

    fun setFixedEnd(date: LocalDate) = _uiState.update { it.copy(fixedEnd = date).withTiming() }

    fun selectDay(day: Int) = _uiState.update { it.copy(selectedDay = day) }

    // The task functions take the list they work on: [CreateChallengeUiState.taskKey] for the
    // (selected day's) tasks, `null` for the repeating tasks of a day plan.

    fun addTask(key: Int?) = editTasks(key) { it + TaskDraft() }

    /**
     * Adds ONE timed task whose time comes from [sources], the user's own challenges and tasks, all added up.
     * Participants choose their own sources for it. It is named after the picked task if there is just one,
     * otherwise the title is left to type, e.g. "Code".
     */
    fun addExistingTasks(key: Int?, sources: CountedSources) {
        if (sources.isEmpty) return
        val single = sources.taskIds.singleOrNull()?.takeIf { sources.challengeIds.isEmpty() }
        val title = single?.let { id -> container.store.current.index.tasksById[id]?.title }
        editTasks(key) { tasks ->
            // Fills an empty placeholder row instead of leaving it above.
            tasks.filter { it.title.isNotBlank() || it.isLinked } +
                TaskDraft(title = title.orEmpty(), measured = true, timed = true, ownSources = true, countedFrom = sources)
        }
    }

    /** Which of the user's own challenges and tasks count for a timed task; choosing some lets participants choose too. */
    fun setTaskCountedFrom(key: Int?, index: Int, sources: CountedSources) =
        editTask(key, index) { copy(countedFrom = sources, ownSources = ownSources || !sources.isEmpty) }

    /** What the "what counts" sheet offers, built when it opens: recently used first, see [CountedChoices]. */
    fun countedChoices(chosen: CountedSources): CountedChoices =
        container.store.current.countedChoicesFor(userId, _uiState.value.editingId, container.clock.today(), chosen)

    fun removeTask(key: Int?, index: Int) = editTasks(key) { tasks -> tasks.filterIndexed { i, _ -> i != index } }

    fun setTaskTitle(key: Int?, index: Int, title: String) = editTask(key, index) { copy(title = title) }

    /** What the task asks for each day: a tick, an amount (e.g. 1000 words) or time in minutes. */
    fun setTaskKind(key: Int?, index: Int, kind: TaskKind) = editTask(key, index) { withKind(kind) }

    /** Moves a task [delta] places up (negative) or down within its own list; not past either end. */
    fun moveTaskBy(key: Int?, index: Int, delta: Int) = editTasks(key) { tasks ->
        val to = index + delta
        if (index !in tasks.indices || to !in tasks.indices) tasks
        else tasks.toMutableList().apply { add(to, removeAt(index)) }
    }

    /** A timed task can let each participant choose their own challenges whose time counts for it. */
    fun setTaskOwnSources(key: Int?, index: Int, on: Boolean) = editTask(key, index) { copy(ownSources = on) }

    fun setTaskTarget(key: Int?, index: Int, target: String) {
        if (target.all(Char::isDigit) && target.length <= MAX_TARGET_DIGITS) editTask(key, index) { copy(target = target) }
    }

    /** Hours part of a timed task's daily target; the minutes stay in the target. */
    fun setTaskHours(key: Int?, index: Int, hours: String) {
        if (hours.all(Char::isDigit) && hours.length <= MAX_HOUR_DIGITS) editTask(key, index) { copy(hours = hours) }
    }

    fun setTaskUnit(key: Int?, index: Int, unit: String) = editTask(key, index) { copy(unit = unit) }

    /** How often a repeating task is due, e.g. 3× per week. */
    fun setTaskRepeat(key: Int?, index: Int, repeat: RecurrenceDraft) = editTask(key, index) { copy(repeat = repeat) }

    /**
     * Day plan: moves a task between the selected day ([toRepeating] = false) and the repeating tasks
     * (true), keeping what was typed. A task moved to a day loses its rule, since it is only due that day.
     */
    fun moveTask(index: Int, toRepeating: Boolean) = _uiState.update { state ->
        if (state.draft.scheduleMode != ScheduleMode.DAY_PLAN) return@update state
        val from: Int? = if (toRepeating) state.selectedDay else null
        val to: Int? = if (toRepeating) null else state.selectedDay
        val source = state.draft.tasks[from].orEmpty()
        val task = source.getOrNull(index) ?: return@update state
        val moved = if (toRepeating) task else task.copy(repeat = RecurrenceDraft())
        val tasks = state.draft.tasks +
            (from to source.filterIndexed { i, _ -> i != index }) +
            (to to state.draft.tasks[to].orEmpty() + moved)
        state.copy(draft = state.draft.copy(tasks = tasks), error = null)
    }

    /** Day plan: replaces the selected day's tasks with copies of the ones of the day before. */
    fun copyPreviousDay() = _uiState.update { state ->
        val previous = state.draft.tasks[state.selectedDay - 1]?.map { it.copy(id = null) } ?: return@update state
        state.copy(draft = state.draft.copy(tasks = state.draft.tasks + (state.selectedDay to previous)))
    }

    /** Saves the challenge and returns its id, or `null` (with [CreateChallengeUiState.error] set) if invalid. */
    fun save(): String? {
        val state = _uiState.value
        // An edited challenge may keep a window it already had, e.g. a long one imported from Clockify.
        val keptTiming = state.editingId?.let { container.store.current.challenge(it)?.timing }
        state.draft.validate(keptTiming)?.let { message ->
            _uiState.update { it.copy(error = message) }
            return null
        }
        val saved = state.editingId
            ?.let { container.challenges.update(it, state.draft, userId) }
            ?: if (state.isEditing) null else container.challenges.create(state.draft, userId)
        if (saved == null) _uiState.update { it.copy(error = "Only the creator can edit this challenge") }
        return saved?.id
    }

    private fun initialState(editChallengeId: String?): CreateChallengeUiState {
        val today = container.clock.today()
        val state = container.store.current
        val new = CreateChallengeUiState(
            draft = ChallengeDraft(tasks = mapOf(null to listOf(TaskDraft()))),
            fixedStart = today,
            fixedEnd = today.plus(DEFAULT_FIXED_DAYS - 1, DateTimeUnit.DAY),
            knownTopics = state.topicCounts().map { it.topic },
            hasCountedOptions = state.participations.any {
                it.userId == userId && !it.left && it.challengeId != editChallengeId && state.challenge(it.challengeId)?.personal == false
            },
        )
        // Debug screenshot of a day plan: a new challenge filled in from the demo user's own, on its third day.
        val template = DemoLaunch.createDraftFrom?.takeIf { editChallengeId == null }?.let(state::challenge)
        if (template != null) {
            DemoLaunch.createDraftFrom = null
            demoScrollToTasks = true
            return new.copy(
                draft = ChallengeDraft.from(template, state.tasksOf(template.id)),
                durationText = ((template.timing as? Timing.Relative)?.durationDays ?: DEFAULT_DURATION).toString(),
                selectedDay = 2,
            )
        }
        val challenge = editChallengeId?.let(state::challenge)?.takeIf { it.creatorId == userId } ?: return new
        val timing = challenge.timing
        val mine = state.activeParticipation(challenge.id, userId)
        return new.copy(
            draft = ChallengeDraft.from(
                challenge,
                state.tasksOf(challenge.id),
                linkedFrom = { taskId -> state.tasks.find { it.id == taskId }?.let { state.challenge(it.challengeId)?.title }.orEmpty() },
                countedFrom = { taskId -> mine?.let { state.countedSourcesOf(it, taskId) } ?: CountedSources() },
            ),
            timingKind = when (timing) {
                is Timing.Fixed -> TimingKind.FIXED
                is Timing.Ongoing -> TimingKind.ONGOING
                is Timing.Relative -> TimingKind.RELATIVE
            },
            durationText = ((timing as? Timing.Relative)?.durationDays ?: DEFAULT_DURATION).toString(),
            fixedStart = (timing as? Timing.Fixed)?.startDate ?: (timing as? Timing.Ongoing)?.startDate ?: new.fixedStart,
            fixedEnd = (timing as? Timing.Fixed)?.endDate ?: new.fixedEnd,
            editingId = challenge.id,
            participantCount = state.participantCount(challenge.id),
        )
    }

    private fun updateDraft(change: ChallengeDraft.() -> ChallengeDraft) =
        _uiState.update { it.copy(draft = it.draft.change(), error = null) }

    private fun editTask(key: Int?, index: Int, change: TaskDraft.() -> TaskDraft) =
        editTasks(key) { tasks -> tasks.mapIndexed { i, task -> if (i == index) task.change() else task } }

    private fun editTasks(key: Int?, change: (List<TaskDraft>) -> List<TaskDraft>) = _uiState.update { state ->
        val tasks = state.draft.tasks[key].orEmpty()
        state.copy(draft = state.draft.copy(tasks = state.draft.tasks + (key to change(tasks))), error = null)
    }

    private fun CreateChallengeUiState.withTiming(): CreateChallengeUiState {
        val timing = if (draft.trackingOnly) Timing.Ongoing(fixedStart) else when (timingKind) {
            TimingKind.RELATIVE -> Timing.Relative(durationText.toIntOrNull() ?: 0)
            TimingKind.FIXED -> Timing.Fixed(fixedStart, fixedEnd)
            TimingKind.ONGOING -> Timing.Ongoing(fixedStart)
        }
        val updated = copy(draft = draft.copy(timing = timing), error = null)
        return updated.copy(selectedDay = selectedDay.coerceIn(0, (updated.planDays - 1).coerceAtLeast(0)))
    }
}
