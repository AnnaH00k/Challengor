package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlinx.datetime.LocalDate
import tech.hookin.challengor.model.StreakFreeze
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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
    fun schemaTwoKeepsWeeklyFreezesForTheDaysBeforeTheUpgrade() {
        val settings = MapSettings()
        settings.putString("state_v2", """{"accounts":[],"schemaVersion":2}""")
        val clock = FakeClock(LocalDate(2026, 11, 28))

        val app = testContainer(settings, clock)

        assertEquals(LocalState.SCHEMA_VERSION, app.store.current.schemaVersion)
        assertEquals(clock.today(), app.store.current.adFreezesSince)
        assertTrue(app.store.current.streakFreezes.isEmpty())
        // Saved, so a later start doesn't move the cutover.
        clock.advanceDays(5)
        assertEquals(LocalDate(2026, 11, 28), testContainer(settings, clock).store.current.adFreezesSince)
    }

    @Test
    fun schemaThreeIsLoadedAsIs() {
        val settings = MapSettings()
        settings.putString(
            "state_v2",
            """{"schemaVersion":3,"adFreezesSince":"2026-10-01",""" +
                """"streakFreezes":[{"id":"f1","userId":"u1","earnedOn":"2026-10-05"}]}""",
        )

        val state = testContainer(settings).store.current

        assertEquals(LocalDate(2026, 10, 1), state.adFreezesSince)
        assertEquals(listOf(StreakFreeze("f1", "u1", LocalDate(2026, 10, 5))), state.streakFreezes)
    }

    @Test
    fun schemaThreeUpgradesToFourWithoutChangingData() {
        val settings = MapSettings()
        settings.putString(
            "state_v2",
            """{"schemaVersion":3,"adFreezesSince":"2026-10-01",""" +
                """"challenges":[{"id":"c1","creatorId":"u1","title":"Run","description":"","topics":["sport"],""" +
                """"visibility":"PUBLIC","scheduleMode":"DAILY_REPEAT","timing":{"type":"relative","durationDays":30},""" +
                """"createdAt":0,"updatedAt":0}],""" +
                """"tasks":[{"id":"t1","challengeId":"c1","dayIndex":null,"title":"Run","position":0,"updatedAt":0}]}""",
        )

        val state = testContainer(settings).store.current

        assertEquals(LocalState.SCHEMA_VERSION, state.schemaVersion)
        assertEquals(LocalDate(2026, 10, 1), state.adFreezesSince)
        assertEquals(false, state.challenges.single().personal)
        assertEquals(null, state.tasks.single().recurrence)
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
    fun corruptCopyIsReportedAndDeletedOnlyOnRequest() {
        val settings = MapSettings()
        settings.putString("state_v2", "not json")

        val app = testContainer(settings)

        assertEquals(1, app.store.corruptCopies.value.size)
        assertTrue(app.store.corruptionNotice.value)
        assertEquals(1, settings.keys.count { it.startsWith("state_v2_corrupt_") }, "nothing is deleted without a tap")

        app.store.deleteCorruptCopies()

        assertTrue(app.store.corruptCopies.value.isEmpty())
        assertFalse(app.store.corruptionNotice.value)
        assertTrue(settings.keys.none { it.startsWith("state_v2_corrupt_") })
        assertTrue(settings.hasKey("state_v2"), "the current data stays")
    }

    @Test
    fun notNowKeepsTheCopyAndDoesNotAskAgain() {
        val settings = MapSettings()
        settings.putString("state_v2", "not json")
        testContainer(settings).store.dismissCorruptionNotice()

        val restarted = testContainer(settings)

        assertFalse(restarted.store.corruptionNotice.value)
        assertEquals(1, restarted.store.corruptCopies.value.size)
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

    @Test
    fun schemaFourWithoutCalendarEventsStillLoads() {
        val settings = MapSettings()
        settings.putString("state_v2", """{"schemaVersion":4,"currentUserId":"u1","adFreezesSince":"2026-10-01"}""")

        val state = testContainer(settings).store.current

        assertEquals(LocalState.SCHEMA_VERSION, state.schemaVersion)
        assertEquals("u1", state.currentUserId)
        assertTrue(state.calendarEvents.isEmpty())
    }

    @Test
    fun schemaNineGainsEmptyChangeTimes() {
        val settings = MapSettings()
        settings.putString(
            "state_v2",
            """{"schemaVersion":9,"currentUserId":"u1","adFreezesSince":"2026-10-01",""" +
                """"accounts":[{"id":"u1","name":"Anna","email":"","createdAt":5,"role":"USER","passwordHash":"","salt":""}]}""",
        )

        val state = testContainer(settings).store.current

        assertEquals(LocalState.SCHEMA_VERSION, state.schemaVersion)
        assertEquals(0L, state.accounts.single().updatedAt)
        assertTrue(state.timerUpdatedAt.isEmpty())
    }

    @Test
    fun migrationFromNineToTenChangesOnlyTheVersion() {
        val old = LocalState(currentUserId = "u1", adFreezesSince = LocalDate(2026, 10, 1), schemaVersion = 9)
        assertEquals(old.copy(schemaVersion = LocalState.SCHEMA_VERSION), LocalStore.migrate(old, LocalDate(2026, 12, 1), now = 7))
    }
}
