package tech.hookin.challengor.data.sync

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.LocalAccount
import tech.hookin.challengor.data.LocalState
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.tasksOf
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.ProfileImage
import tech.hookin.challengor.model.ProgressPhoto
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.RunningTimer
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.StreakFreeze
import tech.hookin.challengor.model.Timelapse
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.model.completionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class StateMergeTest {
    private val day = LocalDate(2026, 1, 1)

    private fun challenge(id: String, updatedAt: Long, title: String = "Challenge", deleted: Boolean = false) = Challenge(
        id = id, creatorId = "u1", title = title, description = "", topics = emptyList(), visibility = Visibility.PUBLIC,
        scheduleMode = ScheduleMode.DAILY_REPEAT, timing = Timing.Relative(10), createdAt = 0, updatedAt = updatedAt,
        deleted = deleted,
    )

    private fun account(id: String, name: String, updatedAt: Long, avatar: ProfileImage? = null) = LocalAccount(
        id = id, name = name, email = "", createdAt = 0, role = Role.USER, passwordHash = "", salt = "",
        avatar = avatar, updatedAt = updatedAt,
    )

    private fun photo(id: String, updatedAt: Long, file: String?, width: Int = 10) = ProgressPhoto(
        id = id, participationId = "p1", date = day, localFile = file, thumbnailFile = file?.let { "thumb-$it" },
        width = width, height = 10, createdAt = 0, updatedAt = updatedAt,
    )

    private fun timer(user: String, startedAt: Long) = RunningTimer(date = day, startedAt = startedAt, userId = user, description = "Work")

    private fun state(vararg challenges: Challenge) = LocalState(challenges = challenges.toList(), schemaVersion = LocalState.SCHEMA_VERSION)

    @Test
    fun theNewerEditWins() {
        val local = state(challenge("c1", 1, "Old"), challenge("c2", 5, "Mine"))
        val remote = state(challenge("c1", 2, "New"), challenge("c2", 4, "Theirs"))
        val merged = mergeStates(local, listOf(remote))
        assertEquals("New", merged.challenges.single { it.id == "c1" }.title)
        assertEquals("Mine", merged.challenges.single { it.id == "c2" }.title)
    }

    @Test
    fun aTieKeepsTheLocalRecord() {
        val local = state(challenge("c1", 5, "Mine"))
        val merged = mergeStates(local, listOf(state(challenge("c1", 5, "Theirs"))))
        assertSame(local, merged)
    }

    @Test
    fun softDeletesAndNewRecordsSync() {
        val local = state(challenge("c1", 1))
        val remote = state(challenge("c1", 2, deleted = true), challenge("c0", 1, "New"))
        val merged = mergeStates(local, listOf(remote))
        assertTrue(merged.challenges.single { it.id == "c1" }.deleted)
        assertEquals(listOf("c1", "c0"), merged.challenges.map { it.id })
    }

    @Test
    fun deviceLocalFieldsAreKeptAndNeverImported() {
        val local = LocalState(
            accounts = listOf(account("u1", "Anna", 1, ProfileImage("pic1", "pic1.jpg", 1))),
            photos = listOf(photo("ph1", 1, "ph1.jpg")),
            timelapses = listOf(Timelapse("t1", "p1", listOf("ph1"), videoFile = "t1.mp4", videoFormat = "720x720", createdAt = 0, updatedAt = 1)),
        )
        val remote = LocalState(
            accounts = listOf(
                account("u1", "Anna B", 2, ProfileImage("pic1", "other.jpg", 1)),
                account("u2", "Ben", 1, ProfileImage("pic2", "pic2.jpg", 1)),
            ),
            photos = listOf(photo("ph1", 2, "remote.jpg", width = 20), photo("ph2", 1, "ph2.jpg")),
            timelapses = listOf(Timelapse("t1", "p1", listOf("ph1"), videoFile = "remote.mp4", videoFormat = "1x1", createdAt = 0, updatedAt = 2, remoteKey = "media/t1.mp4")),
        )
        val merged = mergeStates(local, listOf(remote))

        val anna = merged.accounts.single { it.id == "u1" }
        assertEquals("Anna B", anna.name)
        assertEquals("pic1.jpg", anna.avatar?.localFile)
        assertNull(merged.accounts.single { it.id == "u2" }.avatar?.localFile)

        val ph1 = merged.photos.single { it.id == "ph1" }
        assertEquals(20, ph1.width)
        assertEquals("ph1.jpg", ph1.localFile)
        assertEquals("thumb-ph1.jpg", ph1.thumbnailFile)
        val ph2 = merged.photos.single { it.id == "ph2" }
        assertNull(ph2.localFile)
        assertNull(ph2.thumbnailFile)

        val lapse = merged.timelapses.single()
        assertEquals("media/t1.mp4", lapse.remoteKey)
        assertEquals("t1.mp4", lapse.videoFile)
        assertEquals("720x720", lapse.videoFormat)
    }

    @Test
    fun snapshotsLeaveOutDeviceLocalFields() {
        val local = LocalState(
            accounts = listOf(account("u1", "Anna", 1, ProfileImage("pic1", "pic1.jpg", 1))),
            photos = listOf(photo("ph1", 1, "ph1.jpg")),
        )
        val stripped = local.withoutDeviceLocalFields()
        assertNull(stripped.accounts.single().avatar?.localFile)
        assertNull(stripped.photos.single().localFile)
        assertNull(stripped.photos.single().thumbnailFile)
    }

    @Test
    fun aTimerStoppedLaterOnAnotherDeviceIsGone() {
        // Started on A at 5; stopped on B at 10.
        val deviceA = LocalState(runningTimers = listOf(timer("u1", 5)), timerUpdatedAt = mapOf("u1" to 5L))
        val deviceB = LocalState(timerUpdatedAt = mapOf("u1" to 10L))

        val onA = mergeStates(deviceA, listOf(deviceB))
        assertTrue(onA.runningTimers.isEmpty())
        assertEquals(10L, onA.timerUpdatedAt["u1"])
        assertSame(deviceB, mergeStates(deviceB, listOf(deviceA)))
    }

    @Test
    fun aTimerStartedOnAnotherDeviceShowsHere() {
        val here = LocalState()
        val there = LocalState(runningTimers = listOf(timer("u1", 5)), timerUpdatedAt = mapOf("u1" to 5L))
        val merged = mergeStates(here, listOf(there))
        assertEquals(listOf(timer("u1", 5)), merged.runningTimers)
        assertEquals(5L, merged.timerUpdatedAt["u1"])
    }

    @Test
    fun freezesAreJoinedAndScalarsCombined() {
        val local = LocalState(
            streakFreezes = listOf(StreakFreeze("f1", "u1", day)),
            adFreezesSince = LocalDate(2026, 3, 1),
        )
        val remote = LocalState(
            streakFreezes = listOf(StreakFreeze("f2", "u1", day), StreakFreeze("f1", "u1", day)),
            adFreezesSince = LocalDate(2026, 2, 1),
            clockifyMergeAsked = true,
            currentUserId = "someone-else",
        )
        val merged = mergeStates(local, listOf(remote))
        assertEquals(listOf("f1", "f2"), merged.streakFreezes.map { it.id })
        assertEquals(LocalDate(2026, 2, 1), merged.adFreezesSince)
        assertTrue(merged.clockifyMergeAsked)
        assertNull(merged.currentUserId)
    }

    @Test
    fun sampleRecordsStayLocal() {
        val local = LocalState(
            challenges = listOf(challenge("sample-x", 1, "Local")),
            accounts = listOf(account("sample-user-x", "Local", 1)),
        )
        val remote = LocalState(
            challenges = listOf(challenge("sample-x", 9, "Remote"), challenge("sample-y", 9)),
            accounts = listOf(account("sample-user-x", "Remote", 9)),
        )
        assertSame(local, mergeStates(local, listOf(remote)))
    }

    @Test
    fun mergingAgainChangesNothing() {
        val local = state(challenge("c1", 1), challenge("c2", 3))
        val r1 = state(challenge("c1", 2, "A"), challenge("c3", 1))
        val r2 = LocalState(
            challenges = listOf(challenge("c2", 4, "B")),
            runningTimers = listOf(timer("u1", 7)),
            timerUpdatedAt = mapOf("u1" to 7L),
        )
        val merged = mergeStates(local, listOf(r1, r2))
        assertSame(merged, mergeStates(merged, listOf(r1, r2)))
        assertSame(merged, mergeStates(merged, listOf(r2, r1)))
    }

    @Test
    fun theOrderOfTheOtherDevicesDoesNotMatter() {
        val local = state(challenge("c1", 1))
        // r1 and r2 tie on c1 and on u1's timer, with different content.
        val r1 = LocalState(
            challenges = listOf(challenge("c1", 5, "One"), challenge("c2", 1, "Two")),
            runningTimers = listOf(timer("u1", 3)),
            timerUpdatedAt = mapOf("u1" to 3L),
        )
        val r2 = LocalState(
            challenges = listOf(challenge("c1", 5, "Uno"), challenge("c0", 1)),
            runningTimers = listOf(timer("u1", 2)),
            timerUpdatedAt = mapOf("u1" to 3L),
        )
        assertEquals(mergeStates(local, listOf(r1, r2)), mergeStates(local, listOf(r2, r1)))
        assertEquals(listOf("c1", "c0", "c2"), mergeStates(local, listOf(r2, r1)).challenges.map { it.id })
    }

    @Test
    fun anUnchangedMergeReturnsTheSameState() {
        val local = state(challenge("c1", 3))
        assertSame(local, mergeStates(local, listOf(local.copy())))
        assertSame(local, mergeStates(local, listOf(state(challenge("c1", 2, "Older")))))
        assertSame(local, mergeStates(local, emptyList()))
    }

    @Test
    fun timeFromTwoDevicesAddsUpInTheTimedTask() {
        val clock = FakeClock()
        val a = testContainer(clock = clock)
        val anna = assertNotNull(a.auth.register("Anna", "anna@example.com", "secret1"))
        val challenge = assertNotNull(
            a.challenges.create(
                ChallengeDraft(
                    title = "Write",
                    topicsInput = "writing",
                    timing = Timing.Relative(10),
                    tasks = mapOf(null to listOf(TaskDraft("Journal", measured = true, timed = true, target = "60"))),
                ),
                anna.id,
            ),
        )
        val b = testContainer(clock = clock)
        b.store.update { a.store.current }
        val participation = assertNotNull(a.store.current.activeParticipation(challenge.id, anna.id))
        val task = a.store.current.tasksOf(challenge.id).single()

        assertTrue(a.challenges.addManualMinutes(participation.id, task.id, clock.today(), 10))
        assertTrue(b.challenges.addManualMinutes(participation.id, task.id, clock.today(), 20))

        val onA = mergeStates(a.store.current, listOf(b.store.current))
        val onB = mergeStates(b.store.current, listOf(a.store.current))
        val id = completionId(participation.id, task.id, clock.today())
        assertEquals(30, onA.completions.single { it.id == id }.amount)
        assertEquals(onA.completions.single { it.id == id }, onB.completions.single { it.id == id })
        assertSame(onA, mergeStates(onA, listOf(onB)))
    }
}
