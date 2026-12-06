@file:OptIn(ExperimentalTime::class)

package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.RunningTimer
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.StreakFreeze
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** The checks an imported file goes through before any of it is adopted. */
class ImportValidationTest {
    private val day = LocalDate(2026, 4, 1)
    private val noAdmins: (String) -> Role = { Role.USER }

    private fun account(id: String, name: String = "Anna") =
        LocalAccount(id, name, "$id@example.com", createdAt = 0, role = Role.ADMIN, passwordHash = "h", salt = "s")

    private fun challenge(id: String, creatorId: String = "u1") = Challenge(
        id = id, creatorId = creatorId, title = "Run", description = "", topics = emptyList(),
        visibility = Visibility.PUBLIC, scheduleMode = ScheduleMode.DAILY_REPEAT, timing = Timing.Relative(30),
        createdAt = 0, updatedAt = 0,
    )

    private fun task(id: String, challengeId: String) = TaskTemplate(id, challengeId, null, "Do it", 0, updatedAt = 0)

    private fun participation(id: String, challengeId: String, userId: String = "u1") =
        Participation(id, challengeId, userId, startDate = day, endDate = LocalDate(2026, 4, 30), joinedAt = 0, updatedAt = 0)

    private fun entry(id: String, participationId: String?, taskId: String?, userId: String) = TimeEntry(
        id = id, participationId = participationId, taskTemplateId = taskId, date = day,
        startedAt = 0, durationMillis = 60_000, updatedAt = 0, userId = userId,
    )

    /** One user with a challenge, a task and a participation: the smallest sensible backup. */
    private val base = LocalState(
        accounts = listOf(account("u1")),
        challenges = listOf(challenge("c1")),
        tasks = listOf(task("t1", "c1")),
        participations = listOf(participation("p1", "c1")),
        currentUserId = "u1",
    )

    private fun sanitize(state: LocalState): SanitizedState {
        val reasons = mutableListOf<String>()
        return assertNotNull(sanitizeBackupState(state, noAdmins, reasons), reasons.joinToString())
    }

    @Test
    fun headerIsReadFromTheFormatFieldOnly() {
        assertEquals(FileHeader(FileKind.BACKUP, 3), readHeader("""{"format":"challengor-backup","version":3,"state":{}}"""))
        assertEquals(FileHeader(FileKind.CHALLENGE, 1), readHeader("""{"version":1,"format":"challengor-challenge"}"""))
        assertEquals(FileHeader(FileKind.CHALLENGE, null), readHeader("""{"format":"challengor-challenge","version":"1"}"""))
        assertEquals(FileHeader(FileKind.UNKNOWN, 2), readHeader("""{"format":"someone-else","version":2}"""))
        assertEquals(FileHeader(FileKind.UNKNOWN, null), readHeader("""{"format":42}"""))
    }

    @Test
    fun malformedTextIsUnknownAndNeverThrows() {
        for (text in listOf("", "   ", "not json", "[1,2,3]", "\"challengor-backup\"", """{"format":"challengor-backup"""", "null")) {
            assertEquals(FileKind.UNKNOWN, readHeader(text).kind, "for <$text>")
        }
    }

    @Test
    fun onlyShortPlainIdsAreSafe() {
        assertTrue(isSafeId("c1"))
        assertTrue(isSafeId("clockify:abc-1.2_3"))
        assertTrue(isSafeId("a".repeat(ImportLimits.MAX_ID_LENGTH)))

        assertFalse(isSafeId(""))
        assertFalse(isSafeId("a".repeat(ImportLimits.MAX_ID_LENGTH + 1)))
        assertFalse(isSafeId("../etc/passwd"))
        assertFalse(isSafeId("a b"))
        assertFalse(isSafeId("<script>"))
        assertFalse(isSafeId("id\n"))
    }

    @Test
    fun cleanTextDropsControlCharactersButKeepsLineBreaks() {
        assertEquals("line 1\nline 2\tend", cleanText("line 1\nline 2\tend\u0000\u0007", 100))
        assertEquals("abc", cleanText("a\u001Bb\u007Fc", 100))
        assertEquals("ab", cleanText("abcdef", 2))
    }

    @Test
    fun challengeTextsAreTidiedAndBrokenTaskRulesFallBackToEveryDay() {
        val messy = challenge("c1").copy(
            title = "   ",
            topics = listOf(" sport ", "sport", "", "x".repeat(100)) + List(30) { "t$it" },
        ).cleaned()
        assertEquals("Untitled challenge", messy.title)
        assertEquals("sport", messy.topics.first(), "topics are trimmed")
        assertEquals(ImportLimits.MAX_TOPICS, messy.topics.size)
        assertEquals(1, messy.topics.count { it == "sport" })
        assertTrue(messy.topics.all { it.length <= ImportLimits.MAX_TOPIC_LENGTH })

        val broken = task("t1", "c1").copy(
            target = -5,
            recurrence = Recurrence.TimesPerWeek(0),
            ownSources = true,
            timed = false,
        ).cleaned()
        assertEquals(1, broken.target)
        assertNull(broken.recurrence)
        assertFalse(broken.ownSources, "only timed tasks may count other sources")

        assertEquals(2, challenge("../c", creatorId = "u 1").problems().size)
        assertTrue(challenge("c1").problems().isEmpty())
    }

    @Test
    fun aValidBackupPassesUnchangedExceptForRoles() {
        val result = sanitize(base)

        assertEquals(0, result.skipped)
        assertEquals(base.copy(accounts = listOf(account("u1").copy(role = Role.USER))), result.state)
    }

    @Test
    fun tooManyEntriesRefuseTheWholeBackupWithReasons() {
        val reasons = mutableListOf<String>()
        val huge = base.copy(streakFreezes = List(ImportLimits.MAX_FREEZE_ENTRIES + 1) { StreakFreeze("f$it", "u1", day) })

        assertNull(sanitizeBackupState(huge, noAdmins, reasons))
        assertEquals(1, reasons.size)
        assertTrue(reasons.single().contains("streak freezes"))
    }

    @Test
    fun duplicatesUnsafeIdsAndDanglingReferencesAreDroppedAndCounted() {
        val crafted = base.copy(
            accounts = base.accounts + account("u1", name = "Copy") + account("bad id"),
            challenges = base.challenges + challenge("c2", creatorId = "../x"),
            tasks = base.tasks + task("t-orphan", "missing"),
            participations = base.participations +
                participation("p-unknown-user", "c1", userId = "ghost") +
                participation("p-backwards", "c1").copy(startDate = LocalDate(2026, 5, 1), endDate = day),
            streakFreezes = listOf(StreakFreeze("f1", "u1", day), StreakFreeze("f2", "ghost", day)),
        )

        val result = sanitize(crafted)

        assertEquals(listOf("Anna"), result.state.accounts.map { it.name }, "the first of two equal ids wins")
        assertEquals(listOf("c1"), result.state.challenges.map { it.id })
        assertEquals(listOf("t1"), result.state.tasks.map { it.id })
        assertEquals(listOf("p1"), result.state.participations.map { it.id })
        assertEquals(listOf("f1"), result.state.streakFreezes.map { it.id })
        // bad id, c2, t-orphan, p-unknown-user, p-backwards, f2; the duplicate account isn't counted.
        assertEquals(6, result.skipped)
    }

    @Test
    fun timeBelongsToTheParticipationsUserNotTheOneWrittenInTheFile() {
        val crafted = base.copy(
            accounts = base.accounts + account("u2", name = "Bob"),
            timeEntries = listOf(
                entry("e1", "p1", "t1", userId = "u2"),
                entry("e2", null, null, userId = "u2"),
                entry("e3", null, null, userId = "ghost"),
                entry("e4", "p1", null, userId = "u1"),
                entry("e5", "p1", "t1", userId = "u1").copy(durationMillis = -1),
            ),
            runningTimers = listOf(
                RunningTimer("p1", "t1", day, startedAt = 0, userId = "u2"),
                RunningTimer(null, null, day, startedAt = 5, userId = "u1"),
            ),
        )

        val result = sanitize(crafted)

        assertEquals(mapOf("e1" to "u1", "e2" to "u2"), result.state.timeEntries.associate { it.id to it.userId })
        // Both timers end up as u1's, and a user can only run one.
        assertEquals(listOf("u1"), result.state.runningTimers.map { it.userId })
        assertEquals("p1", result.state.runningTimers.single().participationId)
    }

    @Test
    fun calendarEventsAreCheckedAndLoseLinksToDroppedTasks() {
        val start = Instant.fromEpochMilliseconds(1_000_000)
        fun event(id: String, ownerId: String = "u1") = CalendarEvent(
            id = id, ownerId = ownerId, title = "Dentist", start = start, end = start, updatedAt = 0,
        )
        val crafted = base.copy(
            calendarEvents = listOf(
                event("ok").copy(link = TaskLink("p1", "t1"), reminderMinutes = 999_999),
                event("dangling").copy(title = "  ", link = TaskLink("p-gone", "t1")),
                event("backwards").copy(end = Instant.fromEpochMilliseconds(0)),
                event("foreign", ownerId = "ghost"),
            ),
        )

        val events = sanitize(crafted).state.calendarEvents.associateBy { it.id }

        assertEquals(setOf("ok", "dangling"), events.keys)
        assertEquals(TaskLink("p1", "t1"), events.getValue("ok").link)
        assertEquals(7 * 24 * 60, events.getValue("ok").reminderMinutes)
        assertNull(events.getValue("dangling").link)
        assertEquals("Event", events.getValue("dangling").title)
    }

    @Test
    fun timerChangeTimesOnlyForKnownAccountsAndNeverNegative() {
        val result = sanitize(
            base.copy(
                accounts = listOf(account("u1").copy(updatedAt = -5)),
                timerUpdatedAt = mapOf("u1" to 10L, "ghost" to 20L, "../evil" to 30L),
            ),
        )
        assertEquals(mapOf("u1" to 10L), result.state.timerUpdatedAt)
        assertEquals(0L, result.state.accounts.single().updatedAt)
        assertEquals(0, result.skipped)

        val negative = sanitize(base.copy(timerUpdatedAt = mapOf("u1" to -1L)))
        assertTrue(negative.state.timerUpdatedAt.isEmpty())
    }

    @Test
    fun tooManyTimerChangeTimesRefuseTheBackup() {
        val reasons = mutableListOf<String>()
        val huge = base.copy(timerUpdatedAt = (0..ImportLimits.MAX_TIMER_STAMPS).associate { "u$it" to 1L })
        assertNull(sanitizeBackupState(huge, noAdmins, reasons))
        assertTrue(reasons.single().contains("timer change times"))
    }
}
