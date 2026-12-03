package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import tech.hookin.challengor.model.MAX_STREAK_FREEZES
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Earning streak freezes by watching an ad. */
class GamificationRepositoryTest {
    private val settings = MapSettings()
    private val clock = FakeClock(LocalDate(2026, 5, 4))
    private val container = testContainer(settings, clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val bob = assertNotNull(container.auth.register("Bob", "bob@example.com", "secret1"))
    private val repo = container.gamification
    private val utc = TimeZone.UTC

    private fun freezesOf(userId: String, app: AppContainer = container) =
        app.store.current.streakOf(userId, clock.today(), utc).freezesAvailable

    @Test
    fun aNewUserEarnsUpToTheLimitDatedToday() {
        repeat(MAX_STREAK_FREEZES) { assertTrue(repo.earnFreeze(anna.id), "freeze ${it + 1}") }
        assertFalse(repo.earnFreeze(anna.id))

        val freezes = container.store.current.streakFreezes
        assertEquals(MAX_STREAK_FREEZES, freezes.size)
        assertTrue(freezes.all { it.userId == anna.id && it.earnedOn == clock.today() })
        assertEquals(freezes.size, freezes.map { it.id }.toSet().size, "every freeze has its own id")
        assertEquals(MAX_STREAK_FREEZES, freezesOf(anna.id))
    }

    @Test
    fun theLimitIsPerUser() {
        repeat(MAX_STREAK_FREEZES) { repo.earnFreeze(anna.id) }

        assertTrue(repo.earnFreeze(bob.id))
        assertEquals(1, freezesOf(bob.id))
        assertEquals(MAX_STREAK_FREEZES, freezesOf(anna.id))
    }

    @Test
    fun aRefusedFreezeLeavesTheStateUntouched() {
        repeat(MAX_STREAK_FREEZES) { repo.earnFreeze(anna.id) }
        val before = container.store.current

        assertFalse(repo.earnFreeze(anna.id))

        assertSame(before, container.store.current)
    }

    @Test
    fun earnedFreezesAreStoredAndStillCountAfterARestart() {
        repeat(MAX_STREAK_FREEZES) { repo.earnFreeze(anna.id) }
        clock.advanceDays(3)

        val restarted = testContainer(settings, clock)

        assertEquals(MAX_STREAK_FREEZES, freezesOf(anna.id, restarted))
        assertFalse(restarted.gamification.earnFreeze(anna.id), "the limit survives the restart")
    }

    @Test
    fun missedDaysWithoutAStreakDoNotUseUpFreezes() {
        // A task that is never done: days are missed, but there is no streak a freeze could keep.
        assertNotNull(container.personalTasks.addTask(anna.id, "Read"))
        repeat(MAX_STREAK_FREEZES) { repo.earnFreeze(anna.id) }
        clock.advanceDays(4)

        assertEquals(0, container.store.current.streakOf(anna.id, clock.today(), utc).current)
        assertEquals(MAX_STREAK_FREEZES, freezesOf(anna.id))
        assertFalse(repo.earnFreeze(anna.id))
    }
}
