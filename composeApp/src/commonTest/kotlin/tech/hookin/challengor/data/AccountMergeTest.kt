package tech.hookin.challengor.data

import tech.hookin.challengor.data.sync.mergeStates
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.StreakFreeze
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.UserProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class AccountMergeTest {
    private val clock = FakeClock()
    private val app = testContainer(clock = clock)

    private fun newChallenge(title: String, creator: UserProfile): Challenge = assertNotNull(
        app.challenges.create(
            ChallengeDraft(
                title = title,
                topicsInput = "merge",
                timing = Timing.Relative(10),
                tasks = mapOf(null to listOf(TaskDraft("Step"))),
            ),
            creator.id,
        ),
    )

    /** Anna with a challenge, a ticked task, a time entry, a running timer, an event and a freeze; then Ben. */
    private fun twoProfiles(): Pair<UserProfile, UserProfile> {
        val anna = assertNotNull(app.auth.createLocalProfile("Anna"))
        val challenge = newChallenge("Run", anna)
        val participation = assertNotNull(app.store.current.activeParticipation(challenge.id, anna.id))
        val task = app.store.current.tasksOf(challenge.id).first()
        assertTrue(app.challenges.setTaskDone(participation.id, task.id, clock.today(), true))
        assertTrue(app.challenges.startUnassignedTimer(anna.id, "Emails"))
        clock.advanceMillis(60_000)
        assertNotNull(app.challenges.stopTimer(anna.id))
        assertTrue(app.challenges.startUnassignedTimer(anna.id, "Reading"))
        assertNotNull(app.calendar.create(anna.id, EventInput("Meeting", clock.today())))
        app.store.update { it.copy(streakFreezes = listOf(StreakFreeze("f1", anna.id, clock.today()))) }
        val ben = assertNotNull(app.auth.createLocalProfile("Ben"))
        return anna to ben
    }

    @Test
    fun mergingMovesEverythingOfTheOldProfileAndStampsIt() {
        val (anna, ben) = twoProfiles()
        val before = app.store.current
        val now = 9_000_000_000_000L

        val merged = before.withAccountMerged(anna.id, ben.id, now)

        val old = merged.accounts.single { it.id == anna.id }
        assertEquals(ben.id, old.mergedInto)
        assertEquals(now, old.updatedAt)
        assertTrue(merged.participations.none { it.userId == anna.id })
        assertTrue(merged.participations.all { it.userId == ben.id && it.updatedAt == now })
        assertTrue(merged.challenges.all { it.creatorId == ben.id && it.updatedAt == now })
        assertTrue(merged.timeEntries.isNotEmpty() && merged.timeEntries.all { it.userId == ben.id && it.updatedAt == now })
        assertEquals(listOf(ben.id), merged.runningTimers.map { it.userId })
        assertEquals("Reading", merged.runningTimers.single().description)
        assertEquals(now, merged.timerUpdatedAt[ben.id])
        assertFalse(anna.id in merged.timerUpdatedAt)
        assertTrue(merged.calendarEvents.all { it.ownerId == ben.id && it.updatedAt == now })
        assertEquals(ben.id, merged.streakFreezes.single().userId)
        // Completions belong to the participation, which kept its id.
        assertEquals(before.completions, merged.completions)
        assertEquals(ben.id, merged.currentUserId)
        assertEquals(listOf(ben.id), merged.activeAccounts().map { it.id })
    }

    @Test
    fun mergingAgainChangesNothing() {
        val (anna, ben) = twoProfiles()
        val merged = app.store.current.withAccountMerged(anna.id, ben.id, 1_000_000_000_000L)

        assertEquals(merged, merged.withAccountMerged(anna.id, ben.id, 2_000_000_000_000L))
        assertSame(merged, merged.withMergedAccountsResolved())
    }

    @Test
    fun theCurrentUserMovesAlongAndTheOldNameIsFree() {
        val (anna, ben) = twoProfiles()
        app.store.update { it.copy(currentUserId = anna.id).withAccountMerged(anna.id, ben.id, clock.nowMillis()) }

        assertEquals(ben.id, app.store.current.currentUserId)
        assertFalse(app.auth.isNameTaken("Anna"))
        assertTrue(app.auth.isNameTaken("Ben"))
    }

    @Test
    fun samplesAndUnknownProfilesAreNeverMerged() {
        val (anna, _) = twoProfiles()
        val state = app.store.current
        assertEquals(state, state.withAccountMerged(anna.id, "nobody", 5))
        assertEquals(state, state.withAccountMerged(anna.id, anna.id, 5))
        val withSample = state.copy(accounts = state.accounts + state.accounts.first().copy(id = "sample-user-x"))
        assertEquals(withSample, withSample.withAccountMerged("sample-user-x", anna.id, 5))
    }

    @Test
    fun recordsWrittenUnderTheOldProfileLaterMoveOnTheNextSyncMerge() {
        val (anna, ben) = twoProfiles()
        val offline = app.store.current
        val merged = offline.withAccountMerged(anna.id, ben.id, clock.nowMillis())
        // The offline device still writes as Anna, after the merge.
        clock.advanceMillis(60_000)
        assertNotNull(app.calendar.create(anna.id, EventInput("Written offline", clock.today())))
        val written = app.store.current

        val result = mergeStates(merged, listOf(written))

        val event = result.calendarEvents.single { it.title == "Written offline" }
        assertEquals(ben.id, event.ownerId)
        // Its change time stays, so every device makes the same record and a later edit still wins.
        assertEquals(written.calendarEvents.single { it.title == "Written offline" }.updatedAt, event.updatedAt)
        assertTrue(result.participations.all { it.userId == ben.id })
        assertEquals(ben.id, result.accounts.single { it.id == anna.id }.mergedInto)
        // The offline device's own merge ends up the same.
        assertEquals(result.calendarEvents.toSet(), mergeStates(written, listOf(merged)).calendarEvents.toSet())
        assertSame(result, mergeStates(result, listOf(written, merged)))
    }

    @Test
    fun chainsAreFollowedAndCyclesKeepTheNewestMerge() {
        fun account(id: String, into: String?, at: Long) =
            LocalAccount(id, id, "", 0, Role.USER, "", "", mergedInto = into, updatedAt = at)
        val accounts = listOf(
            account("a", "b", 1),
            account("b", "a", 2),
            account("c", "a", 3),
            account("d", "unknown", 4),
            account("e", "e", 5),
        )

        // a -> b is the older merge, so it gives way; b -> a, the newer one, holds.
        assertEquals(mapOf("b" to "a", "c" to "a"), mergeTargets(accounts))
        val resolved = accounts.withMergeTargetsResolved()
        assertEquals(listOf(null, "a", "a", null, null), resolved.map { it.mergedInto })
        assertSame(resolved, resolved.withMergeTargetsResolved())
    }

    @Test
    fun importsDropUnknownTargetsBreakCyclesAndMoveRecords() {
        val (anna, ben) = twoProfiles()
        val state = app.store.current
        val broken = state.copy(
            currentUserId = ben.id,
            accounts = state.accounts.map {
                when (it.id) {
                    anna.id -> it.copy(mergedInto = ben.id, updatedAt = 10)
                    ben.id -> it.copy(mergedInto = anna.id, updatedAt = 20)
                    else -> it
                }
            } + state.accounts.first().copy(id = "cleo", name = "Cleo", mergedInto = "missing"),
        )

        val sanitized = assertNotNull(sanitizeBackupState(broken, { Role.USER }, mutableListOf())).state

        val byId = sanitized.accounts.associateBy { it.id }
        assertNull(byId.getValue(anna.id).mergedInto)
        assertEquals(anna.id, byId.getValue(ben.id).mergedInto)
        assertNull(byId.getValue("cleo").mergedInto)
        assertEquals(anna.id, sanitized.currentUserId)
        assertTrue(sanitized.participations.all { it.userId == anna.id })
    }

    @Test
    fun deletingEverywhereStampsEveryRecordButKeepsSamples() {
        val (anna, _) = twoProfiles()
        app.store.update { SampleData.seed(it, clock.today(), clock.nowMillis()) }
        val now = 9_000_000_000_000L

        val deleted = app.store.current.withAllDataDeletedEverywhere(now)

        val (samples, own) = deleted.challenges.partition { SampleData.isSample(it.id) }
        assertTrue(samples.isNotEmpty() && samples.none { it.deleted })
        assertTrue(own.isNotEmpty() && own.all { it.deleted && it.updatedAt == now })
        assertTrue(deleted.participations.filter { it.userId == anna.id }.all { it.left && it.updatedAt == now })
        assertTrue(deleted.participations.filter { it.userId.startsWith("sample-") }.none { it.left })
        assertTrue(deleted.completions.all { !it.done })
        assertTrue(deleted.timeEntries.all { it.deleted })
        assertTrue(deleted.calendarEvents.all { it.deleted })
        assertTrue(deleted.runningTimers.isEmpty())
        assertEquals(now, deleted.timerUpdatedAt[anna.id])
        assertEquals(app.store.current.accounts, deleted.accounts)
    }
}
