package tech.hookin.challengor.data

import tech.hookin.challengor.model.RunningTimer
import com.russhwolf.settings.MapSettings
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.ONGOING_END
import tech.hookin.challengor.domain.StreakDay
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.ui.screens.calendar.calendarTasksOn
import tech.hookin.challengor.ui.screens.mychallenges.challengesOfUser
import tech.hookin.challengor.ui.screens.profile.mosaicOf
import tech.hookin.challengor.ui.screens.stats.StatsSelection
import tech.hookin.challengor.ui.screens.stats.timeStatsUiState
import tech.hookin.challengor.ui.screens.today.todayUiState
import tech.hookin.challengor.ui.screens.today.tracker.projectTask
import tech.hookin.challengor.ui.screens.today.tracker.trackerProjectsOn
import tech.hookin.challengor.ui.screens.today.tracker.trackerSwitchesOf
import tech.hookin.challengor.ui.screens.today.tracker.trackerTasksOn
import tech.hookin.challengor.ui.screens.today.tracker.trackerUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Tracking-only projects: no checklist anywhere, their tasks in the tracker, and the tracker's switches. */
class TrackingOnlyTest {
    private val clock = FakeClock(LocalDate(2026, 11, 30))
    private val container = AppContainer(MapSettings(), clock, photoStorage = FakePhotoStorage(), seedSamples = false)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val repo = container.challenges
    private val state get() = container.store.current
    private val today get() = clock.today()

    private val project = assertNotNull(
        repo.create(
            ChallengeDraft(
                title = "Minijob",
                topicsInput = "work",
                timing = Timing.Ongoing(LocalDate(2026, 1, 1)),
                tasks = mapOf(null to listOf(TaskDraft("Download"), TaskDraft("Meeting"), TaskDraft("Invoices"))),
                visibility = Visibility.LINK_ONLY,
                trackingOnly = true,
            ),
            anna.id,
        ),
    )
    private val habit = assertNotNull(
        repo.create(
            ChallengeDraft(title = "Read", topicsInput = "books", timing = Timing.Relative(30), tasks = mapOf(null to listOf(TaskDraft("Read 10 pages")))),
            anna.id,
        ),
    )
    private fun task(challenge: Challenge, title: String) = state.tasksOf(challenge.id).single { it.title == title }
    private fun trackerTitles() = state.trackerTasksOn(anna.id, today, today).map { it.title }

    @Test
    fun createdAsTrackingOnly() {
        assertTrue(project.trackingOnly)
        // It starts on its own start date, not today, so earlier days can be tracked too.
        assertEquals(LocalDate(2026, 1, 1), state.activeParticipation(project.id, anna.id)!!.startDate)
        assertEquals(ChallengeDraft.from(project, state.tasksOf(project.id)).trackingOnly, true)
    }

    @Test
    fun staysOutOfChecklistPlaces() = runTest {
        // Moments only show challenges with photos, so both get one.
        for (challenge in listOf(habit, project)) {
            container.diary.addPhoto(state.activeParticipation(challenge.id, anna.id)!!.id, today, byteArrayOf(1))
        }
        val todayState = state.todayUiState(anna.id, today, today)
        assertEquals(listOf(habit.id), todayState.active.map { it.challenge.id })
        assertEquals(listOf(habit.id), state.mosaicOf(anna.id, today).map { it.challengeId })
        assertTrue(state.calendarTasksOn(anna.id, today, today).none { it.challenge.id == project.id })
        assertEquals(1, state.badgeFactsOf(anna.id, today, TimeZone.UTC).joined)

        val mine = state.challengesOfUser(anna.id, anna.id, today)
        assertEquals(listOf(project.id), mine.tracking.map { it.challenge.id })
        assertTrue((mine.active + mine.finished + mine.created).none { it.challenge.id == project.id })
        // Other people don't see someone's projects in their profile.
        assertTrue(state.challengesOfUser(anna.id, viewerId = null, today).tracking.isEmpty())
    }

    @Test
    fun yearsOfUntrackedDaysNeverBreakTheStreak() {
        repo.setTaskDone(state.activeParticipation(habit.id, anna.id)!!.id, task(habit, "Read 10 pages").id, today, true)
        val streak = state.streakOf(anna.id, today, TimeZone.UTC)
        assertEquals(1, streak.current)
        assertTrue(streak.days.values.none { it == StreakDay.MISSED })
    }

    @Test
    fun allItsTasksArePickableInTheTracker() {
        assertEquals(listOf("Read 10 pages", "Download", "Meeting", "Invoices").toSet(), trackerTitles().toSet())
        val run = state.activeParticipation(project.id, anna.id)!!
        assertTrue(repo.startTimer(run.id, task(project, "Meeting").id, today))
        clock.advanceMillis(30 * 60_000L)
        repo.stopTimer(anna.id)
        val entry = state.timeEntriesOfUser(anna.id).single()
        assertEquals(task(project, "Meeting").id, entry.taskTemplateId)
        // Picked recently: on top of the picker, and it can be continued.
        val tracker = state.trackerUiState(anna.id, today, clock.nowMillis())
        assertEquals("Meeting", tracker.recent.first().title)
        assertTrue(tracker.days.single().items.single().canContinue)
    }

    @Test
    fun switchedOffChallengesAndTasksLeaveThePickerButKeepTheirTime() {
        val run = state.activeParticipation(project.id, anna.id)!!
        repo.startTimer(run.id, task(project, "Download").id, today)
        clock.advanceMillis(60 * 60_000L)
        repo.stopTimer(anna.id)

        repo.setTaskHiddenInTracker(anna.id, project.id, task(project, "Download").id, hidden = true)
        repo.setTaskHiddenInTracker(anna.id, habit.id, task(habit, "Read 10 pages").id, hidden = true)
        assertEquals(setOf("Meeting", "Invoices"), trackerTitles().toSet())

        repo.setTrackerHidden(anna.id, project.id, hidden = true)
        assertTrue(trackerTitles().isEmpty())
        val switches = state.trackerSwitchesOf(anna.id)
        assertEquals(listOf(habit.id, project.id), switches.map { it.challengeId })
        assertTrue(switches.last().hidden)
        assertTrue(switches.last().tasks.single { it.title == "Download" }.hidden)

        // The time still counts and the entry still shows with its task.
        val stats = state.timeStatsUiState(anna.id, null, StatsSelection.Custom(DateWindow(today, today)), today, clock.nowMillis())
        // The test clock moves a millisecond per reading.
        assertTrue(stats.stats.total in 60 * 60_000L..60 * 60_000L + 10)
        assertEquals("Download", state.trackerUiState(anna.id, today, clock.nowMillis()).days.single().items.single().title)

        repo.setTrackerHidden(anna.id, project.id, hidden = false)
        repo.setTaskHiddenInTracker(anna.id, project.id, task(project, "Download").id, hidden = false)
        assertEquals(setOf("Download", "Meeting", "Invoices"), trackerTitles().toSet())
    }

    @Test
    fun aTypedDescriptionBecomesATaskOfTheChosenProject() {
        val run = state.activeParticipation(project.id, anna.id)!!
        val projects = state.trackerUiState(anna.id, today, clock.nowMillis()).projects
        assertEquals(listOf(project.id), projects.map { it.challengeId })

        val newId = assertNotNull(repo.taskForDescription(run.id, "  EVNO 700   (cam 3) "))
        assertEquals("EVNO 700 (cam 3)", state.tasksOf(project.id).single { it.id == newId }.title)
        assertTrue(repo.startTimer(run.id, newId, today))
        assertEquals(newId, state.runningTimerOf(anna.id)!!.taskTemplateId)

        // The same name again, in any case or spacing, is the same task; a switched-off one comes back.
        repo.setTaskHiddenInTracker(anna.id, project.id, newId, hidden = true)
        assertEquals(newId, repo.taskForDescription(run.id, "evno 700 (CAM 3)"))
        assertFalse(newId in state.activeParticipation(project.id, anna.id)!!.hiddenTaskIds)
        assertEquals(4, state.tasksOf(project.id).size)

        // An ordinary challenge doesn't get tasks this way: it would change its daily checklist.
        assertEquals(null, repo.taskForDescription(state.activeParticipation(habit.id, anna.id)!!.id, "Something"))
        assertEquals(null, repo.taskForDescription(run.id, "   "))
    }

    @Test
    fun anEditedEntryMovesIntoAProjectByItsDescription() {
        // Tracked without a challenge first, then edited: put in Minijob, the description becomes its task.
        repo.startUnassignedTimer(anna.id, "EVNO 700")
        clock.advanceMillis(45 * 60_000L)
        repo.stopTimer(anna.id)
        val entry = state.timeEntriesOfUser(anna.id).single()
        val minijob = state.trackerProjectsOn(anna.id, today, today).single()
        val target = assertNotNull(container.projectTask(minijob, entry.description))
        assertNotNull(
            repo.updateTimeEntry(
                userId = anna.id, entryId = entry.id, startedAt = entry.startedAt, durationMillis = entry.durationMillis,
                taskTemplateId = target.taskId, participationId = target.participationId, date = entry.date,
                unassign = false, description = "",
            ),
        )
        val moved = state.timeEntriesOfUser(anna.id).single()
        assertEquals("EVNO 700", state.tasksOf(project.id).single { it.id == moved.taskTemplateId }.title)
        assertEquals(state.activeParticipation(project.id, anna.id)!!.id, moved.participationId)
        // Days before the project started can't take its time.
        assertTrue(state.trackerProjectsOn(anna.id, LocalDate(2025, 12, 31), today).isEmpty())
    }

    @Test
    fun recentlyUsedProjectsComeFirstAndSwitchedOffOnesAreNotOffered() {
        val other = assertNotNull(
            repo.create(
                ChallengeDraft(
                    title = "Agency", topicsInput = "work", timing = Timing.Ongoing(today),
                    tasks = mapOf(null to listOf(TaskDraft("Calls"))), trackingOnly = true,
                ),
                anna.id,
            ),
        )
        assertEquals(listOf("Agency", "Minijob"), state.trackerUiState(anna.id, today, clock.nowMillis()).projects.map { it.title })
        val run = state.activeParticipation(project.id, anna.id)!!
        repo.startTimer(run.id, task(project, "Meeting").id, today)
        clock.advanceMillis(60_000)
        repo.stopTimer(anna.id)
        assertEquals(listOf("Minijob", "Agency"), state.trackerUiState(anna.id, today, clock.nowMillis()).projects.map { it.title })
        repo.setTrackerHidden(anna.id, other.id, hidden = true)
        assertEquals(listOf("Minijob"), state.trackerUiState(anna.id, today, clock.nowMillis()).projects.map { it.title })
    }

    private fun track(participationId: String, taskId: String, minutes: Long) {
        repo.startTimer(participationId, taskId, today)
        clock.advanceMillis(minutes * 60_000L)
        repo.stopTimer(anna.id)
    }

    @Test
    fun editingADescriptionMovesOnlyThatEntryToTheTaskOfThatName() {
        val run = state.activeParticipation(project.id, anna.id)!!
        val meeting = task(project, "Meeting")
        track(run.id, meeting.id, 10)
        track(run.id, meeting.id, 20)
        val first = state.timeEntriesOfUser(anna.id).first()

        // The editor's path: the new description finds or makes the project's task, then the entry moves.
        val call = assertNotNull(container.projectTask(state.trackerProjectsOn(anna.id, today, today).single(), "Call with Ben"))
        assertNotNull(
            repo.updateTimeEntry(
                anna.id, first.id, first.startedAt, first.durationMillis,
                taskTemplateId = call.taskId, participationId = call.participationId, description = "Call with Ben",
            ),
        )
        val (moved, stayed) = state.timeEntriesOfUser(anna.id).partition { it.id == first.id }
        assertEquals("Call with Ben", state.tasksOf(project.id).single { it.id == moved.single().taskTemplateId }.title)
        assertEquals(meeting.id, stayed.single().taskTemplateId)
        // The task's name is the description: the entry keeps none of its own.
        assertTrue(state.timeEntriesOfUser(anna.id).all { it.description.isEmpty() })
    }

    @Test
    fun theRunningTimerCanBeRetargetedAndKeepsItsStart() {
        repo.startUnassignedTimer(anna.id, "Emails")
        val started = state.runningTimerOf(anna.id)!!.startedAt
        val run = state.activeParticipation(project.id, anna.id)!!

        // Into a project by its description, onto a checklist task, then back to just a text.
        val invoices = task(project, "Invoices")
        assertTrue(repo.retargetTimer(anna.id, run.id, invoices.id, "ignored"))
        state.runningTimerOf(anna.id)!!.let {
            assertEquals(invoices.id, it.taskTemplateId)
            assertEquals("", it.description)
            assertEquals(started, it.startedAt)
        }
        val read = state.activeParticipation(habit.id, anna.id)!!
        assertTrue(repo.retargetTimer(anna.id, read.id, task(habit, "Read 10 pages").id))
        assertEquals(read.id, state.runningTimerOf(anna.id)!!.participationId)
        assertTrue(repo.retargetTimer(anna.id, null, null, "Emails again"))
        state.runningTimerOf(anna.id)!!.let {
            assertEquals(null, it.taskTemplateId)
            assertEquals("Emails again", it.description)
            assertEquals(started, it.startedAt)
        }
        // A blank text or a task of another challenge's run don't fit; nothing changes.
        assertFalse(repo.retargetTimer(anna.id, null, null, "  "))
        assertFalse(repo.retargetTimer(anna.id, run.id, task(habit, "Read 10 pages").id))
        repo.stopTimer(anna.id)
        assertEquals("Emails again", state.timeEntriesOfUser(anna.id).single().description)
    }

    @Test
    fun schema8MovesProjectEntriesWithTheirOwnDescriptionToThatTask() {
        val run = state.activeParticipation(project.id, anna.id)!!
        val read = state.activeParticipation(habit.id, anna.id)!!
        fun entry(id: String, participationId: String, taskId: String, description: String) =
            TimeEntry(id, participationId, taskId, today, 0, 60_000, updatedAt = 0, userId = anna.id, description = description)
        val stored = state.copy(
            timeEntries = listOf(
                entry("a", run.id, task(project, "Meeting").id, "Call with Ben"),
                entry("b", run.id, task(project, "Meeting").id, "  meeting "),
                entry("c", read.id, task(habit, "Read 10 pages").id, "Chapter 3"),
            ),
            schemaVersion = 7,
        )
        val migrated = LocalStore.migrate(stored, today, now = 5)
        val byId = migrated.timeEntries.associateBy { it.id }
        val call = migrated.tasks.single { it.challengeId == project.id && it.title == "Call with Ben" }
        assertEquals(call.id, byId.getValue("a").taskTemplateId)
        assertEquals("", byId.getValue("a").description)
        // Its description was just the task's name: it stays and loses the copy.
        assertEquals(task(project, "Meeting").id, byId.getValue("b").taskTemplateId)
        assertEquals("", byId.getValue("b").description)
        // A checklist challenge gets no new tasks; its entry is left as it was.
        assertEquals(stored.timeEntries.single { it.id == "c" }, byId.getValue("c"))
        assertEquals(state.tasksOf(habit.id), migrated.tasksOf(habit.id))
    }

    @Test
    fun aSearchedNameBecomesANewProjectOrFindsTheOneThere() {
        val added = assertNotNull(repo.createProject(anna.id, "  Bäder   Aachen "))
        assertEquals("Bäder Aachen", added.title)
        assertTrue(added.trackingOnly)
        assertEquals(Timing.Ongoing(today), added.timing)
        // Right away in the tracker's projects, never on Today.
        assertTrue(state.trackerProjectsOn(anna.id, today, today).any { it.challengeId == added.id })
        assertTrue(state.todayUiState(anna.id, today, today).active.none { it.challenge.id == added.id })

        // The same name again is that project, switched on again if it was off; an existing one too.
        repo.setTrackerHidden(anna.id, added.id, hidden = true)
        assertEquals(added.id, repo.createProject(anna.id, "bäder aachen")?.id)
        assertFalse(state.activeParticipation(added.id, anna.id)!!.trackerHidden)
        assertEquals(project.id, repo.createProject(anna.id, "MINIJOB")?.id)
        assertEquals(null, repo.createProject(anna.id, "   "))
        // A checklist challenge's name doesn't count as a project.
        assertTrue(repo.createProject(anna.id, "Read")!!.id != habit.id)
    }

    @Test
    fun oldClockifyImportsAreConvertedBySchema7() {
        val start = LocalDate(2022, 3, 15)
        val old = Challenge(
            id = "clockify-c-abc", creatorId = anna.id, title = "work", description = "", topics = listOf("clockify"),
            visibility = Visibility.LINK_ONLY, scheduleMode = ScheduleMode.DAILY_REPEAT,
            timing = Timing.Fixed(start, LocalDate(2023, 1, 1)), createdAt = 0, updatedAt = 0,
        )
        val recent = old.copy(id = "clockify-c-def", title = "Minijob")
        fun run(c: Challenge) = Participation("p-${c.id}", c.id, anna.id, start, LocalDate(2023, 1, 1), 0, 0)
        fun neverDue(c: Challenge) = TaskTemplate("t-${c.id}", c.id, null, "Task", 0, 0, activeFrom = start, activeUntil = start.minus(1, DateTimeUnit.DAY))
        fun entry(c: Challenge, date: LocalDate) = TimeEntry("e-${c.id}", "p-${c.id}", "t-${c.id}", date, 0, 3_600_000, updatedAt = 0, userId = anna.id)
        val stored = state.copy(
            challenges = state.challenges + old + recent,
            participations = state.participations + run(old) + run(recent),
            tasks = state.tasks + neverDue(old) + neverDue(recent),
            timeEntries = listOf(entry(old, LocalDate(2022, 5, 1)), entry(recent, today.minus(3, DateTimeUnit.DAY))),
            schemaVersion = 6,
        )

        val migrated = LocalStore.migrate(stored, today)
        val byId = migrated.challenges.associateBy { it.id }
        assertTrue(byId.getValue(old.id).trackingOnly && byId.getValue(recent.id).trackingOnly)
        assertEquals(Timing.Ongoing(start), byId.getValue(old.id).timing)
        assertFalse(byId.getValue(project.id).let { it.timing is Timing.Fixed })
        val runs = migrated.participations.associateBy { it.challengeId }
        assertEquals(ONGOING_END, runs.getValue(old.id).endDate)
        assertTrue(runs.getValue(old.id).trackerHidden)
        assertFalse(runs.getValue(recent.id).trackerHidden)
        assertTrue(migrated.tasks.filter { it.challengeId in setOf(old.id, recent.id) }.all { it.activeFrom == null && it.activeUntil == null })
        // Ordinary challenges are left alone.
        assertEquals(state.challenges.single { it.id == habit.id }, byId.getValue(habit.id))
    }

    @Test
    fun schema8GivesEveryDeviceTheSameNewTaskIds() {
        val run = state.activeParticipation(project.id, anna.id)!!
        val stored = state.copy(
            timeEntries = listOf(
                TimeEntry("a", run.id, task(project, "Meeting").id, today, 0, 60_000, updatedAt = 0, userId = anna.id, description = "Call with Ben"),
            ),
            runningTimers = listOf(
                RunningTimer(run.id, task(project, "Meeting").id, today, 0, userId = anna.id, description = "Planning"),
            ),
            schemaVersion = 7,
        )
        val first = LocalStore.migrate(stored, today, now = 5)
        val second = LocalStore.migrate(stored, today, now = 5)
        fun newTasks(s: LocalState) = s.tasks.filter { it.challengeId == project.id && it.title in setOf("Call with Ben", "Planning") }
        assertEquals(2, newTasks(first).size)
        assertEquals(newTasks(first), newTasks(second))
        assertEquals(schema8TaskId(project.id, "Call with Ben"), newTasks(first).single { it.title == "Call with Ben" }.id)
        assertEquals(first, second)
        assertEquals(5L, first.timerUpdatedAt[anna.id], "the moved timer is stamped")
    }
}
