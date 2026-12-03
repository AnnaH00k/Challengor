package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TutorialSeenTest {
    private val settings = MapSettings()

    @Test
    fun notSeenByDefault() {
        assertFalse(AppPreferences(settings).tutorialSeen.value)
    }

    @Test
    fun seenIsKeptAcrossRestarts() {
        val preferences = AppPreferences(settings)
        preferences.markTutorialSeen()
        assertTrue(preferences.tutorialSeen.value)
        assertTrue(AppPreferences(settings).tutorialSeen.value, "read back after restart")
    }

    @Test
    fun freshDeviceStillGetsTheIntro() {
        assertFalse(testContainer(settings).preferences.tutorialSeen.value)
    }

    @Test
    fun existingUserSkipsTheIntroAfterAnUpdate() {
        // An install from before the intro: a profile, but no "tutorial_seen" key.
        assertNotNull(testContainer(settings).auth.createLocalProfile("Anna"))
        settings.remove("tutorial_seen")

        assertTrue(testContainer(settings).preferences.tutorialSeen.value)
        assertTrue(settings.getBoolean("tutorial_seen", false))
    }
}
