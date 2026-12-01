package tech.hookin.challengor.data

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import tech.hookin.challengor.domain.fallsOn
import tech.hookin.challengor.domain.tasksForDay
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.CameraFacing
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.DayNote
import tech.hookin.challengor.model.MILLIS_PER_MINUTE
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.RunningTimer
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.StreakFreeze
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.completionId
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.model.WorkTimelapse
import kotlin.random.Random
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * A made-up user, "Mia", who has used the app regularly for the past year. For demos and
 * screenshots only (debug builds); never part of normal starts. The same [SEED] gives the same year.
 */
object DemoData {
    const val USER_ID = "demo-mia"
    private const val SEED = 2025
    private const val STRETCH_ID = "demo-morning-stretch"

    /** Mia's own writing habit; its second round is going on now and its timed task films well. */
    private const val WRITING_ID = "demo-write-habit-100"
    const val WRITING_RUN_ID = "demo-run-writing-2"
    const val WRITING_TASK_ID = "$WRITING_ID-task-d-0"

    /** Mia's own challenge with the richest journey: many photos, notes and a collage video. */
    const val JOURNEY_CHALLENGE_ID = "demo-micro-adventures-52"
    const val JOURNEY_RUN_ID = "demo-run-micro"

    /** Yesterday's writing session, filmed as a work timelapse (frames drawn by the platform seeder). */
    const val WORK_LAPSE_ID = "demo-worklapse"

    /** A collage video of the journey's photos (made by the platform seeder, which knows the photo ids). */
    const val COLLAGE_ID = "demo-collage"

    /** Mia's own day-plan challenge, with repeating tasks above the per-day to-dos. */
    const val SPANISH_ID = "demo-spanish-30"
    const val SPANISH_RUN_ID = "demo-run-spanish"

    /** Coral in the challenge palette: Mia picked her own colour for Spanish. */
    private const val SPANISH_COLOR = 5

    /** Days back from today that the calendar screenshot shows the week of, so it has days with tracked time. */
    const val CALENDAR_DAYS_BACK = 3

    enum class PhotoTheme { OUTDOORS, READING, WRITING, ADVENTURE, STRETCH, CITY }

    /** A progress photo the platform should draw and store for this day. */
    data class PhotoWish(val participationId: String, val date: LocalDate, val theme: PhotoTheme, val takenAt: Long)

    class Result(val state: LocalState, val photos: List<PhotoWish>)

    private class Run(
        val id: String,
        val challengeId: String,
        val start: LocalDate,
        val days: Int,
        /** Chance that a single task of this day gets done. */
        val chance: (LocalDate) -> Double,
        val notes: List<String>,
        val noteChance: Double,
        val theme: PhotoTheme?,
        val photoChance: Double,
        val leftOn: LocalDate? = null,
    ) {
        val end: LocalDate get() = start.plus(DatePeriod(days = days - 1))
    }

    fun build(today: LocalDate, timeZone: TimeZone, now: Long): Result {
        val random = Random(SEED)
        val yearAgo = today.minus(DatePeriod(years = 1))
        fun at(date: LocalDate, hour: Int, minute: Int = 0) = millisOf(date, hour, minute, timeZone)

        // The demo year predates earned freezes, so its missed days keep the old weekly freeze.
        var state = SampleData.seed(LocalState(adFreezesSince = today, schemaVersion = LocalState.SCHEMA_VERSION), today, now)
        val mia = LocalAccount(
            id = USER_ID,
            name = "Mia",
            email = "",
            createdAt = at(yearAgo, 19, 42),
            role = Role.USER,
            passwordHash = "",
            salt = "",
        )
        val stretchCreated = LocalDate(today.year, 8, 31)
        val stretch = Challenge(
            id = STRETCH_ID,
            creatorId = USER_ID,
            title = "Morning stretch",
            description = "Ten minutes of stretching before breakfast. My back thanks me every day.",
            topics = listOf("fitness", "habits"),
            visibility = Visibility.PUBLIC,
            scheduleMode = ScheduleMode.DAILY_REPEAT,
            timing = Timing.Relative(30),
            createdAt = at(stretchCreated, 21, 5),
            updatedAt = at(stretchCreated, 21, 5),
        )
        val stretchTask = TaskTemplate(
            id = "$STRETCH_ID-task",
            challengeId = STRETCH_ID,
            dayIndex = null,
            title = "Stretch for 10 minutes",
            position = 0,
            updatedAt = stretch.createdAt,
        )
        val spanishCreated = today.minus(DatePeriod(days = 10))
        val spanish = Challenge(
            id = SPANISH_ID,
            creatorId = USER_ID,
            title = "Spanish in 30 days",
            description = "A short lesson every day, a new topic each day, and lots of flashcards. ¡Vamos!",
            topics = listOf("languages", "learning"),
            visibility = Visibility.PUBLIC,
            scheduleMode = ScheduleMode.DAY_PLAN,
            timing = Timing.Relative(30),
            createdAt = at(spanishCreated, 20, 40),
            updatedAt = at(spanishCreated, 21, 10),
        )
        val y = today.year
        // Mia's older own challenges, built like the samples that come with the app.
        val ownSamples = listOf(
            SampleData.Sample(WRITING_ID, USER_ID, writingHabit) to at(LocalDate(y, 2, 27), 21, 30),
            SampleData.Sample(JOURNEY_CHALLENGE_ID, USER_ID, microAdventures) to at(LocalDate(y, 4, 30), 19, 50),
        )
        val ownChallenges = ownSamples.map { (sample, created) ->
            with(SampleData) { sample.toChallenge() }.copy(createdAt = created, updatedAt = created)
        }
        val ownTasks = ownSamples.flatMap { (sample, created) ->
            with(SampleData) { sample.toTasks() }.map { it.copy(updatedAt = created) }
        }
        state = state.copy(
            accounts = state.accounts + mia,
            challenges = state.challenges + stretch + spanish + ownChallenges,
            tasks = state.tasks + stretchTask + spanishTasks(spanish.createdAt) + ownTasks,
            currentUserId = USER_ID,
        )

        val holiday = LocalDate(y, 7, 20)..LocalDate(y, 7, 29)
        // Days the app wasn't touched at all, so the streak breaks a few times over the year.
        val offDays = listOf(
            LocalDate(y, 1, 2)..LocalDate(y, 1, 4), // lazy days after New Year
            LocalDate(y, 2, 9)..LocalDate(y, 2, 12), // flu
            LocalDate(y, 5, 18)..LocalDate(y, 5, 20), // exam week
            holiday,
        )
        fun isOff(date: LocalDate) = offDays.any { date in it }
        fun usual(date: LocalDate): Double = when {
            date.month.ordinal == 0 && date.day <= 20 -> 0.72 // slow January
            date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY -> 0.84
            else -> 0.93
        }

        val runs = listOf(
            Run(
                "demo-run-read", "sample-read-365", yearAgo.plus(DatePeriod(days = 3)), 365,
                chance = { d ->
                    when {
                        d >= LocalDate(y, 7, 30) -> 1.0 // the long autumn streak, still going
                        else -> usual(d) - 0.05
                    }
                },
                notes = readingNotes, noteChance = 0.12, theme = PhotoTheme.READING, photoChance = 0.05,
            ),
            Run(
                "demo-run-outdoorsy", "sample-outdoorsy", LocalDate(y, 1, 1), 365,
                chance = { d -> usual(d) - 0.04 },
                notes = outdoorNotes, noteChance = 0.08, theme = PhotoTheme.OUTDOORS, photoChance = 0.07,
            ),
            Run(
                "demo-run-project-50", "sample-project-50", LocalDate(y, 2, 16), 50,
                chance = { d -> if (d < LocalDate(y, 3, 4)) 0.93 else 0.7 },
                notes = project50Notes, noteChance = 0.3, theme = null, photoChance = 0.0,
                leftOn = LocalDate(y, 3, 11),
            ),
            Run(
                "demo-run-writing", WRITING_ID, LocalDate(y, 3, 2), 100,
                chance = { d -> usual(d) },
                notes = writingNotes, noteChance = 0.15, theme = PhotoTheme.WRITING, photoChance = 0.06,
            ),
            Run(
                "demo-run-micro", JOURNEY_CHALLENGE_ID, LocalDate(y, 5, 4), 364,
                chance = { 0.9 },
                notes = microNotes, noteChance = 0.5, theme = PhotoTheme.ADVENTURE, photoChance = 0.6,
            ),
            Run(
                "demo-run-book", "sample-book-100", LocalDate(y, 8, 10), 100,
                chance = { d -> usual(d) },
                notes = bookNotes, noteChance = 0.14, theme = PhotoTheme.WRITING, photoChance = 0.04,
            ),
            Run(
                "demo-run-stretch-1", STRETCH_ID, LocalDate(y, 9, 1), 30,
                chance = { 1.0 },
                notes = stretchNotes, noteChance = 0.2, theme = PhotoTheme.STRETCH, photoChance = 0.1,
            ),
            Run(
                "demo-run-stretch-2", STRETCH_ID, LocalDate(y, 11, 1), 30,
                chance = { d -> if (d == today) 0.0 else 0.9 },
                notes = stretchNotes, noteChance = 0.15, theme = PhotoTheme.STRETCH, photoChance = 0.08,
            ),
            // Back to writing for a second round; yesterday's session was filmed, today's is still to do.
            Run(
                WRITING_RUN_ID, WRITING_ID, today.minus(DatePeriod(days = 33)), 100,
                chance = { d ->
                    when (d) {
                        today -> 0.0
                        today.minus(DatePeriod(days = 1)) -> 1.0
                        else -> usual(d)
                    }
                },
                // No photos: its sessions are filmed instead (the work timelapse).
                notes = writingNotes, noteChance = 0.2, theme = null, photoChance = 0.0,
            ),
            // Mia's own day plan, started a week and a half ago, with a photo of her notes now and then; today's lesson is still to do.
            Run(
                SPANISH_RUN_ID, SPANISH_ID, today.minus(DatePeriod(days = 9)), 30,
                chance = { d -> if (d == today) 0.0 else usual(d) },
                notes = spanishNotes, noteChance = 0.35, theme = PhotoTheme.READING, photoChance = 0.3,
            ),
        )

        val participations = mutableListOf<Participation>()
        val completions = mutableListOf<TaskCompletion>()
        val timeEntries = mutableListOf<TimeEntry>()
        val notes = mutableListOf<DayNote>()
        val photos = mutableListOf<PhotoWish>()

        for (run in runs) {
            val challenge = state.challenges.first { it.id == run.challengeId }
            val tasks = state.tasks.filter { it.challengeId == run.challengeId && !it.deleted }
            val joinedAt = at(run.start, 8, random.nextInt(0, 50))
            participations += Participation(
                id = run.id,
                challengeId = run.challengeId,
                userId = USER_ID,
                startDate = run.start,
                endDate = run.end,
                joinedAt = joinedAt,
                updatedAt = run.leftOn?.let { at(it, 20, 15) } ?: joinedAt,
                left = run.leftOn != null,
                colorIndex = if (run.id == SPANISH_RUN_ID) SPANISH_COLOR else null,
            )
            val lastDay = minOf(run.end, today, run.leftOn?.minus(DatePeriod(days = 1)) ?: run.end)
            var date = run.start
            while (date <= lastDay) {
                val dayIndex = run.start.daysUntil(date)
                // Repeating tasks (also those of a day plan) only on the days their rule puts them.
                val todays = tasksForDay(challenge.scheduleMode, tasks, dayIndex)
                    .filter { it.dayIndex != null || it.recurrence.fallsOn(date) }
                val chance = if (isOff(date)) 0.0 else run.chance(date)
                // Reading happens in the evening, everything else whenever the day allows.
                val hour = if (run.challengeId == "sample-read-365") random.nextInt(20, 23) else random.nextInt(7, 21)
                // Nothing today is logged later than now; each run a little earlier than the one before.
                val doneAt = at(date, hour, random.nextInt(0, 60))
                    .let { if (date == today) minOf(it, now - (15 + 35 * runs.indexOf(run)) * MILLIS_PER_MINUTE) else it }
                var anyDone = false
                var allDone = todays.isNotEmpty()
                for (task in todays) {
                    val done = random.nextDouble() < chance
                    val target = task.target
                    when {
                        target == null -> if (done) {
                            completions += TaskCompletion(run.id, task.id, date, true, doneAt)
                        }
                        task.timed -> {
                            val minutes = when {
                                // Long-running goals stay just below their total, so they aren't "completed" early.
                                done && run.days > 300 -> target + random.nextInt(0, 3)
                                done -> target + random.nextInt(0, target + 1) + if (random.nextInt(8) == 0) target else 0
                                random.nextInt(3) == 0 -> random.nextInt(target / 4 + 1, target)
                                else -> 0
                            }
                            if (minutes > 0) {
                                val start = doneAt - minutes * MILLIS_PER_MINUTE
                                timeEntries += TimeEntry(
                                    id = "${run.id}:${task.id}:$date",
                                    participationId = run.id,
                                    taskTemplateId = task.id,
                                    date = date,
                                    startedAt = start,
                                    durationMillis = minutes * MILLIS_PER_MINUTE + random.nextLong(0, 59_000),
                                    manual = random.nextInt(10) == 0,
                                    updatedAt = doneAt,
                                    userId = USER_ID,
                                )
                                completions += TaskCompletion(run.id, task.id, date, false, doneAt, amount = minutes)
                            }
                        }
                        else -> {
                            val amount = when {
                                done -> target + random.nextInt(-50, target * 7 / 10)
                                random.nextInt(2) == 0 -> random.nextInt(target / 5, target)
                                else -> 0
                            }.coerceAtLeast(0)
                            if (amount > 0) {
                                completions += TaskCompletion(run.id, task.id, date, false, doneAt, amount = amount)
                            }
                        }
                    }
                    val reached = if (target == null) done else completions.lastOrNull()
                        ?.let { it.taskTemplateId == task.id && it.date == date && (it.amount ?: 0) >= target } == true
                    anyDone = anyDone || reached
                    allDone = allDone && reached
                }

                if (anyDone && run.notes.isNotEmpty() && random.nextDouble() < run.noteChance) {
                    notes += DayNote(run.id, date, run.notes[random.nextInt(run.notes.size)], updatedAt = doneAt + 120_000)
                }
                if (allDone && run.theme != null && random.nextDouble() < run.photoChance) {
                    val count = if (random.nextInt(5) == 0) 2 else 1
                    repeat(count) { photos += PhotoWish(run.id, date, run.theme, doneAt + it * 90_000) }
                }
                date = date.plus(DatePeriod(days = 1))
            }
        }

        // Yesterday's writing session, filmed with the front camera. Its frames are drawn by the seeder.
        val yesterday = today.minus(DatePeriod(days = 1))
        val session = timeEntries.firstOrNull { it.participationId == WRITING_RUN_ID && it.date == yesterday }
        val workLapse = session?.let {
            val progress = workLapseProgressAfter(it.durationMillis)
            WorkTimelapse(
                id = WORK_LAPSE_ID,
                participationId = WRITING_RUN_ID,
                taskId = WRITING_TASK_ID,
                date = yesterday,
                camera = CameraFacing.FRONT,
                frameCount = progress.frameCount,
                captureIntervalMs = progress.intervalMs,
                startedAt = it.startedAt,
                recordedMs = it.durationMillis,
                finished = true,
                updatedAt = it.startedAt + it.durationMillis,
            )
        }

        // Today's writing is untouched, so focus mode and the tracker start it from zero.
        timeEntries.removeAll { it.participationId == WRITING_RUN_ID && it.date == today }
        completions.removeAll { it.participationId == WRITING_RUN_ID && it.date == today }
        timeEntries += unassignedTime(today, now, ::at)

        state = state.copy(
            calendarEvents = calendarEvents(today, timeZone, now),
            // The writing round first: on Today it leads with its timer and camera buttons.
            participations = state.participations + participations.sortedBy { it.id != WRITING_RUN_ID },
            completions = completions,
            timeEntries = timeEntries,
            notes = notes.distinctBy { it.id },
            workTimelapses = listOfNotNull(workLapse),
            // Two freezes earned by watching ads lately, so the streak sheet shows the full 2 of 2.
            streakFreezes = listOf(
                StreakFreeze("demo-freeze-1", USER_ID, today.minus(DatePeriod(days = 9))),
                StreakFreeze("demo-freeze-2", USER_ID, today.minus(DatePeriod(days = 3))),
            ),
        )
        return Result(state, photos)
    }

    /** The day plan of [SPANISH_ID]: two repeating tasks, then a topic per day. */
    private fun spanishTasks(createdAt: Long): List<TaskTemplate> {
        fun task(id: String, dayIndex: Int?, title: String, position: Int, recurrence: Recurrence? = null, timed: Boolean = false, target: Int? = null) =
            TaskTemplate(
                id = "$SPANISH_ID-$id", challengeId = SPANISH_ID, dayIndex = dayIndex, title = title, position = position,
                updatedAt = createdAt, target = target, unit = if (timed) "min" else null, timed = timed, recurrence = recurrence,
            )
        val repeating = listOf(
            task("lesson", null, "Language app lesson", 0, Recurrence.Daily, timed = true, target = 15),
            task("flashcards", null, "Review flashcards", 1, Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY))),
        )
        val days = (0 until 30).flatMap { day ->
            val topic = spanishTopics[day % spanishTopics.size]
            listOfNotNull(
                task("d$day-topic", day, if (day % 7 == 6) "Review the week, out loud" else "Learn: $topic", 0),
                if (day % 3 == 1) task("d$day-listen", day, "Listen to a podcast episode", 1) else null,
                if (day % 4 == 2) task("d$day-write", day, "Write 5 sentences about your day", 2) else null,
            )
        }
        return repeating + days
    }

    /**
     * Time without a challenge, typed into the tracker: emails, the tax return, guitar. Only on past
     * days and earlier today, all with a time of day so they show in the calendar.
     */
    private fun unassignedTime(today: LocalDate, now: Long, at: (LocalDate, Int, Int) -> Long): List<TimeEntry> {
        val random = Random(SEED + 1)
        val entries = mutableListOf<TimeEntry>()
        for (back in 20 downTo 0) {
            val date = today.minus(DatePeriod(days = back))
            val weekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
            val plan = buildList {
                if (!weekend) add(Triple("Emails", 9, 20 + random.nextInt(0, 25)))
                when (date.dayOfWeek) {
                    DayOfWeek.TUESDAY, DayOfWeek.THURSDAY -> add(Triple("Tax return", 14, 40 + random.nextInt(0, 50)))
                    DayOfWeek.WEDNESDAY -> add(Triple("Budget planning", 16, 30 + random.nextInt(0, 20)))
                    DayOfWeek.SATURDAY, DayOfWeek.SUNDAY -> add(Triple("Guitar practice", 11, 25 + random.nextInt(0, 30)))
                    else -> {}
                }
            }
            for ((title, hour, minutes) in plan) {
                val start = at(date, hour, random.nextInt(0, 30))
                val end = start + minutes * MILLIS_PER_MINUTE
                if (end > now) continue
                entries += TimeEntry(
                    id = "demo-free:$title:$date",
                    date = date,
                    startedAt = start,
                    durationMillis = minutes * MILLIS_PER_MINUTE,
                    updatedAt = end,
                    userId = USER_ID,
                    description = title,
                )
            }
        }
        return entries
    }

    /**
     * Mia's calendar: weekly writing slots linked to the writing task, a seminar and yoga, and a few
     * one-off plans in the week the calendar screenshot shows (see [CALENDAR_DAYS_BACK]).
     */
    @OptIn(ExperimentalTime::class)
    private fun calendarEvents(today: LocalDate, timeZone: TimeZone, now: Long): List<CalendarEvent> {
        fun instant(date: LocalDate, hour: Int, minute: Int = 0) = Instant.fromEpochMilliseconds(millisOf(date, hour, minute, timeZone))
        fun allDay(date: LocalDate) = Instant.fromEpochMilliseconds(millisOf(date, 0, 0, TimeZone.UTC))
        val shown = today.minus(DatePeriod(days = CALENDAR_DAYS_BACK))
        val monday = shown.minus(DatePeriod(days = shown.dayOfWeek.ordinal))
        val firstMonday = monday.minus(DatePeriod(days = 14))
        fun weekly(id: String, title: String, days: Set<DayOfWeek>, hour: Int, minute: Int, minutes: Int, color: Int?, link: TaskLink? = null) =
            CalendarEvent(
                id = "demo-event-$id",
                ownerId = USER_ID,
                title = title,
                start = instant(firstMonday, hour, minute),
                end = instant(firstMonday, hour, minute).plusMinutes(minutes),
                recurrence = Recurrence.Weekdays(days),
                link = link,
                colorIndex = color,
                updatedAt = now,
            )
        fun once(id: String, title: String, day: Int, hour: Int, minute: Int, minutes: Int, color: Int?, notes: String = "", reminder: Int? = null) =
            CalendarEvent(
                id = "demo-event-$id",
                ownerId = USER_ID,
                title = title,
                notes = notes,
                start = instant(monday.plus(DatePeriod(days = day)), hour, minute),
                end = instant(monday.plus(DatePeriod(days = day)), hour, minute).plusMinutes(minutes),
                colorIndex = color,
                reminderMinutes = reminder,
                updatedAt = now,
            )
        val workdays = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
        return listOf(
            weekly("writing", "Writing", workdays, 7, 30, 45, null, TaskLink(WRITING_RUN_ID, WRITING_TASK_ID)),
            weekly("seminar", "Seminar", setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), 10, 0, 90, 1),
            weekly("yoga", "Yoga class", setOf(DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), 18, 0, 60, 2),
            once("lunch", "Lunch with Lena", 1, 12, 30, 60, 4),
            once("dentist", "Dentist", 3, 15, 0, 45, 3, notes = "Check-up, bring the insurance card", reminder = 60),
            once("market", "Farmers' market", 5, 9, 30, 90, 4),
            CalendarEvent(
                id = "demo-event-birthday",
                ownerId = USER_ID,
                title = "Mum's birthday",
                start = allDay(monday.plus(DatePeriod(days = 4))),
                end = allDay(monday.plus(DatePeriod(days = 5))),
                allDay = true,
                colorIndex = 5,
                updatedAt = now,
            ),
        )
    }

    @OptIn(ExperimentalTime::class)
    private fun Instant.plusMinutes(minutes: Int): Instant = Instant.fromEpochMilliseconds(toEpochMilliseconds() + minutes * MILLIS_PER_MINUTE)

    /** The frames a recording of [recordedMs] ends with, by the same rules as a real one. */
    fun workLapseProgressAfter(recordedMs: Long): WorkLapseProgress {
        var progress = WorkLapseProgress()
        while (WorkLapseFrames.isFrameDue(progress, recordedMs)) {
            progress = WorkLapseFrames.afterFrame(progress)
            if (progress.needsHalving) progress = WorkLapseFrames.halved(progress)
        }
        return progress
    }

    /**
     * For the focus-mode screenshot: today's writing timer running for [minutes] already.
     * The recording bubble beside it is faked by the platform (no camera in a demo).
     */
    fun withRunningWritingTimer(state: LocalState, today: LocalDate, now: Long, minutes: Int): LocalState =
        state.copy(
            // One timer at a time, like starting it in the app.
            runningTimers = listOf(RunningTimer(WRITING_RUN_ID, WRITING_TASK_ID, today, now - minutes * MILLIS_PER_MINUTE, userId = USER_ID)),
        )

    /**
     * For the day-complete screenshot: every task Mia has today ticked off, timed ones with an entry
     * that ended a little before [now]. [withTodayAsSeeded] undoes it.
     */
    fun withDayComplete(state: LocalState, today: LocalDate, now: Long): LocalState {
        val completions = state.completions.toMutableList()
        val entries = state.timeEntries.toMutableList()
        var end = now - 5 * MILLIS_PER_MINUTE
        state.participations
            .filter { it.userId == USER_ID && !it.left && today in it.startDate..it.endDate }
            .forEach { participation ->
                val challenge = state.challenge(participation.challengeId) ?: return@forEach
                val mine = completions.filter { it.participationId == participation.id }
                val due = tasksForDay(challenge.scheduleMode, state.tasksOf(challenge.id), participation.startDate.daysUntil(today), today, mine)
                for (task in due) {
                    val target = task.target
                    val logged = completions.find { it.participationId == participation.id && it.taskTemplateId == task.id && it.date == today }
                    if (logged != null && (if (target == null) logged.done else (logged.amount ?: 0) >= target)) continue
                    completions.removeAll { it.id == completionId(participation.id, task.id, today) }
                    if (task.timed && target != null) {
                        val missing = target - (logged?.amount ?: 0)
                        entries += TimeEntry(
                            id = "demo-done:${participation.id}:${task.id}:$today",
                            participationId = participation.id,
                            taskTemplateId = task.id,
                            date = today,
                            startedAt = end - missing * MILLIS_PER_MINUTE,
                            durationMillis = missing * MILLIS_PER_MINUTE,
                            updatedAt = end,
                            userId = USER_ID,
                        )
                        end -= (missing + 10) * MILLIS_PER_MINUTE
                    }
                    completions += TaskCompletion(participation.id, task.id, today, target == null, now, amount = target)
                }
            }
        return state.copy(completions = completions, timeEntries = entries)
    }

    /**
     * Today's ticks and tracked time back as the seeder left them (from a [fresh] build of the same
     * day), after [withDayComplete] or anything done by hand in between.
     */
    fun withTodayAsSeeded(state: LocalState, fresh: LocalState, today: LocalDate): LocalState = state.copy(
        completions = state.completions.filter { it.date != today } + fresh.completions.filter { it.date == today },
        timeEntries = state.timeEntries.filter { it.date != today || it.userId != USER_ID } +
            fresh.timeEntries.filter { it.date == today },
    )

    @OptIn(ExperimentalTime::class)
    private fun millisOf(date: LocalDate, hour: Int, minute: Int, timeZone: TimeZone): Long =
        LocalDateTime(date, LocalTime(hour, minute)).toInstant(timeZone).toEpochMilliseconds()

    private val readingNotes = listOf(
        "Finished \"The Midnight Library\". Cried a little.",
        "Only 12 minutes tonight, eyes kept closing.",
        "Read on the balcony with tea. Perfect.",
        "Started a new crime novel, can't put it down.",
        "Audiobook on the train counts too, right?",
        "Book club pick this month is heavy going.",
        "Read to the end of the chapter and then three more.",
        "Library run: four new books on the nightstand.",
        "Reading instead of scrolling. Feels so much better.",
        "Kindle died, switched to paper. Old school.",
    )
    private val outdoorNotes = listOf(
        "Rainy walk, but I went anyway.",
        "Lunch break in the park, first sun this year!",
        "Frost on the meadow, so pretty.",
        "Just around the block, but it counts.",
        "Long walk by the river after work.",
        "Biked to the office instead of taking the tram.",
        "Snow! Built a tiny snowman on the balcony.",
        "Sat outside for coffee, 4 degrees, worth it.",
    )
    private val project50Notes = listOf(
        "Up at 6:45, felt like a hero.",
        "Ten pages and a green smoothie. Day done.",
        "No phone in the morning is the hardest part.",
        "Skipped the workout, too tired after work.",
        "Too many rules at once for me right now.",
    )
    private val writingNotes = listOf(
        "Journaled about the weekend.",
        "Wrote a short poem about the rain.",
        "20 minutes flew by today.",
        "Blank page for 10 minutes, then it flowed.",
        "Started a short story about a lighthouse keeper.",
        "Wrote in the café, people watching helps.",
    )
    private val microNotes = listOf(
        "Slept in a hammock in the forest. Owls!",
        "Sunrise hike up the hill with a thermos.",
        "Swam in the lake at 7 am. Freezing and amazing.",
        "Took the first train to nowhere and walked back.",
        "Picnic dinner on the hill with friends.",
        "Night walk with a head torch.",
        "Cycled to the next village for cake.",
        "Foraged blackberries along the old railway.",
    )
    private val bookNotes = listOf(
        "Chapter 3 done. My heroine finally left the village.",
        "1,600 words, on fire today.",
        "Hard day, only got 600 words out.",
        "Plot twist came to me in the shower.",
        "Halfway! 50,000 words!",
        "Rewrote nothing, just kept going. Rule is rule.",
        "Wrote on the train both ways.",
    )
    private val microAdventureTitles = listOf(
        "Sleep outside under the stars",
        "Hike to watch the sunrise",
        "Swim in a lake, river or the sea",
        "Take a random train and get off at a place you don't know",
        "Cook a meal over a campfire",
        "Climb the highest hill nearby",
        "Walk through the night under a full moon",
        "Cycle to a town you have never visited",
        "Explore a forest without a map, then find your way back",
        "Go wild camping or sleep in a hammock",
        "Paddle a canoe, kayak or stand-up board",
        "Watch the sunset from a rooftop or hill",
        "Walk from your home to the next town",
        "Have breakfast at a viewpoint",
        "Find a waterfall",
        "Go stargazing far away from city lights",
        "Try bouldering or climbing",
        "Explore a cave or an old tunnel",
        "Go foraging for berries, mushrooms or herbs with a guide",
        "Take a night walk in the woods",
        "Follow a river from its source or to its mouth",
        "Ride a horse",
        "Visit an island",
        "Go on a tour of a castle or ruin",
        "Hike a trail in the rain and enjoy it",
        "Sleep in a mountain hut",
        "Go to the beach in the off-season",
        "Make a fire without matches",
        "Watch wild animals at dawn",
        "Explore a nearby city by night",
        "Go on a long walk with no destination",
        "Try a water sport you have never done",
        "Climb a tree like you did as a kid",
        "Visit a nature reserve",
        "Hike to a summit cross or a lookout tower",
        "Take a ferry somewhere",
        "Have a picnic in an unusual place",
        "Spend a day completely offline outdoors",
        "Walk barefoot through grass, sand and mud",
        "Watch a storm from a safe place",
        "Go on a snow hike or build an igloo",
        "Try ice skating on a lake or outdoor rink",
        "Find a hot spring or go to a sauna by a lake",
        "Take a winter swim",
        "Hike a section of a long-distance trail",
        "Cycle a route along a river",
        "Spend a night in a bivvy bag or tarp",
        "Find the source of a stream",
        "Explore an abandoned railway line",
        "Go on a photo safari in nature",
        "Return to your favourite adventure of the year",
        "Write down your year of adventures and plan the next one",
    )

    private val writingHabit = daily(
        "100 days of writing",
        "Build a writing habit: 20 minutes a day for 100 days. Journal, story, poem – it all counts.",
        "writing, habits",
        100,
        timed("Write", 20),
    )

    private val microAdventures = plan(
        "52 micro-adventures",
        "One small adventure every week for a year. Close to home, cheap and unforgettable.",
        "adventure, outdoors",
        364,
        microAdventureTitles.withIndex().associate { (week, title) -> week * 7 + 6 to listOf(task(title)) } +
            (0 until 364).filter { it % 7 == 0 }.associateWith { listOf(task("Plan this week's adventure")) },
    )

    private val spanishTopics = listOf(
        "Greetings and introductions", "Numbers 1 to 100", "Ordering in a café", "Days and months",
        "Asking for directions", "Family words", "At the market", "Talking about the weather",
        "Ser vs. estar", "Hobbies", "At the doctor's", "Past tense: -ar verbs", "Travel and trains",
    )
    private val spanishNotes = listOf(
        "Ordered my coffee in Spanish in my head. Progress!",
        "Ser vs. estar is going to haunt me.",
        "Flashcards on the tram, 40 words in 10 minutes.",
        "Understood half of the podcast without subtitles!",
        "Wrote about my day: short, but all in Spanish.",
    )
    private val stretchNotes = listOf(
        "Back feels so much better.",
        "Stretched with the cat watching. Judging.",
        "Did the yoga flow from the video again.",
        "Touched my toes for the first time in years!",
    )
}
