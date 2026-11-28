package tech.hookin.challengor.notifications

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.datetime.TimeZone
import tech.hookin.challengor.data.AppClock
import tech.hookin.challengor.data.AppPreferences
import tech.hookin.challengor.data.ChallengeRepository
import tech.hookin.challengor.data.LocalStore
import tech.hookin.challengor.data.challenge
import tech.hookin.challengor.ui.screens.today.dayTasksOf

/**
 * Keeps the platform's notifications in line with the data: every change to tasks, reminders or
 * settings re-plans them. Also runs what the user taps in a notification.
 */
class NotificationCenter(
    private val store: LocalStore,
    private val preferences: AppPreferences,
    private val challenges: ChallengeRepository,
    private val clock: AppClock,
    private val scheduler: NotificationScheduler,
    private val timeZone: () -> TimeZone = { TimeZone.currentSystemDefault() },
) {
    private val refreshes = MutableStateFlow(0)

    /** What is planned right now, from the current state. */
    fun plan(): List<PlannedNotification> = NotificationPlanner.plan(
        state = store.current,
        settings = preferences.notifications.value,
        nowMillis = clock.nowMillis(),
        timeZone = timeZone(),
        days = scheduler.daysAhead,
    )

    /** Starts following the data. Call once per process. */
    @OptIn(FlowPreview::class)
    fun start(scope: CoroutineScope) {
        if (scheduler.daysAhead == 0) return
        combine(store.state, preferences.notifications, refreshes) { _, _, _ -> Unit }
            .debounce(SYNC_DELAY_MILLIS)
            .map { plan() }
            .distinctUntilChanged()
            .onEach(scheduler::sync)
            .launchIn(scope)
    }

    /** Plans and syncs right away, for callers that may not live long enough for [start]'s debounce (alarms, boot). */
    fun syncNow() = scheduler.sync(plan())

    /** Re-plans although no data changed: after a notification fired, the time zone changed or the app came back. */
    fun refresh() = refreshes.update { it + 1 }

    /** The notification for [slot] with what is open now, or `null` if everything is done. */
    fun current(slot: NotificationSlot): PlannedNotification? {
        val zone = timeZone()
        return NotificationPlanner.build(slot, store.current, clock.today(), zone)
    }

    /** Runs a button tapped in a notification. Days that can't be edited anymore are left alone. */
    fun handle(action: NotificationAction) {
        when (action) {
            is NotificationAction.MarkTaskDone -> {
                val state = store.current
                val participation = state.participations.find { it.id == action.participationId && !it.left } ?: return
                val challenge = state.challenge(participation.challengeId) ?: return
                val task = state.dayTasksOf(participation, challenge, action.date, clock.today())
                    .find { it.task.id == action.taskId } ?: return
                if (task.task.isMeasurable) {
                    challenges.logAmount(action.participationId, action.taskId, action.date, task.dueAmount)
                } else {
                    challenges.setTaskDone(action.participationId, action.taskId, action.date, true)
                }
            }
            is NotificationAction.ToggleTimer -> {
                val state = store.current
                val participation = state.participations.find { it.id == action.participationId && !it.left } ?: return
                val running = state.runningTimers.find { it.participationId == action.participationId }
                if (running != null && running.taskTemplateId == action.taskId && running.date == action.date) {
                    challenges.stopTimer(participation.userId)
                } else {
                    challenges.startTimer(action.participationId, action.taskId, action.date)
                }
            }
        }
    }

    private companion object {
        const val SYNC_DELAY_MILLIS = 500L
    }
}
