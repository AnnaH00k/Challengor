package tech.hookin.challengor.ui.screens.today.tracker

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import tech.hookin.challengor.data.FakeClock
import tech.hookin.challengor.data.activeParticipation
import tech.hookin.challengor.data.runningTimerOf
import tech.hookin.challengor.data.testContainer
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.TaskDraft
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.completionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TrackerStateTest {
    private val clock = FakeClock(LocalDate(2026, 1, 1))
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val state get() = container.store.current
    private val challenge = assertNotNull(
        container.challenges.create(
            ChallengeDraft(
                title = "Write daily",
                topicsInput = "writing",
                timing = Timing.Relative(10),
                tasks = mapOf(null to listOf(TaskDraft("Journal", measured = true, timed = true, target = "10"), TaskDraft("Stretch"))),
            ),
            anna.id,
        ),
    )
    private val participation = assertNotNull(state.activeParticipation(challenge.id, anna.id))

    private fun tracker() = state.trackerUiState(anna.id, clock.today(), clock.nowMillis())

    @Test
    fun freeTextStartsATimerWithoutAChallenge() {
        clock.advanceMillis(3_600_000)
        val tasksBefore = state.tasks
        assertTrue(container.challenges.startUnassignedTimer(anna.id, "  Emails "))

        assertEquals(tasksBefore, state.tasks, "no task created")
        val timer = assertNotNull(state.runningTimerOf(anna.id))
        assertNull(timer.participationId)
        assertNull(timer.taskTemplateId)
        assertEquals("Emails", timer.description)
        val running = assertNotNull(tracker().running)
        assertNull(running.task)
        assertEquals("Emails", running.title)

        clock.advanceMillis(25 * 60_000L)
        val entry = assertNotNull(container.challenges.stopTimer(anna.id))
        assertEquals(anna.id, entry.userId)
        assertEquals("Emails", entry.description)
        assertEquals(25L, entry.durationMillis / 60_000L)
        val row = tracker().days.single().items.single()
        assertNull(row.task)
        assertEquals("Emails", row.title)
        assertTrue(row.editable)
        assertTrue(row.canContinue)
        assertTrue(state.completions.none { it.amount != null }, "no task got any time")

        assertFalse(container.challenges.startUnassignedTimer(anna.id, "   "))
        assertNull(state.runningTimerOf(anna.id))
    }

    @Test
    fun startingATaskStopsAnUnassignedTimerAndTheOtherWayRound() {
        val journal = tracker().tasks.first()
        assertTrue(container.challenges.startUnassignedTimer(anna.id, "Emails"))
        clock.advanceMillis(60_000L)
        assertTrue(container.challenges.startTimer(journal.participationId, journal.taskId, clock.today()))
        assertEquals(journal, tracker().running?.task)
        assertEquals(listOf("Emails"), state.timeEntries.map { it.description })
        clock.advanceMillis(60_000L)
        assertTrue(container.challenges.startUnassignedTimer(anna.id, "Calls"))
        assertEquals(1, state.runningTimers.size)
        assertEquals(listOf(null, participation.id), state.timeEntries.map { it.participationId })
    }

    @Test
    fun pickerOffersTodaysChallengeTasks() {
        // A leftover everyday task (before schema 6) isn't offered any more.
        container.personalTasks.addTask(anna.id, "Water plants")
        val tasks = tracker().tasks
        assertEquals(listOf("Journal", "Stretch"), tasks.map { it.title })
        assertEquals(listOf(true, false), tasks.map { it.timed })
        // Colours follow the statistics' order: challenges by when they were joined.
        assertEquals(0, tasks.first().colorIndex)
        assertEquals(listOf("Journal"), tracker().suggestionsFor("jour").map { it.title })
    }

    @Test
    fun entriesAreListedByDayWithTheWeekTotal() {
        val dayStart = clock.today().toEpochDays() * 86_400_000L
        val minute = 60_000L
        clock.advanceMillis(600 * minute)
        val journal = tracker().tasks.first()
        container.challenges.addManualEntry(anna.id, participation.id, journal.taskId, clock.today(), dayStart + 60 * minute, 30 * minute)
        clock.advanceDays(1)
        container.challenges.addManualEntry(anna.id, participation.id, journal.taskId, clock.today(), dayStart + 1500 * minute, 15 * minute)

        val ui = tracker()
        assertEquals(listOf(clock.today(), LocalDate(2026, 1, 1)), ui.days.map { it.date })
        assertEquals(listOf(15 * minute, 30 * minute), ui.days.map { it.totalMillis })
        assertEquals(45 * minute, ui.weekSavedMillis)
        assertTrue(ui.days.all { day -> day.items.all { it.editable && it.canContinue } })
    }

    @Test
    fun parsesTypedTimes() {
        assertEquals(LocalTime(9, 5), parseClockTime("9:05"))
        assertEquals(LocalTime(9, 5), parseClockTime("905"))
        assertEquals(LocalTime(17, 0), parseClockTime("17"))
        assertNull(parseClockTime("25:00"))
        assertNull(parseClockTime("9:5x"))
        assertEquals(90 * 60_000L, parseDurationText("1:30"))
        assertEquals(90 * 60_000L, parseDurationText("90"))
        assertNull(parseDurationText("1:75"))
        assertEquals("1:05", durationText(65 * 60_000L))
        assertEquals("01:04:12", formatHms((3600 + 4 * 60 + 12) * 1000L))
    }

    @Test
    fun anEndBeforeTheStartIsOnTheNextDay() {
        val day = LocalDate(2026, 1, 1)
        val (start, length) = entryTimes(day, LocalTime(23, 30), LocalTime(0, 15), TimeZone.UTC)
        assertEquals(epochMillisAt(day, LocalTime(23, 30), TimeZone.UTC), start)
        assertEquals(45 * 60_000L, length)
    }

    private val minute = 60_000L

    /** Adds [minutes] of Journal (a timed task) on [daysAgo] days before today, starting at [hour]. */
    private fun addJournal(daysAgo: Int = 0, hour: Int = 9, minutes: Long = 30) {
        val journal = state.trackerTasksOn(anna.id, clock.today(), clock.today()).first()
        val date = clock.today().minus(daysAgo, DateTimeUnit.DAY)
        val start = date.toEpochDays() * 86_400_000L + hour * 60 * minute
        assertNotNull(container.challenges.addManualEntry(anna.id, participation.id, journal.taskId, date, start, minutes * minute))
    }

    @Test
    fun entriesOfAnEndedChallengeCanStillBeDeleted() {
        clock.advanceMillis(600 * minute)
        addJournal()
        val day = clock.today()
        val taskId = state.timeEntries.single().taskTemplateId!!
        assertEquals(30, state.completions.find { it.id == completionId(participation.id, taskId, day) }?.amount)
        clock.advanceDays(20) // the 10-day challenge is over

        val row = state.trackerUiState(anna.id, clock.today(), clock.nowMillis(), weeks = 4).days.single().items.single()
        assertFalse(row.editable)
        assertTrue(row.deletable)
        assertTrue(container.challenges.deleteTimeEntry(row.entry.id))
        assertTrue(state.timeEntries.single().deleted)
        assertEquals(0, state.completions.find { it.id == completionId(participation.id, taskId, day) }?.amount)
    }

    @Test
    fun showsTwoWeeksAndMoreOnRequest() {
        clock.advanceDays(5)
        clock.advanceMillis(600 * minute)
        addJournal(daysAgo = 0)
        addJournal(daysAgo = 5)
        clock.advanceDays(10) // the entries are now 10 and 15 days old

        val first = tracker()
        assertEquals(listOf(clock.today().minus(10, DateTimeUnit.DAY)), first.days.map { it.date })
        assertTrue(first.hasMore)
        val more = state.trackerUiState(anna.id, clock.today(), clock.nowMillis(), weeks = 4)
        assertEquals(2, more.days.size)
        assertFalse(more.hasMore)
    }

    @Test
    fun theSameTaskOfADayIsMergedIntoOneRow() {
        clock.advanceMillis(1000 * minute)
        addJournal(hour = 8, minutes = 20)
        addJournal(hour = 10, minutes = 40)
        assertTrue(container.challenges.startUnassignedTimer(anna.id, "Emails"))
        clock.advanceMillis(5 * minute)
        container.challenges.stopTimer(anna.id)

        val groups = groupEntries(tracker().days.single().items)
        assertEquals(listOf("Emails", "Journal"), groups.map { it.title })
        val journal = groups[1]
        assertEquals(2, journal.count)
        assertEquals(60 * minute, journal.totalMillis)
        assertEquals(clock.today().toEpochDays() * 86_400_000L + 8 * 60 * minute, journal.startedAt)
        assertEquals(clock.today().toEpochDays() * 86_400_000L + 10 * 60 * minute + 40 * minute, journal.endedAt)
    }

    @Test
    fun theCreatorCanRenameChallengeAndTaskAfterTheEnd() {
        val journal = state.tasks.first { it.title == "Journal" }
        clock.advanceDays(20) // the 10-day challenge is over
        assertTrue(container.challenges.renameChallenge(anna.id, challenge.id, "  Write more "))
        assertTrue(container.challenges.renameTask(anna.id, journal.id, "Diary"))
        assertEquals("Write more", state.challenges.single { it.id == challenge.id }.title)
        assertEquals("Diary", state.tasks.single { it.id == journal.id }.title)
        assertFalse(container.challenges.renameTask(anna.id, journal.id, "   "))

        val bob = assertNotNull(container.auth.register("Bob", "bob@example.com", "secret1"))
        assertFalse(container.challenges.renameChallenge(bob.id, challenge.id, "Mine"))
        assertFalse(container.challenges.renameTask(bob.id, journal.id, "Mine"))
    }
}
