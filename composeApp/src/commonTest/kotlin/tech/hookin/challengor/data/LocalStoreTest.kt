package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class LocalStoreTest {

    @Test
    fun oldBlobWithoutNewFieldsStillLoads() {
        val settings = MapSettings()
        settings.putString("state_v2", """{"accounts":[],"currentUserId":"u1"}""")

        val app = testContainer(settings)

        assertEquals("u1", app.store.current.currentUserId)
        assertEquals(LocalState.SCHEMA_VERSION, app.store.current.schemaVersion)
    }

    @Test
    fun corruptBlobIsKeptAndNotOverwrittenByMigration() {
        val settings = MapSettings()
        val broken = """{"accounts": [ this is not json"""
        settings.putString("state_v2", broken)

        val app = testContainer(settings)

        assertEquals(LocalState(schemaVersion = app.store.current.schemaVersion), app.store.current)
        val kept = settings.keys.filter { it.startsWith("state_v2_corrupt_") }
        assertEquals(1, kept.size)
        assertEquals(broken, settings.getString(kept.single(), ""))
    }

    @Test
    fun stateSurvivesRestart() {
        val settings = MapSettings()
        val first = testContainer(settings)
        first.store.update { it.copy(currentUserId = "me") }

        val second = testContainer(settings)

        assertEquals("me", second.store.current.currentUserId)
        assertTrue(settings.keys.none { it.startsWith("state_v2_corrupt_") })
    }
}
