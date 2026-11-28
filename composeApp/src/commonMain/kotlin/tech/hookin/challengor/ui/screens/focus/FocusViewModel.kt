package tech.hookin.challengor.ui.screens.focus

import androidx.lifecycle.ViewModel
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.AppContainer
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.domain.canEditDay
import tech.hookin.challengor.model.MILLIS_PER_MINUTE
import tech.hookin.challengor.ui.components.worklapse.WorkLapseTarget
import tech.hookin.challengor.ui.screens.today.dayTasksOf
import tech.hookin.challengor.ui.uiStateOf

/**
 * One timed task in focus.
 *
 * @property loggedMillis Time saved in entries so far, without the running timer.
 * @property runningSince When this task's timer started, `null` while paused.
 */
data class FocusUiState(
    val found: Boolean,
    val challengeTitle: String = "",
    val taskTitle: String = "",
    val targetMillis: Long = 0,
    val loggedMillis: Long = 0,
    val runningSince: Long? = null,
    val editable: Boolean = false,
) {
    /** Time done including the running timer, as of [nowMillis]. */
    fun doneMillis(nowMillis: Long): Long = loggedMillis + (runningSince?.let { (nowMillis - it).coerceAtLeast(0) } ?: 0)

    /** Time left to the daily target; negative once it is passed. */
    fun remainingMillis(nowMillis: Long): Long = targetMillis - doneMillis(nowMillis)
}

class FocusViewModel(
    private val container: AppContainer,
    private val userId: String,
    private val participationId: String,
    private val taskId: String,
    private val date: LocalDate,
) : ViewModel() {

    val uiState = uiStateOf(container.store) { it.focusState() }

    val preferences = container.focusPreferences

    fun now(): Long = container.clock.nowMillis()

    /** What a work timelapse started from focus mode is recorded for. */
    val workLapseTarget: WorkLapseTarget get() = WorkLapseTarget(participationId, taskId, date)

    /** Starts this task's timer, stopping (and saving) any other running timer first. */
    fun start() {
        container.challenges.startTimer(participationId, taskId, date)
    }

    /** Stops the timer and saves the time as an entry. */
    fun pause() {
        if (uiState.value.runningSince != null) container.challenges.stopTimer(userId)
    }

    private fun LocalState.focusState(): FocusUiState {
        val participation = participations.find { it.id == participationId && it.userId == userId && !it.left }
            ?: return FocusUiState(found = false)
        val challenge = challenge(participation.challengeId) ?: return FocusUiState(found = false)
        val today = container.clock.today()
        val task = dayTasksOf(participation, challenge, date, today).find { it.task.id == taskId && it.task.timed }
            ?: return FocusUiState(found = false)
        return FocusUiState(
            found = true,
            challengeTitle = challenge.title,
            taskTitle = task.task.title,
            targetMillis = (task.task.target ?: 0) * MILLIS_PER_MINUTE,
            loggedMillis = task.entries.sumOf { it.durationMillis },
            runningSince = task.runningSince,
            editable = canEditDay(participation, date, today),
        )
    }
}
