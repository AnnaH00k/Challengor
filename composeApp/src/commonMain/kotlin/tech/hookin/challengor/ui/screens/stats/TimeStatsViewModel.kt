package tech.hookin.challengor.ui.screens.stats

import tech.hookin.challengor.data.canDeleteTimeEntry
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
import tech.hookin.challengor.data.challengeColorsOf
import tech.hookin.challengor.data.runningTimerOf
import tech.hookin.challengor.data.timeEntriesOfUser
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.Earnings
import tech.hookin.challengor.domain.RangePreset
import tech.hookin.challengor.ui.navigation.DemoLaunch
import tech.hookin.challengor.domain.StatsBar
import tech.hookin.challengor.domain.StatsBucket
import tech.hookin.challengor.domain.StatsKey
import tech.hookin.challengor.domain.StatsPeriod
import tech.hookin.challengor.domain.TimeStats
import tech.hookin.challengor.domain.TimeStatsCalculator
import tech.hookin.challengor.domain.finer
import tech.hookin.challengor.domain.shift
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.ui.WhileShown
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
    /** Entries that may be deleted (any finished entry of the user's own). */
    val deletableEntryIds: Set<String> = emptySet(),
    /** The colour the user picked per challenge id (all challenges only); missing = automatic. */
    val pickedColors: Map<String, Int> = emptyMap(),
    /** Which entries are shown: all, only billable or only not billable ones. */
    val billableFilter: BillableFilter = BillableFilter.ALL,
    /** The user bills some of the time shown here, so the filter and earnings are offered. */
    val hasBilling: Boolean = false,
    /** Earned in the range with the shown billable entries, in cents; `null` if none of them is billable. */
    val earnedCents: Long? = null,
    /** Earned per group of [stats] (challenge or task id), in cents; groups without earnings are missing. */
    val earnedByGroup: Map<String, Long> = emptyMap(),
    /** Ids of the shown entries that are billable. */
    val billableEntryIds: Set<String> = emptySet(),
) {
    val isAllChallenges: Boolean get() = challengeId == null
}

/** Clockify's "Billable" filter of reports. */
enum class BillableFilter(val label: String) {
    ALL("All"),
    BILLABLE("Billable"),
    NOT_BILLABLE("Not billable"),
}

/** What the statistics cover: a [Period] around an anchor day, or a [Custom] range the user picked. */
sealed interface StatsSelection {
    data class Period(val period: StatsPeriod, val anchor: LocalDate) : StatsSelection
    data class Custom(val range: DateWindow) : StatsSelection
}

/** [range] moved by [steps] times its own length, e.g. the 30 days before. */
fun shiftRange(range: DateWindow, steps: Int): DateWindow {
    val days = range.dayCount * steps
    return DateWindow(range.start.plus(days, DateTimeUnit.DAY), range.end.plus(days, DateTimeUnit.DAY))
}

/**
 * Time tracked with timed tasks, Clockify-style: by day, week, month or year,
 * for one challenge (grouped by task) or all challenges together (grouped by challenge).
 */
class TimeStatsViewModel(
    private val container: AppContainer,
    private val userId: String,
    private val challengeId: String?,
) : ViewModel() {
    private val selection = MutableStateFlow<StatsSelection>(
        // The debug screenshot opens on a custom range.
        if (DemoLaunch.customStatsRange) {
            DemoLaunch.customStatsRange = false
            StatsSelection.Custom(RangePreset.LAST_30_DAYS.range(container.clock.today()))
        } else {
            StatsSelection.Period(StatsPeriod.WEEK, container.clock.today())
        },
    )
    private val now = MutableStateFlow(container.clock.nowMillis())
    private val billableFilter = MutableStateFlow(BillableFilter.ALL)

    val uiState = uiStateOf(
        combine(container.store.state, selection, now, billableFilter) { state, sel, time, filter -> build(state, sel, time, filter) },
        build(container.store.current, selection.value, now.value, billableFilter.value),
        // Off screen (e.g. in the back stack) the per-second tick of a running timer recomputes nothing.
        WhileShown,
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

    /** Switches to a day, week, month or year, around the start of a custom range if one was shown. */
    fun setPeriod(period: StatsPeriod) = selection.update { sel ->
        val anchor = when (sel) {
            is StatsSelection.Period -> sel.anchor
            is StatsSelection.Custom -> if (container.clock.today() in sel.range) container.clock.today() else sel.range.start
        }
        StatsSelection.Period(period, anchor)
    }

    fun setCustomRange(range: DateWindow) {
        selection.value = StatsSelection.Custom(range)
    }

    fun applyPreset(preset: RangePreset) {
        val firstDay = container.store.current.timeEntriesOfUser(userId).minOfOrNull { it.date }
        setCustomRange(preset.range(container.clock.today(), firstDay))
    }

    fun shift(steps: Int) = selection.update { sel ->
        when (sel) {
            is StatsSelection.Period -> sel.copy(anchor = sel.period.shift(sel.anchor, steps))
            is StatsSelection.Custom -> StatsSelection.Custom(shiftRange(sel.range, steps))
        }
    }

    fun goToToday() = selection.update { sel ->
        when (sel) {
            is StatsSelection.Period -> sel.copy(anchor = container.clock.today())
            // Keeps the range's length, ending today.
            is StatsSelection.Custom -> {
                val today = container.clock.today()
                StatsSelection.Custom(DateWindow(today.minus(sel.range.dayCount - 1, DateTimeUnit.DAY), today))
            }
        }
    }

    /** Opens a bar's day or month. */
    fun drillDown(bar: StatsBar) = selection.update { sel ->
        when (sel) {
            is StatsSelection.Period -> sel.period.finer?.let { StatsSelection.Period(it, bar.range.start) } ?: sel
            is StatsSelection.Custom -> when (uiState.value.stats.bucket) {
                StatsBucket.MONTH -> StatsSelection.Period(StatsPeriod.MONTH, bar.range.start)
                else -> StatsSelection.Period(StatsPeriod.DAY, bar.range.start)
            }
        }
    }

    /** Picks the user's own colour for a challenge; `null` goes back to the automatic one. */
    fun setChallengeColor(challengeId: String, colorIndex: Int?) {
        container.challenges.setColor(userId, challengeId, colorIndex)
    }

    fun deleteEntry(entryId: String) {
        container.challenges.deleteTimeEntry(entryId)
    }

    fun setBillableFilter(filter: BillableFilter) {
        billableFilter.value = filter
    }

    /** Bills one entry or not, e.g. a call that shouldn't be charged. */
    fun setEntryBillable(entryId: String, billable: Boolean) {
        container.challenges.setEntryBillable(userId, entryId, billable)
    }

    private fun build(state: LocalState, sel: StatsSelection, time: Long, filter: BillableFilter): TimeStatsUiState =
        state.timeStatsUiState(userId, challengeId, sel, container.clock.today(), time, filter)
}

/**
 * The statistics of [userId] for one challenge ([challengeId]) or, with `null`, all challenges together
 * plus a "No challenge" group for the time tracked without one, over the [selection]'s days.
 */
fun LocalState.timeStatsUiState(
    userId: String,
    challengeId: String?,
    selection: StatsSelection,
    today: LocalDate,
    time: Long,
    billableFilter: BillableFilter = BillableFilter.ALL,
): TimeStatsUiState {
    val state = this
    val mine = state.participations
        .filter { it.userId == userId && (challengeId == null || it.challengeId == challengeId) }
        .filter { state.challenge(it.challengeId) != null }
        .associateBy { it.id }
    // Any task can be tracked from Today's tracker, not only timed ones.
    val tasks = state.tasks.associateBy { it.id }
    // Time without a challenge only shows with all challenges together, as its own group.
    fun counts(entry: TimeEntry): Boolean =
        if (entry.isAssigned) entry.participationId in mine else challengeId == null && entry.userId == userId

    val running = state.runningTimerOf(userId)?.let {
        TimeEntry(
            id = RUNNING_ENTRY_ID,
            participationId = it.participationId,
            taskTemplateId = it.taskTemplateId,
            date = it.date,
            startedAt = it.startedAt,
            durationMillis = (time - it.startedAt).coerceAtLeast(0),
            updatedAt = time,
            userId = it.userId,
            description = it.description,
        )
    }?.takeIf(::counts)
    val tracked = state.timeEntries.filter { !it.deleted && counts(it) } + listOfNotNull(running)
    fun billable(entry: TimeEntry) = Earnings.isBillable(entry, mine[entry.participationId])
    val entries = when (billableFilter) {
        BillableFilter.ALL -> tracked
        BillableFilter.BILLABLE -> tracked.filter(::billable)
        BillableFilter.NOT_BILLABLE -> tracked.filterNot(::billable)
    }

    val challengeColors = state.challengeColorsOf(userId)
    val taskOrder = tasks.values
        .filter { challengeId != null && it.challengeId == challengeId }
        .sortedWith(compareBy({ it.dayIndex ?: -1 }, { it.position }))
        .map { it.id }

    fun keyOf(entry: TimeEntry): StatsKey? {
        if (!entry.isAssigned) return if (challengeId == null) StatsKey(NO_CHALLENGE_GROUP_ID, NO_CHALLENGE_TITLE) else null
        val participation = mine[entry.participationId] ?: return null
        val taskId = entry.taskTemplateId ?: return null
        return if (challengeId == null) {
            state.challenge(participation.challengeId)?.let { StatsKey(it.id, it.title) }
        } else {
            StatsKey(taskId, tasks[taskId]?.title ?: "Removed task")
        }
    }

    val colorOrder = if (challengeId == null) emptyList() else taskOrder
    val colorIndex = if (challengeId == null) challengeColors else emptyMap()
    val stats = when (selection) {
        is StatsSelection.Period ->
            TimeStatsCalculator.calculate(entries, selection.period, selection.anchor, ::keyOf, colorOrder, colorIndex)
        is StatsSelection.Custom ->
            TimeStatsCalculator.calculateRange(entries, selection.range, ::keyOf, colorOrder, colorIndex)
    }
    // Each entry at the rate of its own day, so a raise inside the range is counted right.
    val billableInRange = entries.filter { it.date in stats.range && billable(it) }
    val earnedByGroup = HashMap<String, Long>()
    for (entry in billableInRange) {
        val key = keyOf(entry) ?: continue
        val cents = Earnings.earnedCents(entry, mine[entry.participationId])
        earnedByGroup[key.id] = (earnedByGroup[key.id] ?: 0L) + cents
    }
    return TimeStatsUiState(
        today = today,
        challengeId = challengeId,
        title = challengeId?.let { state.challenge(it)?.title } ?: "All challenges",
        stats = stats,
        isRunning = running != null,
        entryLabels = stats.entries.associate { entry ->
            if (!entry.isAssigned) return@associate entry.id to entry.description.ifBlank { NO_CHALLENGE_TITLE }
            val task = tasks[entry.taskTemplateId]?.title ?: "Removed task"
            val challenge = mine[entry.participationId]?.let { state.challenge(it.challengeId)?.title }
            entry.id to if (challengeId == null && challenge != null) "$challenge · $task" else task
        },
        pickedColors = if (challengeId != null) emptyMap() else mine.values
            .groupBy { it.challengeId }
            .mapNotNull { (id, list) -> list.filter { it.colorIndex != null }.maxByOrNull { it.joinedAt }?.let { id to it.colorIndex!! } }
            .toMap(),
        deletableEntryIds = stats.entries
            .filter { it.id != RUNNING_ENTRY_ID && state.canDeleteTimeEntry(it, userId, time) }
            .mapTo(HashSet()) { it.id },
        billableFilter = billableFilter,
        hasBilling = mine.values.any { it.billable } || tracked.any { billable(it) },
        earnedCents = if (billableInRange.isEmpty()) null else earnedByGroup.values.sum(),
        earnedByGroup = earnedByGroup.filterValues { it > 0 },
        billableEntryIds = stats.entries.filter(::billable).mapTo(HashSet()) { it.id },
    )
}

/** Group of the time tracked without a challenge, in the statistics of all challenges. */
const val NO_CHALLENGE_GROUP_ID = "no-challenge"

/** How time without a challenge is labelled, in the statistics and the tracker. */
const val NO_CHALLENGE_TITLE = "No challenge"
