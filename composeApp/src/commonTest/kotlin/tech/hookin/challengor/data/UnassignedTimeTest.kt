package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.StatsPeriod
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.completionId
import tech.hookin.challengor.ui.screens.stats.NO_CHALLENGE_GROUP_ID
import tech.hookin.challengor.ui.screens.stats.NO_CHALLENGE_TITLE
import tech.hookin.challengor.ui.screens.stats.StatsSelection
import tech.hookin.challengor.ui.screens.stats.timeStatsUiState
import tech.hookin.challengor.ui.screens.today.todayUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Time tracked without a challenge, and the move of the old everyday tasks' time to it (schema 6). */
class UnassignedTimeTest {
    private val clock = FakeClock(LocalDate(2026, 1, 5))
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val bob = assertNotNull(container.auth.register("Bob", "bob@example.com", "secret1"))
    private val repo = container.challenges
    private val state get() = container.store.current
    private val minute = 60_000L

    private val challenge = assertNotNull(
        repo.create(
            ChallengeDraft(
                title = "Write daily",
                topicsInput = "writing",
                timing = Timing.Relative(10),
                tasks = mapOf(null to listOf(TaskDraft("Journal", measured = true, timed = true, target = "10"), TaskDraft("Stretch"))),
            ),
            anna.id,
        ),
    )
    private val participation = assertNotNull(state.activeParticipation(challenge.id, anna.id))
    private val journal = state.tasksOf(challenge.id).first { it.title == "Journal" }

    /** Tracks [minutes] without a challenge, ending now. */
    private fun trackUnassigned(description: String, minutes: Long) = run {
        assertTrue(repo.startUnassignedTimer(anna.id, description))
        clock.advanceMillis(minutes * minute)
        assertNotNull(repo.stopTimer(anna.id))
    }

    @Test
    fun unassignedTimeCountsForNoTask() {
        clock.advanceMillis(9 * 60 * minute)
        val entry = trackUnassigned("Emails", 30)
        assertNull(entry.participationId)
        assertEquals("Emails", entry.description)
        assertEquals(anna.id, entry.userId)
        assertTrue(state.completions.isEmpty(), "no task got the time")
        assertEquals(0, state.todayUiState(anna.id, clock.today(), clock.today()).tasksDone)
        assertEquals(listOf(entry), state.timeEntriesOfUser(anna.id))
        assertTrue(state.timeEntriesOfUser(bob.id).isEmpty())
    }

    @Test
    fun unassignedEntryCanBeEditedAndDeletedOnlyByItsUser() {
        clock.advanceMillis(9 * 60 * minute)
        val entry = trackUnassigned("Emails", 30)
        val now = clock.nowMillis()
        assertTrue(state.canEditTimeEntry(entry, anna.id, clock.today(), now))
        assertFalse(state.canEditTimeEntry(entry, bob.id, clock.today(), now))
        assertNull(repo.updateTimeEntry(bob.id, entry.id, entry.startedAt, 10 * minute))

        val updated = assertNotNull(
            repo.updateTimeEntry(anna.id, entry.id, entry.startedAt, 20 * minute, description = " Inbox zero "),
        )
        assertEquals(20 * minute, updated.durationMillis)
        assertEquals("Inbox zero", updated.description)
        assertNull(updated.participationId, "still without a task")
        assertNull(repo.updateTimeEntry(anna.id, entry.id, entry.startedAt, 24 * 60 * minute), "can't end in the future")

        assertTrue(repo.deleteTimeEntry(entry.id))
        assertTrue(state.timeEntriesOfUser(anna.id).isEmpty())
    }

    @Test
    fun manualEntryWithoutATask() {
        clock.advanceMillis(12 * 60 * minute)
        val start = clock.today().toEpochDays() * 86_400_000L + 8 * 60 * minute
        val entry = assertNotNull(repo.addManualEntry(anna.id, null, null, clock.today(), start, 20 * minute, "Planning"))
        assertEquals("Planning", entry.description)
        assertNull(entry.taskTemplateId)
        assertNull(repo.addManualEntry(anna.id, participation.id, null, clock.today(), start, 20 * minute), "both ids or none")
    }

    @Test
    fun assigningLaterRecomputesTheAmountAndUnassigningTakesItBack() {
        clock.advanceMillis(9 * 60 * minute)
        val entry = trackUnassigned("Writing", 12)
        val id = completionId(participation.id, journal.id, clock.today())
        assertNull(state.completions.find { it.id == id })

        val assigned = assertNotNull(
            repo.updateTimeEntry(
                anna.id, entry.id, entry.startedAt, entry.durationMillis,
                taskTemplateId = journal.id, participationId = participation.id,
            ),
        )
        assertEquals(participation.id, assigned.participationId)
        // With a task, the task's name is the description: the entry keeps no text of its own.
        assertEquals("", assigned.description)
        val done = assertNotNull(state.completions.find { it.id == id })
        assertEquals(12, done.amount)
        assertTrue(done.done)

        assertNotNull(repo.updateTimeEntry(anna.id, entry.id, entry.startedAt, entry.durationMillis, unassign = true))
        assertEquals(0, state.completions.find { it.id == id }?.amount)
        assertNull(state.timeEntries.single().participationId)
        // Taken off the task, it keeps the task's name instead of going nameless.
        assertEquals(journal.title, state.timeEntries.single().description)
    }

    @Test
    fun statsShowANoChallengeGroupWithAllChallengesOnly() {
        clock.advanceMillis(9 * 60 * minute)
        trackUnassigned("Emails", 30)
        assertTrue(repo.startTimer(participation.id, journal.id, clock.today()))
        clock.advanceMillis(15 * minute)
        repo.stopTimer(anna.id)

        val all = state.timeStatsUiState(anna.id, null, StatsSelection.Period(StatsPeriod.WEEK, clock.today()), clock.today(), clock.nowMillis())
        val groups = all.stats.groups.associate { it.id to it.title }
        assertEquals(mapOf(challenge.id to challenge.title, NO_CHALLENGE_GROUP_ID to NO_CHALLENGE_TITLE), groups)
        assertEquals(30L, all.stats.groups.first { it.id == NO_CHALLENGE_GROUP_ID }.millis / minute)
        assertTrue("Emails" in all.entryLabels.values)

        val one = state.timeStatsUiState(anna.id, challenge.id, StatsSelection.Period(StatsPeriod.WEEK, clock.today()), clock.today(), clock.nowMillis())
        assertEquals(listOf(journal.id), one.stats.groups.map { it.id })
    }

    @Test
    fun migrationTurnsEverydayTimeIntoUnassignedEntries() {
        clock.advanceMillis(9 * 60 * minute)
        val read = assertNotNull(container.personalTasks.addTask(anna.id, "Read"))
        val personal = assertNotNull(state.personalParticipationOf(anna.id))
        assertTrue(repo.setTaskDone(personal.id, read.id, clock.today(), true))
        assertTrue(repo.startTimer(personal.id, read.id, clock.today()))
        clock.advanceMillis(20 * minute)
        repo.stopTimer(anna.id)
        assertTrue(repo.startTimer(personal.id, read.id, clock.today()))
        repo.addManualMinutes(participation.id, journal.id, clock.today(), 5)
        // As stored by schema 5: no users on entries and timers.
        val old = state.copy(
            schemaVersion = 5,
            timeEntries = state.timeEntries.map { it.copy(userId = "") },
            runningTimers = state.runningTimers.map { it.copy(userId = "") },
        )

        val migrated = LocalStore.migrate(old, clock.today(), clock.nowMillis())

        assertEquals(LocalState.SCHEMA_VERSION, migrated.schemaVersion)
        val (unassigned, assigned) = migrated.timeEntries.partition { it.participationId == null }
        assertEquals(listOf("Read"), unassigned.map { it.description })
        assertNull(unassigned.single().taskTemplateId)
        assertEquals(listOf(journal.id), assigned.map { it.taskTemplateId }, "challenge time stays")
        assertTrue(migrated.timeEntries.all { it.userId == anna.id })
        val timer = assertNotNull(migrated.runningTimerOf(anna.id), "the running timer keeps running")
        assertNull(timer.participationId)
        assertEquals("Read", timer.description)

        assertNull(migrated.personalChallengeOf(anna.id))
        assertTrue(migrated.tasks.filter { it.challengeId == personal.challengeId }.all { it.deleted })
        assertTrue(migrated.participations.single { it.id == personal.id }.left)
        assertTrue(migrated.completions.filter { it.participationId == personal.id }.none { it.done })
        assertNull(migrated.todayUiState(anna.id, clock.today(), clock.today()).personal)
        assertEquals(migrated, LocalStore.migrate(migrated, clock.today(), clock.nowMillis()), "runs once")
    }

    @Test
    fun oldBackupWithEverydayTasksIsConverted() {
        clock.advanceMillis(9 * 60 * minute)
        val read = assertNotNull(container.personalTasks.addTask(anna.id, "Read"))
        val personal = assertNotNull(state.personalParticipationOf(anna.id))
        assertTrue(repo.startTimer(personal.id, read.id, clock.today()))
        clock.advanceMillis(20 * minute)
        repo.stopTimer(anna.id)
        container.store.update { s -> s.copy(schemaVersion = 5, timeEntries = s.timeEntries.map { it.copy(userId = "") }) }
        val backup = container.transfer.exportBackup()

        val fresh = testContainer(clock = clock)
        assertIs<BackupImport.Restored>(fresh.transfer.importBackup(backup))
        val restored = fresh.store.current
        val entry = restored.timeEntries.single()
        assertNull(entry.participationId)
        assertEquals("Read", entry.description)
        assertEquals(anna.id, entry.userId)
        assertNull(restored.personalChallengeOf(anna.id))
    }

    @Test
    fun backupKeepsUnassignedEntriesOfKnownUsersOnly() {
        clock.advanceMillis(9 * 60 * minute)
        trackUnassigned("Emails", 10)
        container.store.update { s ->
            s.copy(timeEntries = s.timeEntries + s.timeEntries.single().copy(id = "stranger", userId = "nobody"))
        }
        val fresh = testContainer(clock = clock)
        assertEquals(BackupImport.Restored(skipped = 1), fresh.transfer.importBackup(container.transfer.exportBackup()))
        assertEquals(listOf("Emails"), fresh.store.current.timeEntries.map { it.description })
    }
}
