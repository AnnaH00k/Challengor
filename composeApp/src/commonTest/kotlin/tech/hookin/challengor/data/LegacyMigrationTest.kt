@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.data

import com.russhwolf.settings.MapSettings
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime

/** Data of the first app version (int ids, no schedule) moved into the current [LocalState]. */
class LegacyMigrationTest {
    private val clock = FakeClock(LocalDate(2026, 2, 1))
    private val hasher = PasswordHasher()
    private val settings = MapSettings()
    private val migration = LegacyMigration(hasher, clock) { email ->
        if (email == "admin@example.com") Role.ADMIN else Role.USER
    }

    private val salt = hasher.newSalt()
    private val annaHash = hasher.hash("old-secret", salt)

    /** What the first version wrote: two users (one with a hashed, one with a plain password), three challenges. */
    private fun writeOldData() {
        settings.putString(
            "users",
            """
            [
              {"id": 1, "name": "Anna", "email": "anna@example.com", "registeredOn": "2023-04-12T09:30:00",
               "createdChallengeIds": [10, 11], "passwordHash": "$annaHash", "salt": "$salt", "favouriteColor": "teal"},
              {"id": 2, "name": "Admin", "email": "admin@example.com", "registeredOn": "not a date",
               "createdChallengeIds": [12], "password": "plain123"}
            ]
            """.trimIndent(),
        )
        settings.putString(
            "challenges",
            """
            [
              {"id": 10, "name": "30 days of yoga", "description": "Every morning"},
              {"id": 11, "name": "No sugar", "description": ""},
              {"id": 12, "name": "Read more", "description": "A chapter a day"},
              {"id": 13, "name": "Orphan", "description": "Nobody created this"}
            ]
            """.trimIndent(),
        )
        settings.putString(
            "challenge_type_refs",
            """
            [
              {"challengeId": 10, "typeName": "sport"},
              {"challengeId": 10, "typeName": "health"},
              {"challengeId": 10, "typeName": "sport"},
              {"challengeId": 12, "typeName": "learning"}
            ]
            """.trimIndent(),
        )
        settings.putString("current_user", """{"id": 1, "name": "Anna", "email": "anna@example.com", "registeredOn": "2023-04-12T09:30:00"}""")
    }

    private fun migrate() = migration.migrate(JsonSettingsStore(settings))

    @Test
    fun accountsGetNewIdsAndKeepTheirHashedPassword() {
        writeOldData()

        val state = migrate()

        val anna = state.accounts.single { it.email == "anna@example.com" }
        assertEquals("Anna", anna.name)
        assertNotEquals("1", anna.id)
        assertEquals(annaHash, anna.passwordHash)
        assertEquals(salt, anna.salt)
        assertEquals(Role.USER, anna.role)
        val expected = LocalDateTime.parse("2023-04-12T09:30:00").toInstant(TimeZone.currentSystemDefault()).toEpochMilliseconds()
        assertEquals(expected, anna.createdAt)
        assertEquals(anna.id, state.currentUserId)
    }

    @Test
    fun aPlainTextPasswordIsHashedAndNeverStored() {
        writeOldData()

        val admin = migrate().accounts.single { it.email == "admin@example.com" }

        assertTrue(admin.passwordHash.isNotEmpty())
        assertNotEquals("plain123", admin.passwordHash)
        assertTrue(hasher.verify("plain123", admin.salt, admin.passwordHash))
        assertEquals(Role.ADMIN, admin.role, "the role comes from the e-mail, not the file")
        assertTrue(admin.createdAt <= clock.nowMillis(), "an unreadable date falls back to now")
    }

    @Test
    fun challengesKeepTheirCreatorTextsAndDistinctTopics() {
        writeOldData()

        val state = migrate()

        val anna = state.accounts.single { it.name == "Anna" }
        val admin = state.accounts.single { it.name == "Admin" }
        assertEquals(setOf("30 days of yoga", "No sugar", "Read more"), state.challenges.map { it.title }.toSet())
        val yoga = state.challenges.single { it.title == "30 days of yoga" }
        assertEquals(anna.id, yoga.creatorId)
        assertEquals("Every morning", yoga.description)
        assertEquals(listOf("sport", "health"), yoga.topics)
        assertEquals(Visibility.PUBLIC, yoga.visibility)
        assertEquals(ScheduleMode.DAILY_REPEAT, yoga.scheduleMode)
        assertEquals(Timing.Relative(30), yoga.timing)
        assertEquals(emptyList(), state.challenges.single { it.title == "No sugar" }.topics)
        assertEquals(admin.id, state.challenges.single { it.title == "Read more" }.creatorId)
        assertEquals(3, state.challenges.map { it.id }.toSet().size)
    }

    @Test
    fun aUserWithoutAnyPasswordIsDroppedWithTheirChallengesAndLogin() {
        settings.putString(
            "users",
            """[{"id": 5, "name": "Ghost", "email": "ghost@example.com", "registeredOn": "2023-01-01T00:00:00", "createdChallengeIds": [1]}]""",
        )
        settings.putString("challenges", """[{"id": 1, "name": "Haunt", "description": ""}]""")
        settings.putString("current_user", """{"id": 5, "name": "Ghost", "email": "ghost@example.com", "registeredOn": ""}""")

        val state = migrate()

        assertTrue(state.accounts.isEmpty())
        assertTrue(state.challenges.isEmpty())
        assertNull(state.currentUserId)
    }

    @Test
    fun brokenOrMissingOldDataGivesAnEmptyState() {
        assertEquals(LocalState(), migrate())

        settings.putString("users", """[{"id": 1, "name": "Anna" """)
        settings.putString("challenges", "not json at all")

        val state = migrate()
        assertTrue(state.accounts.isEmpty())
        assertTrue(state.challenges.isEmpty())
    }

    @Test
    fun onFirstStartTheAppMigratesAndOldPasswordsStillWork() {
        writeOldData()

        val app = testContainer(settings, clock)

        assertEquals("Anna", app.auth.currentUser()?.name)
        assertNotNull(app.auth.login("anna@example.com", "old-secret"))
        assertNotNull(app.auth.login("admin@example.com", "plain123"))
        assertNull(app.auth.login("admin@example.com", "wrong"))
        // The old keys are left untouched.
        assertTrue(settings.getStringOrNull("users")!!.contains("plain123"))
        assertNotNull(settings.getStringOrNull(LocalStore.KEY_STATE))
    }

    @Test
    fun oldDataIsIgnoredOnceCurrentStateExists() {
        writeOldData()
        settings.putString(LocalStore.KEY_STATE, """{"accounts":[],"currentUserId":null}""")

        val app = testContainer(settings, clock)

        assertTrue(app.store.current.accounts.isEmpty())
        assertTrue(app.store.current.challenges.isEmpty())
    }
}
