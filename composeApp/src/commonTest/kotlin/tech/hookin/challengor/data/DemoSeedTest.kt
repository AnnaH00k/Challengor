package tech.hookin.challengor.data

import kotlinx.datetime.TimeZone
import tech.hookin.challengor.model.Role
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DemoSeedTest {
    private val timeZone = TimeZone.UTC

    @Test
    fun seedsCharlotteWithDataAndSkipsTheIntro() {
        val container = testContainer()

        assertTrue(container.seedDemo(timeZone))

        val user = assertNotNull(container.auth.currentUser())
        assertEquals(DemoData.USER_ID, user.id)
        val state = container.store.current
        assertTrue(state.participations.any { it.userId == DemoData.USER_ID && !it.left })
        assertTrue(state.timeEntriesOfUser(DemoData.USER_ID).isNotEmpty())
        assertTrue(state.photos.isEmpty())
        assertTrue(state.timelapses.isEmpty())
        assertTrue(state.workTimelapses.isEmpty())
        assertTrue(container.preferences.tutorialSeen.value)
        assertNotNull(container.preferences.seenBadges(DemoData.USER_ID).value)
    }

    @Test
    fun seedingTwiceChangesNothing() {
        val container = testContainer()
        container.seedDemo(timeZone)
        val first = container.store.current

        assertFalse(container.seedDemo(timeZone))

        val second = container.store.current
        assertEquals(first.participations.size, second.participations.size)
        assertEquals(first.timeEntries.size, second.timeEntries.size)
        assertEquals(first.challenges.size, second.challenges.size)
    }

    @Test
    fun anOlderDemoUserIsReplacedByCharlotte() {
        val container = testContainer()
        // An older demo version left its own user logged in.
        val old = LocalAccount("demo-mia", "Mia", email = "", createdAt = 0L, role = Role.USER, passwordHash = "", salt = "")
        container.store.update { it.copy(accounts = listOf(old), currentUserId = old.id) }

        assertTrue(container.seedDemo(timeZone))

        assertEquals(DemoData.USER_ID, container.auth.currentUser()?.id)
        assertTrue(container.store.current.accounts.none { it.id == old.id })
    }
}
