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
    fun seedingNeverOverwritesExistingRows() {
        val first = container()
        val sample = first.store.current.challenges.first()
        first.store.update { s -> s.copy(challenges = s.challenges.map { if (it.id == sample.id) it.copy(title = "Changed") else it }) }

        val state = container().store.current
        assertEquals("Changed", state.challenges.single { it.id == sample.id }.title)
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
        app.challenges.join("sample-read-366", me.id)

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
