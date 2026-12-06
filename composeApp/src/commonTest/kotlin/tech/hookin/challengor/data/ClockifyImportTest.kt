package tech.hookin.challengor.data

import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import tech.hookin.challengor.domain.ONGOING_END
import tech.hookin.challengor.ui.screens.stats.StatsSelection
import tech.hookin.challengor.domain.StreakDay
import tech.hookin.challengor.domain.ChallengeDraft
import tech.hookin.challengor.domain.DateWindow
import tech.hookin.challengor.domain.RangePreset
import tech.hookin.challengor.model.HourlyRate
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.ui.screens.stats.timeStatsUiState
import tech.hookin.challengor.ui.screens.today.todayUiState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private const val HEADER =
    "\"Project\",\"Client\",\"Description\",\"Task\",\"User\",\"Start Date\",\"Start Time\",\"End Date\",\"End Time\",\"Duration (h)\",\"Duration (decimal)\"\n"

private fun row(project: String, description: String, date: String, start: String, duration: String, task: String = "") =
    "\"$project\",\"\",\"$description\",\"$task\",\"Anna\",\"$date\",\"$start\",\"$date\",\"$start\",\"$duration\",\"0.00\"\n"

private val october = HEADER +
    row("Minijob", "EVNO 646 (cam 55)", "28/10/2026", "21:13:00", "00:17:58") +
    row("Minijob", "", "27/10/2026", "09:00:00", "01:00:00") +
    row("Uni - OOP2", "Lernen", "03/10/2026", "10:00:00", "02:00:00")

private val november = HEADER +
    row("minijob ", "EVNO  646 (cam 55)", "02/11/2026", "08:00:00", "00:30:00") +
    row("Uni - OOP2", "Lernen", "01/11/2026", "10:00:00", "01:30:00")

private val old = HEADER + row("work", "Website", "15/03/2022", "13:49:00", "02:11:54")

/** Clockify's CSV exports: parsing on its own, and importing them as challenges. */
class ClockifyImportTest {
    private val clock = FakeClock(LocalDate(2026, 11, 30))
    private val container = testContainer(clock = clock)
    private val anna = assertNotNull(container.auth.register("Anna", "anna@example.com", "secret1"))
    private val importer = ClockifyImporter(container.store, clock) { TimeZone.UTC }
    private val state get() = container.store.current

    private fun import(vararg files: String): ClockifyImport =
        importer.import(importer.preview(files.map { it.encodeToByteArray() }, anna.id), anna.id)

    private fun clockifyChallenges() = state.challenges.filter { it.id.startsWith("clockify-") && !it.deleted }

    @Test
    fun parsesQuotesBomSemicolonsAndFormats() {
        val csv = "﻿Project;Description;Start Date;Start Time;Duration (decimal)\r\n" +
            "Work;\"Emails; \"\"urgent\"\"\nand more\";11/28/2026;1:05 PM;1,5\r\n"
        val entry = parseClockifyCsv(listOf(csv)).entries.single()
        assertEquals("Emails; \"urgent\"\nand more", entry.description)
        assertEquals(LocalDate(2026, 11, 28), entry.date)
        assertEquals(LocalTime(13, 5), entry.start)
        assertEquals(90 * 60_000L, entry.durationMillis)
    }

    @Test
    fun dateOrderIsDecidedOverAllFiles() {
        val early = HEADER + row("P", "a", "03/04/2026", "10:00:00", "01:00:00")
        val tellsDayFirst = HEADER + row("P", "b", "25/04/2026", "10:00:00", "01:00:00")
        val dates = parseClockifyCsv(listOf(early, tellsDayFirst)).entries.map { it.date }
        assertEquals(listOf(LocalDate(2026, 4, 3), LocalDate(2026, 4, 25)), dates)
        val tellsMonthFirst = HEADER + row("P", "c", "04/25/2026", "10:00:00", "01:00:00")
        assertEquals(LocalDate(2026, 3, 4), parseClockifyCsv(listOf(early, tellsMonthFirst)).entries.first().date)
    }

    @Test
    fun durationFallsBackToEndTimeAndBadRowsAreCounted() {
        val csv = "Project,Start Date,Start Time,End Date,End Time\n" +
            "P,2026-11-28,23:30,2026-11-29,00:45\n" +
            "P,not a date,23:30,2026-11-29,00:45\n"
        val parse = parseClockifyCsv(listOf(csv))
        assertEquals(75 * 60_000L, parse.entries.single().durationMillis)
        assertEquals(1, parse.badRows)
    }

    @Test
    fun otherFilesAreRejected() {
        val parse = parseClockifyCsv(listOf("{\"format\":\"challengor-backup\"}", "a,b\n1,2\n"))
        assertTrue(parse.entries.isEmpty())
        assertEquals(2, parse.badFiles.size)
        assertIs<ClockifyImport.Nothing>(import("a,b\n1,2\n"))
    }

    @Test
    fun projectsBecomeChallengesAndDescriptionsTasks() {
        val result = assertIs<ClockifyImport.Imported>(import(october, november))
        assertEquals(5, result.entries)
        assertEquals(2, result.newChallenges)

        // "minijob " and "EVNO  646 …" only differ in case and spacing.
        val challenges = clockifyChallenges().associateBy { it.title }
        assertEquals(setOf("Minijob", "Uni - OOP2"), challenges.keys)
        val minijob = challenges.getValue("Minijob")
        assertEquals(setOf("EVNO 646 (cam 55)", "General"), state.tasksOf(minijob.id).map { it.title }.toSet())
        assertEquals(Timing.Ongoing(LocalDate(2026, 10, 27)), minijob.timing)

        val entries = state.timeEntriesOfUser(anna.id)
        assertEquals(5, entries.size)
        assertTrue(entries.all { it.isAssigned && !it.manual && !it.untimed })
        val evening = entries.single { it.date == LocalDate(2026, 10, 28) }
        assertEquals(LocalDate(2026, 10, 28).toEpochDays() * 86_400_000L + (21 * 60 + 13) * 60_000L, evening.startedAt)
        assertEquals((17 * 60 + 58) * 1000L, evening.durationMillis)
    }

    @Test
    fun monthByMonthGivesTheSameAsAllAtOnce() {
        import(november)
        import(october)
        val oneByOne = state.normalized(anna.id)

        val other = testContainer(clock = clock)
        val user = assertNotNull(other.auth.register("Anna", "anna@example.com", "secret1"))
        val together = ClockifyImporter(other.store, clock) { TimeZone.UTC }
        together.import(together.preview(listOf(october, november).map { it.encodeToByteArray() }, user.id), user.id)

        // Ids depend on the user, so compare what the user sees.
        assertEquals(oneByOne, other.store.current.normalized(user.id))
    }

    /** Titles, windows and entries, independent of ids and timestamps. */
    private fun LocalState.normalized(userId: String) = Triple(
        // The title keeps the spelling of the first import, so only its case may differ.
        challenges.filter { it.creatorId == userId }.map { it.title.lowercase() to it.timing }.sortedBy { it.first },
        participations.filter { it.userId == userId }.map { it.startDate to it.endDate }.sortedBy { it.first },
        timeEntriesOfUser(userId).map { Triple(it.date, it.startedAt, it.durationMillis) }.sortedBy { it.second },
    )

    @Test
    fun reimportingAddsNothing() {
        import(october)
        val before = state
        val again = assertIs<ClockifyImport.Nothing>(import(october))
        assertTrue(again.reasons.isNotEmpty())
        assertEquals(before.timeEntries, state.timeEntries)

        val preview = importer.preview(listOf(october, november).map { it.encodeToByteArray() }, anna.id)
        assertEquals(2, preview.newEntries)
        assertEquals(3, preview.duplicates)
        assertIs<ClockifyImport.Imported>(importer.import(preview, anna.id))
        assertEquals(5, state.timeEntriesOfUser(anna.id).size)
        assertEquals(2, clockifyChallenges().size)
    }

    @Test
    fun projectsAreOpenEndedAndOldOnesStartSwitchedOff() {
        import(old, november)
        val work = clockifyChallenges().single { it.title == "work" }
        assertTrue(work.trackingOnly)
        assertEquals(Timing.Ongoing(LocalDate(2022, 3, 15)), work.timing)
        val workRun = state.participations.single { it.challengeId == work.id }
        assertEquals(ONGOING_END, workRun.endDate)
        // No time in the last 60 days: off in the tracker; November's projects stay on.
        assertTrue(workRun.trackerHidden)
        assertTrue(state.participations.filter { it.challengeId != work.id && it.userId == anna.id }.none { it.trackerHidden })

        // An older month widens the project; the user's switch survives later imports.
        container.challenges.setTrackerHidden(anna.id, work.id, hidden = false)
        import(HEADER + row("Work", "Website", "01/02/2021", "10:00:00", "01:00:00"))
        assertEquals(Timing.Ongoing(LocalDate(2021, 2, 1)), clockifyChallenges().single { it.id == work.id }.timing)
        assertEquals(false, state.participations.single { it.challengeId == work.id }.trackerHidden)
        assertEquals(1, state.tasksOf(work.id).size)
    }

    @Test
    fun importedHistoryNeverBreaksTheStreakOrFillsToday() {
        import(old, october, november)
        val today = clock.today()
        val todayState = state.todayUiState(anna.id, today, today)
        assertTrue(todayState.active.all { it.tasks.isEmpty() })

        val streak = state.streakOf(anna.id, today, TimeZone.UTC)
        assertTrue(streak.days.values.none { it == StreakDay.MISSED })
    }

    @Test
    fun importedTimeCountsInTheStatistics() {
        import(old, october, november)
        val all = DateWindow(LocalDate(2022, 1, 1), clock.today())
        val stats = state.timeStatsUiState(anna.id, null, StatsSelection.Custom(all), clock.today(), clock.nowMillis()).stats
        val expected = (2 * 3600 + 11 * 60 + 54 + 17 * 60 + 58 + 3600 + 2 * 3600 + 30 * 60 + 90 * 60) * 1000L
        assertEquals(expected, stats.total)
        assertEquals(setOf("Minijob", "Uni - OOP2", "work"), stats.groups.map { it.title }.toSet())

        val minijob = clockifyChallenges().single { it.title == "Minijob" }
        val byTask = state.timeStatsUiState(anna.id, minijob.id, StatsSelection.Custom(all), clock.today(), clock.nowMillis())
        assertEquals(setOf("EVNO 646 (cam 55)", "General"), byTask.stats.groups.map { it.title }.toSet())
    }

    @Test
    fun longImportedChallengesStayEditable() {
        import(old)
        // E.g. the user gave the project fixed dates that span years.
        val long = Timing.Fixed(LocalDate(2022, 3, 15), LocalDate(2025, 1, 20))
        container.store.update { st -> st.copy(challenges = st.challenges.map { if (it.trackingOnly) it.copy(timing = long) else it }) }
        val work = clockifyChallenges().single()
        val draft = ChallengeDraft.from(work, state.tasksOf(work.id))
        // Nearly three years: too long for a new challenge, fine to keep.
        assertNotNull(draft.validate())
        assertEquals(null, draft.validate(keptTiming = work.timing))
        val renamed = assertNotNull(container.challenges.update(work.id, draft.copy(title = "Work"), anna.id))
        assertEquals("Work", renamed.title)
        assertEquals(work.timing, renamed.timing)
        // A new window still has to follow the rules.
        val tooLong = Timing.Fixed(LocalDate(2020, 1, 1), LocalDate(2025, 1, 1))
        assertEquals(null, container.challenges.update(work.id, draft.copy(timing = tooLong), anna.id))
    }

    @Test
    fun allTimeStartsAtTheFirstEntry() {
        import(old, october)
        val first = state.timeEntriesOfUser(anna.id).minOf { it.date }
        assertEquals(DateWindow(LocalDate(2022, 3, 15), clock.today()), RangePreset.ALL_TIME.range(clock.today(), first))
        assertEquals(DateWindow(clock.today(), clock.today()), RangePreset.ALL_TIME.range(clock.today()))
    }

    @Test
    fun existingDataStaysUntouched() {
        val before = state
        import(october)
        assertTrue(state.challenges.containsAll(before.challenges))
        assertTrue(state.timeEntries.containsAll(before.timeEntries))
        assertEquals(before.accounts, state.accounts)
    }

    @Test
    fun clockifysTaskIsTheTaskAndTheDescriptionOnlyWithoutOne() {
        import(
            HEADER +
                row("Agency", "Call with client", "10/11/2026", "10:00:00", "00:45:00", task = "Meetings") +
                row("Agency", "", "11/11/2026", "10:00:00", "00:30:00", task = "Meetings") +
                row("Agency", "Invoices", "12/11/2026", "10:00:00", "00:30:00"),
        )
        val challenge = clockifyChallenges().single()
        assertEquals(setOf("Meetings", "Invoices"), state.tasksOf(challenge.id).map { it.title }.toSet())
        assertTrue(state.timeEntriesOfUser(anna.id).all { it.description.isEmpty() })
    }

    /** What the fixed import makes of October's "Uni - OOP2" PDF line: project "Uni", task "OOP2". */
    private val octoberFixed = HEADER +
        row("Minijob", "EVNO 646 (cam 55)", "28/10/2026", "21:13:00", "00:17:58") +
        row("Minijob", "", "27/10/2026", "09:00:00", "01:00:00") +
        row("Uni", "Lernen", "03/10/2026", "10:00:00", "02:00:00", task = "OOP2")

    @Test
    fun oldProjectTaskChallengesAreOnlyMergedWhenAsked() {
        // Before the fix a PDF's "Uni - OOP2" line was imported as a project of that name, like this CSV row.
        import(october)
        assertEquals(listOf("Uni - OOP2"), importer.splitProjects(anna.id).map { it.title })
        assertTrue(importer.shouldOfferMerge(anna.id))
        assertEquals(setOf("Minijob", "Uni - OOP2"), clockifyChallenges().map { it.title }.toSet())

        importer.markMergeOffered()
        assertTrue(!importer.shouldOfferMerge(anna.id))
        assertEquals(1, importer.splitProjects(anna.id).size) // still mergeable from the settings
    }

    @Test
    fun mergingMovesTheTimeIntoTheProjectAsATask() {
        import(october)
        // A "Uni" project already exists, e.g. from time without a task.
        import(HEADER + row("Uni", "", "05/10/2026", "09:00:00", "00:30:00"))
        val before = state.timeEntriesOfUser(anna.id).sumOf { it.durationMillis }

        assertEquals(1, importer.mergeSplitProjects(anna.id))
        assertTrue(importer.splitProjects(anna.id).isEmpty())
        assertTrue(!importer.shouldOfferMerge(anna.id))

        val challenges = clockifyChallenges().associateBy { it.title }
        assertEquals(setOf("Minijob", "Uni"), challenges.keys)
        val uni = challenges.getValue("Uni")
        assertEquals(setOf("General", "OOP2"), state.tasksOf(uni.id).map { it.title }.toSet())
        assertEquals(Timing.Ongoing(LocalDate(2026, 10, 3)), uni.timing)
        val oop2 = state.tasksOf(uni.id).single { it.title == "OOP2" }
        val uniParticipation = state.participations.single { it.challengeId == uni.id }
        assertEquals(LocalDate(2026, 10, 3), uniParticipation.startDate)
        val moved = state.timeEntriesOfUser(anna.id).filter { it.taskTemplateId == oop2.id }
        assertEquals(1, moved.size)
        assertEquals(uniParticipation.id, moved.single().participationId)
        assertEquals(before, state.timeEntriesOfUser(anna.id).sumOf { it.durationMillis })

        // Importing the same month with the fixed import finds every entry again.
        val preview = importer.preview(listOf(octoberFixed.encodeToByteArray()), anna.id)
        assertEquals(0, preview.newEntries)
    }

    @Test
    fun mergingAfterTheFixedImportDropsTheDoubleTime() {
        import(october)
        import(octoberFixed) // the same time again, now in "Uni" / "OOP2"
        importer.mergeSplitProjects(anna.id)
        assertEquals(setOf("Minijob", "Uni"), clockifyChallenges().map { it.title }.toSet())
        assertEquals(3, state.timeEntriesOfUser(anna.id).size)
    }

    @Test
    fun ordinaryProjectsAreNeverOffered() {
        import(HEADER + row("Minijob", "x", "10/11/2026", "10:00:00", "00:45:00"))
        assertTrue(importer.splitProjects(anna.id).isEmpty())
        assertTrue(!importer.shouldOfferMerge(anna.id))
    }

    @Test
    fun billableAndRatesComeAlongWithARaise() {
        val header = "Project,Description,Billable,Start Date,Start Time,Duration (h),Billable Rate (EUR),Billable Amount (EUR)\n"
        fun line(date: String, billable: String, rate: String) = "Bäder Aachen,Pools,$billable,$date,08:00:00,01:00:00,$rate,0\n"
        val csv = header +
            line("03/10/2026", "Yes", "17.00") +
            line("04/10/2026", "No", "0.00") +
            line("02/11/2026", "Yes", "19,00") +
            line("01/10/2026", "Yes", "17.00")
        val parsed = parseClockifyCsv(listOf(csv)).entries
        assertEquals(listOf(true, false, true, true), parsed.map { it.billable })
        assertEquals(1900L, parsed[2].rateCents)

        assertIs<ClockifyImport.Imported>(import(csv))
        val project = clockifyChallenges().single()
        val participation = assertNotNull(state.activeParticipation(project.id, anna.id))
        assertTrue(participation.billable)
        assertEquals(
            listOf(HourlyRate(null, 1700), HourlyRate(LocalDate(2026, 11, 2), 1900)),
            participation.rates,
        )
        // Only the "No" entry carries its own switch.
        val entries = state.timeEntries.filter { it.participationId == participation.id }
        assertEquals(listOf(false), entries.mapNotNull { it.billable })

        // A rate set in the app is kept on the next import.
        container.challenges.setRate(anna.id, project.id, 2500, from = null, replaceAll = true)
        import(header + line("05/11/2026", "Yes", "19.00"))
        assertEquals(listOf(HourlyRate(null, 2500)), state.activeParticipation(project.id, anna.id)!!.rates)
    }

    @Test
    fun ratesThatGoBackAreKept() {
        fun entry(day: Int, cents: Long) =
            ClockifyEntry("P", "", "", LocalDate(2026, 1, day), LocalTime(8, 0), 3_600_000L, billable = true, rateCents = cents)
        val rates = importedRates(listOf(entry(1, 1700), entry(5, 1900), entry(9, 1700), entry(10, 1700)))
        assertEquals(listOf(1700L, 1900L, 1700L), rates.map { it.centsPerHour })
        assertEquals(listOf(null, LocalDate(2026, 1, 5), LocalDate(2026, 1, 9)), rates.map { it.from })
    }

    @Test
    fun mergingKeepsTheOldEntryIdsAsDeletedCopies() {
        import(october)
        val oldIds = state.timeEntries.filter { !it.deleted }.map { it.id }.toSet()
        val visibleBefore = state.timeEntriesOfUser(anna.id).map { it.date to it.durationMillis }.sortedBy { it.toString() }

        importer.mergeSplitProjects(anna.id)

        val moved = state.timeEntries.filter { it.id in oldIds && it.deleted }
        assertEquals(1, moved.size, "the Uni - OOP2 entry got a new id")
        assertTrue(state.timeEntries.none { it.id in oldIds && it.deleted && it.updatedAt == 0L })
        assertEquals(visibleBefore, state.timeEntriesOfUser(anna.id).map { it.date to it.durationMillis }.sortedBy { it.toString() })
        assertEquals(state.timeEntries.size, state.timeEntries.map { it.id }.toSet().size, "no id twice")
    }
}
