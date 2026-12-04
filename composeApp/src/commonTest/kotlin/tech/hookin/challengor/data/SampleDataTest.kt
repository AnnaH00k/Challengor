package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.domain.MAX_CHALLENGE_DAYS
import tech.hookin.challengor.domain.planDays
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SampleDataTest {
    private val settings = MapSettings()
    private val clock = FakeClock()
    private fun container() = AppContainer(settings, clock, seedSamples = true)
    private val samples get() = SampleData.challenges(clock.today())

    @Test
    fun everySampleIsAValidChallenge() {
        assertEquals(samples.size, samples.distinctBy { it.id }.size, "sample ids must be unique")
        samples.forEach { sample ->
            assertNull(sample.draft.validate(), "sample ${sample.id} is invalid")
            assertTrue(SampleData.creators.any { it.id == sample.creatorId }, "creator of ${sample.id} is missing")
            assertTrue(sample.draft.timing.planDays <= MAX_CHALLENGE_DAYS, "${sample.id} is too long")
        }
    }

    @Test
    fun everyCreatorHasChallenges() {
        SampleData.creators.forEach { creator ->
            assertTrue(samples.any { it.creatorId == creator.id }, "${creator.name} has no challenges")
        }
    }

    @Test
    fun seedingAddsSamplesOnceAndSurvivesRestarts() {
        container()
        container()
        val state = container().store.current
        assertEquals(samples.size, state.challenges.size)
        assertEquals(SampleData.creators.size, state.accounts.size)
        assertEquals(state.tasks.size, state.tasks.distinctBy { it.id }.size)
        assertTrue(state.tasks.isNotEmpty())
    }

    @Test
    fun unjoinedSamplesAreBroughtUpToDate() {
        val first = container()
        first.store.update { s ->
            s.copy(
                challenges = s.challenges.map { if (it.id == "sample-75-hard") it.copy(title = "Old", creatorId = SampleData.HOOKINTECH) else it },
                tasks = s.tasks.map { if (it.challengeId == "sample-75-hard") it.copy(title = "Old task") else it },
            )
        }

        val state = container().store.current
        val challenge = state.challenges.single { it.id == "sample-75-hard" }
        assertEquals("75 Hard", challenge.title)
        assertEquals(SampleData.CHALLENGOR, challenge.creatorId)
        assertTrue(state.tasks.filter { it.challengeId == "sample-75-hard" }.none { it.title == "Old task" })
        assertTrue(state.participations.any { it.challengeId == "sample-75-hard" && it.userId == SampleData.CHALLENGOR })
    }

    @Test
    fun joinedSamplesKeepTheirTasksButGetTheNewCreator() {
        val first = container()
        val me = assertNotNull(first.auth.createLocalProfile("Anna"))
        assertNotNull(first.challenges.join("sample-75-hard", me.id))
        first.store.update { s ->
            s.copy(
                challenges = s.challenges.map { if (it.id == "sample-75-hard") it.copy(creatorId = SampleData.HOOKINTECH) else it },
                tasks = s.tasks.map { if (it.challengeId == "sample-75-hard") it.copy(title = "Old task") else it },
                participations = s.participations.map {
                    if (it.id == "sample-75-hard-creator") it.copy(userId = SampleData.HOOKINTECH) else it
                },
            )
        }

        val state = container().store.current
        assertEquals(SampleData.CHALLENGOR, state.challenges.single { it.id == "sample-75-hard" }.creatorId)
        assertTrue(state.tasks.filter { it.challengeId == "sample-75-hard" }.all { it.title == "Old task" })
        assertEquals(SampleData.CHALLENGOR, state.participations.single { it.id == "sample-75-hard-creator" }.userId)
        assertTrue(state.participations.any { it.challengeId == "sample-75-hard" && it.userId == me.id })
    }

    @Test
    fun codingPresetsLetParticipantsCountTheirOwnTime() {
        val tasks = container().store.current.tasks
        listOf("sample-advent-code-24", "sample-100-days-code").forEach { id ->
            assertTrue(tasks.single { it.challengeId == id && it.title == "Code" }.ownSources, id)
        }
    }

    @Test
    fun aJoinedPresetGetsCountedTimeOnItsOwnTask() {
        val first = container()
        val me = assertNotNull(first.auth.createLocalProfile("Anna"))
        val run = assertNotNull(first.challenges.join("sample-100-days-code", me.id))
        val code = first.store.current.tasks.single { it.challengeId == "sample-100-days-code" && it.title == "Code" }
        // As shipped before the presets allowed it.
        first.store.update { s -> s.copy(tasks = s.tasks.map { if (it.id == code.id) it.copy(ownSources = false) else it }) }

        val state = container().store.current
        assertTrue(state.tasks.single { it.id == code.id }.ownSources)
        assertTrue(state.participations.any { it.id == run.id && !it.left })
    }

    @Test
    fun seedingTwiceChangesNothing() {
        val once = SampleData.seed(LocalState(), clock.today(), clock.nowMillis())
        assertTrue(SampleData.seed(once, clock.today(), clock.nowMillis()) === once)
    }

    @Test
    fun onlyTheThreeOfficialCreatorsWithPictures() {
        assertEquals(
            setOf("ChallengorTeam", "HookInTech", "HookBook"),
            SampleData.creators.mapTo(HashSet()) { it.name },
        )
        SampleData.creators.forEach { creator ->
            val picture = assertNotNull(creator.avatar, "${creator.name} has no picture")
            assertNotNull(SampleData.bundledAvatarPath(picture))
            assertNotNull(creator.toProfile().avatar, "${creator.name}'s picture is dropped from the profile")
        }
    }

    @Test
    fun creatorNamesAndPicturesAreUpdated() {
        val old = LocalState(accounts = listOf(account(SampleData.HOOKBOOK)))
        val state = SampleData.seed(old, clock.today(), clock.nowMillis())
        val hookBook = state.accounts.single { it.id == SampleData.HOOKBOOK }
        assertEquals("HookBook", hookBook.name)
        assertNotNull(hookBook.avatar)
    }

    @Test
    fun countingChallengesAddOneEachDay() {
        val tasks = SampleData.seed(LocalState(), clock.today(), clock.nowMillis()).tasks
        listOf("sample-advent-pushups-24", "sample-advent-hike-24k").forEach { id ->
            val days = tasks.filter { it.challengeId == id }.sortedBy { it.dayIndex }
            assertEquals(24, days.size)
            days.forEach { assertEquals(it.dayIndex!! + 1, it.target, "$id day ${it.dayIndex}") }
        }
    }

    @Test
    fun aBookAWeekNamesTheBook() {
        val tasks = SampleData.seed(LocalState(), clock.today(), clock.nowMillis()).tasks
            .filter { it.challengeId == "sample-book-a-week" }
        assertEquals(listOf("Read book 1"), tasks.filter { it.dayIndex == 0 }.map { it.title })
        assertEquals(listOf("Read book 2", "Finish book 2 of 52"), tasks.filter { it.dayIndex == 13 }.sortedBy { it.position }.map { it.title })
    }

    @Test
    fun userCanJoinAndTickASampleChallenge() {
        val app = container()
        val me = assertNotNull(app.auth.createLocalProfile("Anna"))
        val participation = assertNotNull(app.challenges.join("sample-outdoorsy", me.id))
        val task = app.store.current.tasks.first { it.challengeId == "sample-outdoorsy" }
        assertTrue(app.challenges.setTaskDone(participation.id, task.id, clock.today(), done = true))
    }

    @Test
    fun deleteAllDataKeepsOnlySamples() {
        val app = container()
        val me = assertNotNull(app.auth.createLocalProfile("Anna"))
        app.challenges.join("sample-read-365", me.id)

        app.deleteAllData()

        val state = app.store.current
        assertNull(app.auth.currentUser())
        assertEquals(samples.size, state.challenges.size)
        assertTrue(state.accounts.none { it.id == me.id })
        assertTrue(state.participations.none { it.userId == me.id })
    }

    @Test
    fun sampleCreatorsCannotBeLoggedInto() {
        val app = container()
        assertNull(app.auth.login("", ""))
    }

    @Test
    fun oldSamplesAreRemovedUnlessARealUserJoined() {
        val old = LocalState(
            accounts = listOf(account("sample-user-team"), account("me")),
            challenges = listOf(challenge("sample-water-30", "sample-user-team"), challenge("sample-cook-21", "sample-user-team")),
            tasks = listOf(oldTask("sample-water-30"), oldTask("sample-cook-21")),
            participations = listOf(
                participation("sample-water-30", "sample-user-team"),
                participation("sample-cook-21", "sample-user-team"),
                participation("sample-cook-21", "me"),
            ),
        )

        val state = SampleData.seed(old, clock.today(), clock.nowMillis())

        assertTrue(state.challenges.none { it.id == "sample-water-30" })
        assertTrue(state.tasks.none { it.challengeId == "sample-water-30" })
        assertTrue(state.participations.none { it.challengeId == "sample-water-30" })
        // Joined by a real user: kept, and so is its creator.
        assertTrue(state.challenges.any { it.id == "sample-cook-21" })
        assertTrue(state.participations.any { it.challengeId == "sample-cook-21" && it.userId == "me" })
        assertTrue(state.accounts.any { it.id == "sample-user-team" })
        assertTrue(state.accounts.any { it.id == "me" })
    }

    @Test
    fun unusedOldSampleCreatorsAreRemoved() {
        val old = LocalState(accounts = listOf(account("sample-user-mia")))
        val state = SampleData.seed(old, clock.today(), clock.nowMillis())
        assertTrue(state.accounts.none { it.id == "sample-user-mia" })
    }

    @Test
    fun adventRunsThisDecemberOrNext() {
        assertEquals(
            Timing.Fixed(LocalDate(2026, 12, 1), LocalDate(2026, 12, 24)),
            SampleData.adventTiming(LocalDate(2026, 11, 28)),
        )
        assertEquals(
            Timing.Fixed(LocalDate(2026, 12, 1), LocalDate(2026, 12, 24)),
            SampleData.adventTiming(LocalDate(2026, 12, 24)),
        )
        assertEquals(
            Timing.Fixed(LocalDate(2027, 12, 1), LocalDate(2027, 12, 24)),
            SampleData.adventTiming(LocalDate(2026, 12, 28)),
        )
    }

    private fun account(id: String) = LocalAccount(id, id, "", 0, Role.USER, "", "")

    private fun challenge(id: String, creatorId: String) = Challenge(
        id = id,
        creatorId = creatorId,
        title = id,
        description = "",
        topics = listOf("old"),
        visibility = Visibility.PUBLIC,
        scheduleMode = ScheduleMode.DAILY_REPEAT,
        timing = Timing.Relative(30),
        createdAt = 0,
        updatedAt = 0,
    )

    private fun oldTask(challengeId: String) = TaskTemplate(
        id = "$challengeId-task",
        challengeId = challengeId,
        dayIndex = null,
        title = "Old task",
        position = 0,
        updatedAt = 0,
    )

    private fun participation(challengeId: String, userId: String) = Participation(
        id = "$challengeId-$userId",
        challengeId = challengeId,
        userId = userId,
        startDate = clock.today(),
        endDate = clock.today(),
        joinedAt = 0,
        updatedAt = 0,
    )

    @Test
    fun onlyPreMadeChallengesCountAsSamples() {
        assertTrue(SampleData.isSample("sample-outdoorsy"))
        assertFalse(SampleData.isSample("3f2a9c1e-my-own-challenge"))
    }
}
