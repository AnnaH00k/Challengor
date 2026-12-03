package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Storing values as JSON in settings: what comes back, and what happens with bad data. */
class JsonSettingsStoreTest {
    @Serializable
    data class Sample(val name: String, val count: Int = 3, val note: String? = null, val tags: List<String> = emptyList())

    private val settings = MapSettings()
    private val store = JsonSettingsStore(settings)

    @Test
    fun valuesComeBackAsTheyWereSaved() {
        val sample = Sample("Anna", count = 7, note = "Grüße \"quoted\"\n", tags = listOf("a", "b"))
        store.save("sample", sample)
        store.save("list", listOf(sample, Sample("Bob")))
        store.save("text", "plain")

        assertEquals(sample, store.load<Sample>("sample"))
        assertEquals(listOf(sample, Sample("Bob")), store.load<List<Sample>>("list"))
        assertEquals("plain", store.load<String>("text"))
        assertEquals("\"plain\"", settings.getStringOrNull("text"), "stored as JSON, not raw")
    }

    @Test
    fun aMissingKeyGivesNull() {
        assertNull(store.load<Sample>("nothing"))
    }

    @Test
    fun corruptJsonGivesNullAndLeavesTheStoredTextAlone() {
        val broken = """{"name": "Anna", "count": """
        settings.putString("sample", broken)

        assertNull(store.load<Sample>("sample"))
        assertEquals(broken, settings.getStringOrNull("sample"))
    }

    @Test
    fun valuesOfTheWrongShapeGiveNull() {
        settings.putString("list", """[{"name":"Anna"}]""")
        settings.putString("badCount", """{"name":"Anna","count":"many"}""")
        settings.putString("noName", """{"count":1}""")

        assertNull(store.load<Sample>("list"))
        assertNull(store.load<Sample>("badCount"))
        assertNull(store.load<Sample>("noName"), "a required field is missing")
        assertNull(store.load<Int>("list"))
    }

    @Test
    fun olderAndNewerDataStillLoads() {
        // Written by an older version: optional fields are missing.
        settings.putString("old", """{"name":"Anna"}""")
        // Written by a newer version: an unknown field.
        settings.putString("new", """{"name":"Bob","count":1,"colour":"teal"}""")

        assertEquals(Sample("Anna"), store.load<Sample>("old"))
        assertEquals(Sample("Bob", count = 1), store.load<Sample>("new"))
    }

    @Test
    fun defaultsAreWrittenSoAChangedDefaultDoesNotChangeStoredData() {
        store.save("sample", Sample("Anna"))

        val raw = settings.getStringOrNull("sample").orEmpty()
        assertTrue(raw.contains("\"count\":3"), raw)
    }

    @Test
    fun savingNullRemovesTheKey() {
        store.save("sample", Sample("Anna"))
        store.save<Sample>("sample", null)

        assertFalse(settings.hasKey("sample"))
        assertNull(store.load<Sample>("sample"))
    }
}
