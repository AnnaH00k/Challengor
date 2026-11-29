package tech.hookin.challengor.ui.screens.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.data.runningTimerOf
import tech.hookin.challengor.domain.StatsKey
import tech.hookin.challengor.domain.StatsPeriod
import tech.hookin.challengor.domain.TimeStats
import tech.hookin.challengor.domain.TimeStatsCalculator
import tech.hookin.challengor.domain.canEditDay
import tech.hookin.challengor.domain.finer
import tech.hookin.challengor.domain.shift
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.ui.uiStateOf

/** Id of the made-up entry that stands for the running timer. */
const val RUNNING_ENTRY_ID = "running"

data class TimeStatsUiState(
    val today: LocalDate,
    /** `null` = all challenges together. */
    val challengeId: String?,
    val title: String,
    val stats: TimeStats,
    /** A timer is running and counted in [stats]. */
    val isRunning: Boolean = false,
    /** Task title per entry id, shown in the day's entry list. */
    val entryLabels: Map<String, String> = emptyMap(),
    /** Entries that may still be deleted (their day is editable). */
    val deletableEntryIds: Set<String> = emptySet(),
) {
    val isAllChallenges: Boolean get() = challengeId == null
}

private data class Selection(val period: StatsPeriod, val anchor: LocalDate)

/**
 * Time tracked with timed tasks, Clockify-style: by day, week, month or year,
 * for one challenge (grouped by task) or all challenges together (grouped by challenge).
 */
class TimeStatsViewModel(
    private val container: AppContainer,
    private val userId: String,
    private val challengeId: String?,
) : ViewModel() {
    private val selection = MutableStateFlow(Selection(StatsPeriod.WEEK, container.clock.today()))
    private val now = MutableStateFlow(container.clock.nowMillis())

    val uiState = uiStateOf(
        combine(container.store.state, selection, now) { state, sel, time -> build(state, sel, time) },
        build(container.store.current, selection.value, now.value),
    )

    init {
        // Keeps the running timer's time live.
        viewModelScope.launch {
            while (isActive) {
                delay(1000)
                if (container.store.current.runningTimerOf(userId) != null) now.value = container.clock.nowMillis()
            }
        }
    }

    fun setPeriod(period: StatsPeriod) = selection.update { it.copy(period = period) }

    fun shift(steps: Int) = selection.update { it.copy(anchor = it.period.shift(it.anchor, steps)) }

    fun goToToday() = selection.update { it.copy(anchor = container.clock.today()) }

    /** Opens a bar's day or month. */
    fun drillDown(date: LocalDate) = selection.update { sel ->
        val finer = sel.period.finer ?: return@update sel
        Selection(finer, date)
    }

    fun deleteEntry(entryId: String) {
        container.challenges.deleteTimeEntry(entryId)
    }

    private fun build(state: LocalState, sel: Selection, time: Long): TimeStatsUiState {
        val today = container.clock.today()
        val mine = state.participations
            .filter { it.userId == userId && (challengeId == null || it.challengeId == challengeId) }
            .filter { state.challenge(it.challengeId) != null }
            .associateBy { it.id }
        // Any task can be tracked from Today's tracker, not only timed ones.
        val tasks = state.tasks.associateBy { it.id }

        val running = state.runningTimerOf(userId)?.takeIf { it.participationId in mine }?.let {
            TimeEntry(
                id = RUNNING_ENTRY_ID,
                participationId = it.participationId,
                taskTemplateId = it.taskTemplateId,
                date = it.date,
                startedAt = it.startedAt,
                durationMillis = (time - it.startedAt).coerceAtLeast(0),
                updatedAt = time,
            )
        }
        val entries = state.timeEntries.filter { it.participationId in mine && !it.deleted } + listOfNotNull(running)

        val challengeOrder = mine.values.sortedBy { it.joinedAt }.map { it.challengeId }.distinct()
        val taskOrder = tasks.values
            .filter { challengeId != null && it.challengeId == challengeId }
            .sortedWith(compareBy({ it.dayIndex ?: -1 }, { it.position }))
            .map { it.id }

        fun keyOf(entry: TimeEntry): StatsKey? {
            val participation = mine[entry.participationId] ?: return null
            return if (challengeId == null) {
                state.challenge(participation.challengeId)?.let { StatsKey(it.id, it.title) }
            } else {
                StatsKey(entry.taskTemplateId, tasks[entry.taskTemplateId]?.title ?: "Removed task")
            }
        }

        val stats = TimeStatsCalculator.calculate(
            entries = entries,
            period = sel.period,
            anchor = sel.anchor,
            keyOf = ::keyOf,
            colorOrder = if (challengeId == null) challengeOrder else taskOrder,
        )
        return TimeStatsUiState(
            today = today,
            challengeId = challengeId,
            title = challengeId?.let { state.challenge(it)?.title } ?: "All challenges",
            stats = stats,
            isRunning = running != null,
            entryLabels = stats.entries.associate { entry ->
                val task = tasks[entry.taskTemplateId]?.title ?: "Removed task"
                val challenge = mine[entry.participationId]?.let { state.challenge(it.challengeId)?.title }
                entry.id to if (challengeId == null && challenge != null) "$challenge · $task" else task
            },
            deletableEntryIds = stats.entries
                .filter { it.id != RUNNING_ENTRY_ID && mine[it.participationId]?.let { p -> canEditDay(p, it.date, today) } == true }
                .mapTo(HashSet()) { it.id },
        )
    }
}
