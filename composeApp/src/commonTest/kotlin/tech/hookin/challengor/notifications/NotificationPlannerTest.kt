package tech.hookin.challengor.notifications

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.isoDayNumber
import kotlinx.datetime.plus
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.ReminderSettings
import tech.hookin.challengor.model.Timing
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NotificationPlannerTest {
    private val clock = FakeClock()
    private val app = testContainer(clock = clock)
    private val me = assertNotNull(app.auth.createLocalProfile("Anna"))
    private val utc = TimeZone.UTC
    private val hour = 3_600_000L

    private val challenge = assertNotNull(
        app.challenges.create(
            ChallengeDraft(
                title = "Run",
                topicsInput = "Sport",
                timing = Timing.Relative(10),
                tasks = mapOf(null to listOf(TaskDraft("Run 5 km"), TaskDraft("Stretch"))),
            ),
            me.id,
        ),
    )
    private val participation get() = assertNotNull(app.store.current.activeParticipation(challenge.id, me.id))

    private fun plan(settings: NotificationSettings = NotificationSettings(), days: Int = 2) =
        NotificationPlanner.plan(app.store.current, settings, clock.nowMillis(), utc, days)

    private fun List<PlannedNotification>.ofKind(kind: NotificationKind) = filter { it.slot.kind == kind }

    @Test
    fun morningOverviewListsTodaysOpenTasks() {
        val morning = plan().ofKind(NotificationKind.MORNING).first()

        assertEquals(clock.date, morning.slot.date)
        assertEquals(8 * hour, morning.fireAtMillis - clock.date.toEpochDays() * 24 * hour)
        assertEquals(listOf("Run 5 km", "Stretch"), morning.lines)
        assertEquals(2, morning.actions.size)
    }

    @Test
    fun everyOpenTaskCanBeTickedOffBeyondTheThreeButtons() {
        val tasks = (1..5).map { TaskDraft("Task $it") }
        val big = assertNotNull(
            app.challenges.create(
                ChallengeDraft(title = "Five", topicsInput = "x", timing = Timing.Relative(5), tasks = mapOf(null to tasks)),
                me.id,
            ),
        )
        val morning = plan().ofKind(NotificationKind.MORNING).first()
        val five = morning.openTasks.filter { it.challenge == big.title }

        assertEquals(NotificationPlanner.MAX_ACTIONS, morning.actions.size)
        assertEquals((1..5).map { "Task $it" }, five.map { it.title })
        assertTrue(five.all { it.done != null && it.timer == null })
    }

    @Test
    fun openTasksSayWhetherTheChallengeTakesNotesAndPhotos() {
        val quiet = assertNotNull(
            app.challenges.create(
                ChallengeDraft(
                    title = "Quiet",
                    topicsInput = "x",
                    timing = Timing.Relative(5),
                    tasks = mapOf(null to listOf(TaskDraft("Breathe"))),
                    notesEnabled = false,
                    photosEnabled = false,
                ),
                me.id,
            ),
        )
        val tasks = plan().ofKind(NotificationKind.MORNING).first().openTasks

        assertTrue(tasks.filter { it.challenge == quiet.title }.none { it.notesEnabled || it.photosEnabled })
        assertTrue(tasks.filter { it.challenge == challenge.title }.all { it.notesEnabled && it.photosEnabled })
    }

    @Test
    fun doneTasksAreLeftOutAndNothingIsPlannedWhenAllIsDone() {
        val tasks = app.store.current.tasks.filter { it.challengeId == challenge.id }
        app.challenges.setTaskDone(participation.id, tasks[0].id, clock.date, true)
        assertEquals(listOf("Stretch"), plan().ofKind(NotificationKind.MORNING).first { it.slot.date == clock.date }.lines)

        app.challenges.setTaskDone(participation.id, tasks[1].id, clock.date, true)
        assertTrue(plan().none { it.slot.date == clock.date })
    }

    @Test
    fun pastSlotsAreSkippedButARunningCountdownStays() {
        clock.advanceMillis(23 * hour) // 23:00, within the countdown that starts at 22:00
        val today = plan().filter { it.slot.date == clock.date }

        assertTrue(today.ofKind(NotificationKind.MORNING).isEmpty())
        val countdown = today.ofKind(NotificationKind.COUNTDOWN).single()
        assertTrue(countdown.fireAtMillis <= clock.nowMillis())
        assertEquals(clock.date.plus(1, DateTimeUnit.DAY).toEpochDays() * 24 * hour, countdown.countdownToMillis)
    }

    @Test
    fun countdownStartsAtTheChosenTime() {
        val settings = NotificationSettings(morningEnabled = false, countdownMinute = 21 * 60 + 30)
        val countdown = plan(settings).ofKind(NotificationKind.COUNTDOWN).first { it.slot.date == clock.date }

        assertEquals(21 * hour + 30 * 60_000, countdown.fireAtMillis - clock.date.toEpochDays() * 24 * hour)

        clock.advanceMillis(21 * hour + 45 * 60_000) // 21:45: started, still running
        assertTrue(plan(settings).ofKind(NotificationKind.COUNTDOWN).any { it.slot.date == clock.date })
    }

    @Test
    fun countdownTimeIsKeptBetweenNoonAndQuarterToMidnight() {
        assertEquals(12 * 60, NotificationSettings(countdownMinute = 6 * 60).normalized().countdownMinute)
        assertEquals(23 * 60 + 45, NotificationSettings(countdownMinute = 23 * 60 + 59).normalized().countdownMinute)
        assertEquals(20 * 60, NotificationSettings(countdownMinute = 20 * 60).normalized().countdownMinute)
    }

    @Test
    fun turnedOffMeansNothing() {
        val off = NotificationSettings(morningEnabled = false, countdownEnabled = false)
        assertTrue(plan(off).isEmpty())
    }

    @Test
    fun challengeRemindersFollowTheirWeekdaysAndTimes() {
        val todayIso = clock.date.dayOfWeek.isoDayNumber
        app.challenges.setReminders(
            participation.id,
            ReminderSettings(enabled = true, minutesOfDay = listOf(18 * 60, 12 * 60), weekdays = setOf(todayIso)),
        )

        val reminders = plan(days = 7).ofKind(NotificationKind.REMINDER)

        assertEquals(2, reminders.size)
        assertTrue(reminders.all { it.slot.date == clock.date && it.title == "Run" })
        assertEquals(listOf(12 * 60, 18 * 60), reminders.map { it.slot.minuteOfDay })
    }

    @Test
    fun leftChallengesAndLoggedOutUsersGetNothing() {
        app.challenges.leave(challenge.id, me.id)
        assertTrue(plan().isEmpty())
    }

    @Test
    fun actionFromNotificationTicksTheTask() {
        val morning = plan().ofKind(NotificationKind.MORNING).first()
        app.notifications.handle(morning.actions.first())

        val after = assertNotNull(app.notifications.current(morning.slot))
        assertEquals(listOf("Stretch"), after.lines)
        app.notifications.handle(after.actions.single())
        assertNull(app.notifications.current(morning.slot))
    }

    @Test
    fun slotIdsAreStable() {
        assertEquals(plan().map { it.id }, plan().map { it.id })
    }
}
