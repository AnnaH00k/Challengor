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
import tech.hookin.challengor.model.CameraFacing
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.DayNote
import tech.hookin.challengor.model.MILLIS_PER_MINUTE
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.RunningTimer
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.StreakFreeze
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.model.WorkTimelapse
import kotlin.random.Random
import kotlin.time.ExperimentalTime

/**
 * A made-up user, "Mia", who has used the app regularly for the past year. For demos and
 * screenshots only (debug builds); never part of normal starts. The same [SEED] gives the same year.
 */
object DemoData {
    const val USER_ID = "demo-mia"
    private const val SEED = 2025
    private const val STRETCH_ID = "demo-morning-stretch"

    /** The second round of "100 days of writing", going on now; its timed task films well. */
    const val WRITING_RUN_ID = "demo-run-writing-2"
    const val WRITING_TASK_ID = "sample-write-habit-100-task-d-0"

    /** The challenge with the richest journey: many photos, notes and a collage video. */
    const val JOURNEY_CHALLENGE_ID = "sample-micro-adventures-52"
    const val JOURNEY_RUN_ID = "demo-run-micro"

    /** Yesterday's writing session, filmed as a work timelapse (frames drawn by the platform seeder). */
    const val WORK_LAPSE_ID = "demo-worklapse"

    /** A collage video of the journey's photos (made by the platform seeder, which knows the photo ids). */
    const val COLLAGE_ID = "demo-collage"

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
        state = state.copy(
            accounts = state.accounts + mia,
            challenges = state.challenges + stretch,
            tasks = state.tasks + stretchTask,
            currentUserId = USER_ID,
        )

        val y = today.year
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
                "demo-run-read", "sample-read-366", yearAgo.plus(DatePeriod(days = 3)), 366,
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
                "demo-run-new-things", "sample-new-things-30", LocalDate(y, 1, 5), 30,
                chance = { 1.0 },
                notes = newThingsNotes, noteChance = 0.45, theme = PhotoTheme.CITY, photoChance = 0.2,
            ),
            Run(
                "demo-run-project-50", "sample-project-50", LocalDate(y, 2, 16), 50,
                chance = { d -> if (d < LocalDate(y, 3, 4)) 0.93 else 0.7 },
                notes = project50Notes, noteChance = 0.3, theme = null, photoChance = 0.0,
                leftOn = LocalDate(y, 3, 11),
            ),
            Run(
                "demo-run-writing", "sample-write-habit-100", LocalDate(y, 3, 2), 100,
                chance = { d -> usual(d) },
                notes = writingNotes, noteChance = 0.15, theme = PhotoTheme.WRITING, photoChance = 0.06,
            ),
            Run(
                "demo-run-explore", "sample-explore-21", LocalDate(y, 4, 11), 21,
                chance = { 1.0 },
                notes = exploreNotes, noteChance = 0.6, theme = PhotoTheme.CITY, photoChance = 0.55,
            ),
            Run(
                "demo-run-micro", "sample-micro-adventures-52", LocalDate(y, 5, 4), 364,
                chance = { 0.9 },
                notes = microNotes, noteChance = 0.5, theme = PhotoTheme.ADVENTURE, photoChance = 0.6,
            ),
            Run(
                "demo-run-wild-weekend", "sample-wild-weekend", LocalDate(y, 7, 17), 3,
                chance = { 1.0 },
                notes = weekendNotes, noteChance = 1.0, theme = PhotoTheme.ADVENTURE, photoChance = 1.0,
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
                WRITING_RUN_ID, "sample-write-habit-100", today.minus(DatePeriod(days = 33)), 100,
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
            )
            val lastDay = minOf(run.end, today, run.leftOn?.minus(DatePeriod(days = 1)) ?: run.end)
            var date = run.start
            while (date <= lastDay) {
                val dayIndex = run.start.daysUntil(date)
                val todays = tasks.filter {
                    if (challenge.scheduleMode == ScheduleMode.DAILY_REPEAT) it.dayIndex == null else it.dayIndex == dayIndex
                }
                val chance = if (isOff(date)) 0.0 else run.chance(date)
                // Reading happens in the evening, everything else whenever the day allows.
                val hour = if (run.challengeId == "sample-read-366") random.nextInt(20, 23) else random.nextInt(7, 21)
                val doneAt = at(date, hour, random.nextInt(0, 60))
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

        state = state.copy(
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
    private val newThingsNotes = listOf(
        "Tried bouldering for the first time. Arms are jelly.",
        "Cooked Ethiopian food. Injera is hard!",
        "Took a different tram line to the end and back.",
        "Went to a pottery class. My bowl is wonky.",
        "Ate a durian. Never again.",
        "Talked to a stranger at the bus stop. Nice old man.",
        "First time at a jazz bar.",
        "Learned to juggle three balls. Sort of.",
        "Visited the museum I've passed for 5 years.",
        "Wrote a letter by hand to my grandma.",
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
    private val exploreNotes = listOf(
        "Found a tiny courtyard behind the bakery.",
        "Old town tour with the city map like a tourist.",
        "Tried the Vietnamese place on the corner. New favourite.",
        "The view from the church tower!",
        "Walked a street I never noticed before.",
        "Market day, bought way too many strawberries.",
        "Local history museum was surprisingly good.",
        "Sunset at the old harbour.",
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
    private val weekendNotes = listOf(
        "Off we go! Backpack, no plan, train to the coast.",
        "Slept in a tiny guesthouse, best fish ever.",
        "Home tired and happy. Need more weekends like this.",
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
    private val stretchNotes = listOf(
        "Back feels so much better.",
        "Stretched with the cat watching. Judging.",
        "Did the yoga flow from the video again.",
        "Touched my toes for the first time in years!",
    )
}
