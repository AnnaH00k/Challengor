package tech.hookin.challengor.data

import kotlinx.datetime.DatePeriod
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.daysUntil
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import tech.hookin.challengor.domain.ONGOING_END
import tech.hookin.challengor.domain.fallsOn
import tech.hookin.challengor.domain.tasksForDay
import tech.hookin.challengor.model.CalendarEvent
import tech.hookin.challengor.model.CameraFacing
import tech.hookin.challengor.model.Challenge
import tech.hookin.challengor.model.DayNote
import tech.hookin.challengor.model.HourlyRate
import tech.hookin.challengor.model.MILLIS_PER_MINUTE
import tech.hookin.challengor.model.Participation
import tech.hookin.challengor.model.Recurrence
import tech.hookin.challengor.model.Role
import tech.hookin.challengor.model.RunningTimer
import tech.hookin.challengor.model.ScheduleMode
import tech.hookin.challengor.model.StreakFreeze
import tech.hookin.challengor.model.TaskCompletion
import tech.hookin.challengor.model.TaskLink
import tech.hookin.challengor.model.TaskTemplate
import tech.hookin.challengor.model.TimeEntry
import tech.hookin.challengor.model.Timing
import tech.hookin.challengor.model.Visibility
import tech.hookin.challengor.model.WorkTimelapse
import tech.hookin.challengor.model.completionId
import kotlin.random.Random
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * A made-up user, "Charlotte", who has used the app since she started studying computer science
 * four years ago. She learns Chinese and Hindi, runs, hikes and travels, works part time at a startup
 * (billed by the hour) and fights procrastination with small habit challenges.
 * For demos and screenshots only (debug builds); never part of normal starts.
 * Everything is worked out from `today`, and the same [SEED] gives the same four years.
 */
object DemoData {
    const val USER_ID = "demo-charlotte"
    private const val SEED = 2022

    /** Charlotte's portfolio day plan; its daily coding task films well and runs the focus timer. */
    const val PORTFOLIO_ID = "demo-portfolio-6"
    const val PORTFOLIO_RUN_ID = "demo-run-portfolio"
    const val PORTFOLIO_TASK_ID = "$PORTFOLIO_ID-code"

    /** Charlotte's own challenge with the richest journey: photos, notes and a collage video. */
    const val JOURNEY_CHALLENGE_ID = "demo-marathon-16"
    const val JOURNEY_RUN_ID = "demo-run-marathon"

    /** Her part-time job: tracking only, billed by the hour. */
    const val WORK_ID = "demo-startup-work"
    const val WORK_RUN_ID = "demo-run-work"
    const val WORK_TASK_ID = "$WORK_ID-frontend"

    /** Her studies: tracking only. */
    const val STUDIES_ID = "demo-cs-studies"
    const val STUDIES_RUN_ID = "demo-run-studies"

    /** Yesterday's portfolio coding session, filmed as a work timelapse (frames drawn by the platform seeder). */
    const val WORK_LAPSE_ID = "demo-worklapse"

    /** A collage video of the journey's photos (made by the platform seeder, which knows the photo ids). */
    const val COLLAGE_ID = "demo-collage"

    /** Days back from today that the calendar screenshot shows the week of, so it has days with tracked time. */
    const val CALENDAR_DAYS_BACK = 3

    /** Working student rate, then the junior developer rate (cents per hour). */
    const val STUDENT_RATE_CENTS = 1_500L
    const val JUNIOR_RATE_CENTS = 2_700L

    /** Charlotte's colours: shades of blue and cream, stored as custom ARGB (negative colour index). */
    private val NAVY = 0xFF1F3A5F.toInt()
    private val OCEAN = 0xFF3F6C9E.toInt()
    private val DENIM = 0xFF4A6FA5.toInt()
    private val SKY = 0xFF8FB8DE.toInt()
    private val MIST = 0xFFB9CCDD.toInt()
    private val SEA_STONE = 0xFF5F8A8B.toInt()
    private val CREAM = 0xFFE9DFC8.toInt()
    private val OAT = 0xFFD8CBB0.toInt()

    enum class PhotoTheme { TRAIL, MOUNTAINS, RUNNING, POOL_GYM, TRAVEL_CHINA, TRAVEL_INDIA, DESK_CODE, STUDY }

    /** The folder of a theme's stock photos in the demo media, e.g. `pool-gym`. */
    val PhotoTheme.folder: String get() = name.lowercase().replace('_', '-')

    /** A progress photo the platform should draw and store for this day. */
    data class PhotoWish(val participationId: String, val date: LocalDate, val theme: PhotoTheme, val takenAt: Long)

    class Result(val state: LocalState, val photos: List<PhotoWish>)

    /** The first day of Charlotte's history: the 1st of October about four years before [today]. */
    fun historyStart(today: LocalDate): LocalDate {
        val back = today.minus(DatePeriod(years = 4))
        val october = LocalDate(back.year, 10, 1)
        return if (october <= back) october else LocalDate(back.year - 1, 10, 1)
    }

    /** The day of the promotion to junior developer: the 1st of the month 18 months before [today]. */
    fun promotionDay(today: LocalDate): LocalDate =
        today.minus(DatePeriod(months = 18)).let { LocalDate(it.year, it.month, 1) }

    /** The first day at the startup: the 1st of November after [historyStart]. */
    fun workStart(today: LocalDate): LocalDate = historyStart(today).plusDays(31)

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
        /** Hour of day the tasks are usually done. */
        val hour: (LocalDate) -> Int,
        val color: Int? = null,
        val leftOn: LocalDate? = null,
        /** Task ids done today, for the cards the Today screenshot shows first; `null` = by [chance]. */
        val doneToday: Set<String>? = null,
        /** Ticked even on days away (the travel journal is the point of those days). */
        val travels: Boolean = false,
    ) {
        val end: LocalDate get() = start.plusDays(days - 1)
    }

    /** Task templates of one challenge, all with the same [createdAt]. */
    private class TaskList(val challengeId: String, val createdAt: Long) {
        val all = mutableListOf<TaskTemplate>()

        fun add(key: String, title: String, dayIndex: Int? = null, minutes: Int? = null, recurrence: Recurrence? = null): String {
            val id = "$challengeId-$key"
            all += TaskTemplate(
                id = id,
                challengeId = challengeId,
                dayIndex = dayIndex,
                title = title,
                position = all.count { it.dayIndex == dayIndex },
                updatedAt = createdAt,
                target = minutes,
                unit = if (minutes != null) "min" else null,
                timed = minutes != null,
                recurrence = recurrence,
            )
            return id
        }
    }

    fun build(today: LocalDate, timeZone: TimeZone, now: Long): Result {
        val random = Random(SEED)
        val start = historyStart(today)
        val y0 = start.year
        fun d(years: Int, month: Int, day: Int) = LocalDate(y0 + years, month, day)
        fun at(date: LocalDate, hour: Int, minute: Int = 0) = millisOf(date, hour, minute, timeZone)
        val yesterday = today.minusDays(1)
        val workStart = workStart(today)
        val promotion = promotionDay(today)

        // The demo history predates earned freezes, so its missed days keep the old weekly freeze.
        var state = SampleData.seed(LocalState(adFreezesSince = today, schemaVersion = LocalState.SCHEMA_VERSION), today, now)
        val charlotte = LocalAccount(
            id = USER_ID,
            name = "Charlotte",
            email = "",
            createdAt = at(start, 19, 42),
            role = Role.USER,
            passwordHash = "",
            salt = "",
        )

        // Days the app wasn't touched at all (except the travel journal on trips).
        val trips = listOf(
            d(1, 8, 5).let { it..it.plusDays(13) }, // Yunnan
            d(2, 3, 4).let { it..it.plusDays(13) }, // Rajasthan
            d(3, 8, 11).let { it..it.plusDays(13) }, // Alps, hut to hut
        )
        val away = trips + (0..4).map { LocalDate(y0 + it, 12, 24)..LocalDate(y0 + it, 12, 26) } + listOf(
            d(2, 11, 13)..d(2, 11, 19), // flu
            d(3, 3, 3)..d(3, 3, 6), // a bad cold
            today.minusDays(41)..today.minusDays(40), // a migraine weekend: the current streak starts after it
        )
        // Never in the last two weeks, so the streak sheet shows a clean run.
        fun isAway(date: LocalDate) = date < today.minusDays(14) && away.any { date in it }
        fun isExamTime(date: LocalDate) =
            (date.month == Month.FEBRUARY && date.day in 5..18) || (date.month == Month.JULY && date.day in 15..28)
        fun weekend(date: LocalDate) = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
        fun usual(date: LocalDate): Double = when {
            isExamTime(date) -> 0.55
            date.month == Month.JANUARY && date.day <= 14 -> 0.74 // slow start into the year
            weekend(date) -> 0.84
            else -> 0.92
        }

        val challenges = mutableListOf<Challenge>()
        val tasks = mutableListOf<TaskTemplate>()
        fun challenge(
            id: String,
            title: String,
            description: String,
            topics: List<String>,
            mode: ScheduleMode,
            timing: Timing,
            created: LocalDate,
            notes: Boolean = true,
            photos: Boolean = true,
            trackingOnly: Boolean = false,
            buildTasks: TaskList.() -> Unit,
        ) {
            val createdAt = at(created, 21, 10)
            challenges += Challenge(
                id = id,
                creatorId = USER_ID,
                title = title,
                description = description,
                topics = topics,
                visibility = if (trackingOnly) Visibility.LINK_ONLY else Visibility.PUBLIC,
                scheduleMode = mode,
                timing = timing,
                createdAt = createdAt,
                updatedAt = createdAt,
                notesEnabled = notes,
                photosEnabled = photos,
                trackingOnly = trackingOnly,
            )
            tasks += TaskList(id, createdAt).apply(buildTasks).all
        }

        // Tracking only: her studies and her job.
        challenge(
            STUDIES_ID, "CS studies", "Lectures, exercises and exam prep for my computer science degree.",
            listOf("studies", "time tracking"), ScheduleMode.DAILY_REPEAT, Timing.Ongoing(start), start.minusDays(1),
            notes = false, photos = false, trackingOnly = true,
        ) {
            studyTopics.forEach { (key, title) -> add(key, title) }
        }
        challenge(
            WORK_ID, "Startup work", "Part-time developer job at the startup. Billed by the hour.",
            listOf("work", "time tracking"), ScheduleMode.DAILY_REPEAT, Timing.Ongoing(workStart), workStart.minusDays(1),
            notes = false, photos = false, trackingOnly = true,
        ) {
            workTasks.forEach { (key, title) -> add(key, title) }
        }

        // Plain habits: only checkboxes, no diary or photos. The first three lead the Today screen.
        challenge(
            MORNING_ID, "Morning routine", "Three tiny things before the phone. They make the whole day easier.",
            listOf("habits", "morning"), ScheduleMode.DAILY_REPEAT, Timing.Relative(365), d(1, 10, 1),
            notes = false, photos = false,
        ) {
            add("water", "Drink a glass of water")
            add("stretch", "Stretch for 10 minutes")
            add("bed", "Make the bed")
        }
        challenge(
            STUDY_FIRST_ID, "Study before scrolling", "The hardest task first, the phone out of reach. My cure for putting things off.",
            listOf("habits", "focus", "studies"), ScheduleMode.DAILY_REPEAT, Timing.Relative(100), today.minusDays(39),
            notes = false, photos = false,
        ) {
            add("hardest", "Do the hardest task before 10:00")
            add("phone", "Phone in the other room while studying")
        }
        challenge(
            EVENING_ID, "Evening wind-down", "Close the day calmly: plan tomorrow, then a few pages instead of a screen.",
            listOf("habits", "sleep", "reading"), ScheduleMode.DAILY_REPEAT, Timing.Relative(60), today.minusDays(13),
            notes = false, photos = false,
        ) {
            add("plan", "Plan tomorrow")
            add("read", "Read 10 pages")
        }
        challenge(
            NO_SNOOZE_ID, "No-snooze", "Get up with the first alarm for 30 days. No snooze button, no excuses.",
            listOf("habits", "morning"), ScheduleMode.DAILY_REPEAT, Timing.Relative(30), d(1, 1, 8),
            notes = true, photos = false,
        ) {
            add("alarm", "Get up with the first alarm")
            add("curtains", "Open the curtains right away")
        }
        challenge(
            DEEP_WORK_ID, "Deep work first", "66 days of doing the important thing first. No email before the first deep work block.",
            listOf("habits", "focus", "productivity"), ScheduleMode.DAILY_REPEAT, Timing.Relative(66), d(2, 4, 14),
            notes = true, photos = false,
        ) {
            add("block", "90 minutes on one important task")
            add("email", "No email before the first block is done")
        }

        // Day plans and timed tasks.
        val portfolioStart = today.minusDays(47)
        challenge(
            PORTFOLIO_ID, "Portfolio – 6 projects", "Six small projects in 120 days, each shipped with a README and screenshots. Code a little every day.",
            listOf("coding", "career", "learning"), ScheduleMode.DAY_PLAN, Timing.Relative(120), portfolioStart.minusDays(2),
        ) {
            add("code", "Code on the portfolio", minutes = 45)
            portfolioProjects.forEachIndexed { p, project ->
                val first = p * 20
                add("p$p-plan", "Project ${p + 1}: write a one-page plan for $project", first)
                add("p$p-sketch", "Project ${p + 1}: sketch the screens", first + 2)
                add("p$p-repo", "Project ${p + 1}: set up the repo and CI", first + 5)
                add("p$p-mvp", "Project ${p + 1}: first working version", first + 9)
                add("p$p-tests", "Project ${p + 1}: write tests for the core logic", first + 13)
                add("p$p-readme", "Project ${p + 1}: README with screenshots", first + 16)
                add("p$p-ship", "Ship project ${p + 1} and post it", first + 19)
            }
        }
        val marathonStart = mondayOnOrBefore(today.minusDays(34))
        challenge(
            JOURNEY_CHALLENGE_ID, "Marathon prep – 16 weeks", "16 weeks to my first marathon in early spring. Long runs on Sundays with Chico.",
            listOf("running", "fitness", "marathon"), ScheduleMode.DAY_PLAN, Timing.Relative(112), marathonStart.minusDays(3),
        ) {
            runningPlan(weeks = 16, longFrom = 90, longTo = 195, race = "Race day: my first marathon!", chico = true)
        }
        val tenKStart = mondayOnOrBefore(d(1, 4, 3))
        challenge(
            TEN_K_ID, "10k under 50 min", "Eight weeks to run 10 km in under 50 minutes.",
            listOf("running", "fitness"), ScheduleMode.DAY_PLAN, Timing.Relative(56), tenKStart.minusDays(2),
        ) {
            runningPlan(weeks = 8, longFrom = 50, longTo = 75, race = "Race: 10k under 50 min", chico = false)
        }
        val halfStart = mondayOnOrBefore(d(2, 6, 30))
        challenge(
            HALF_ID, "Half marathon – 12 weeks", "From 10 km to 21.1 km in twelve weeks. Autumn race, here I come.",
            listOf("running", "fitness"), ScheduleMode.DAY_PLAN, Timing.Relative(84), halfStart.minusDays(4),
        ) {
            runningPlan(weeks = 12, longFrom = 70, longTo = 135, race = "Race day: half marathon", chico = true)
        }
        challenge(
            STRONG_ID, "Strong & steady", "Gym twice a week, a swim on Wednesdays. Strong legs for the long runs.",
            listOf("fitness", "gym", "swimming"), ScheduleMode.DAILY_REPEAT, Timing.Relative(365), d(0, 10, 30),
            photos = true,
        ) {
            add("gym", "Gym: strength session", minutes = 50, recurrence = Recurrence.Weekdays(setOf(DayOfWeek.TUESDAY, DayOfWeek.FRIDAY)))
            add("swim", "Swim", minutes = 40, recurrence = Recurrence.Weekdays(setOf(DayOfWeek.WEDNESDAY)))
        }
        challenge(
            HSK3_ID, "Chinese – HSK 3", "Half a year of Chinese every day, aiming for HSK 3.",
            listOf("languages", "chinese"), ScheduleMode.DAILY_REPEAT, Timing.Relative(180), d(1, 8, 30),
        ) {
            add("practice", "Chinese practice", minutes = 15)
            add("chars", "Write 5 new characters")
        }
        val hsk4Start = today.minusDays(150)
        challenge(
            HSK4_ID, "Chinese – HSK 4", "A year to HSK 4: 20 minutes every day, flashcards on weekdays. 加油!",
            listOf("languages", "chinese"), ScheduleMode.DAILY_REPEAT, Timing.Relative(365), hsk4Start.minusDays(1),
        ) {
            add("practice", "Chinese practice", minutes = 20)
            add("cards", "Flashcards", recurrence = Recurrence.Weekdays(WORKDAYS))
        }
        val hindiStart = today.minusDays(120)
        challenge(
            HINDI_ID, "Hindi basics", "Learn to read Devanagari first, then speak: a weekly tandem call from week 8.",
            listOf("languages", "hindi"), ScheduleMode.DAY_PLAN, Timing.Relative(180), hindiStart.minusDays(2),
        ) {
            add("practice", "Hindi practice", minutes = 15, recurrence = Recurrence.Weekdays(setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.SATURDAY)))
            var lesson = 0
            for (day in 0 until 49) {
                if (day % 7 in setOf(0, 2, 4) && lesson < hindiLessons.size) add("d$day", hindiLessons[lesson++], day)
            }
            for (day in 49 until 180) {
                if (hindiStart.plusDays(day).dayOfWeek == DayOfWeek.THURSDAY) add("d$day-tandem", "Hindi tandem call", day)
            }
        }
        val peaksStart = today.minusDays(305)
        challenge(
            PEAKS_ID, "12 peaks with Chico", "One summit a month for a year, together with Chico. Rain or shine.",
            listOf("hiking", "outdoors", "mountains"), ScheduleMode.DAY_PLAN, Timing.Relative(365), peaksStart.minusDays(5),
        ) {
            peakNames.forEachIndexed { k, peak ->
                val day = (k * 30 + 6).let { base -> base + peaksStart.plusDays(base).daysUntilSaturday() }
                add("k$k-plan", "Plan peak ${k + 1} with Chico", day - 3)
                add("k$k", "Peak ${k + 1}: $peak", day)
            }
        }
        challenge(
            TRAVEL_ID, "Travel journal", "Two weeks on the road: one line and one photo worth keeping, every day.",
            listOf("travel", "adventure"), ScheduleMode.DAILY_REPEAT, Timing.Relative(14), trips.first().start.minusDays(20),
        ) {
            add("line", "Write one line about today")
            add("photo", "Keep one photo of the day")
        }

        // Strong & steady: one round a year, the current one started 250 days ago.
        val strongStarts = generateSequence(today.minusDays(250)) { it.minusDays(372) }
            .takeWhile { it >= start.plusDays(30) }.toList().reversed()
        val travelThemes = listOf(PhotoTheme.TRAVEL_CHINA, PhotoTheme.TRAVEL_INDIA, PhotoTheme.MOUNTAINS)
        val travelNotes = listOf(yunnanNotes, rajasthanNotes, alpsNotes)
        val morningStart = today.minusDays(200)

        val runs = buildList {
            // The current round of the Today screenshot's first three cards, in this order.
            add(
                Run(
                    MORNING_RUN_ID, MORNING_ID, morningStart, 365,
                    chance = { d -> usual(d) + 0.04 }, notes = emptyList(), noteChance = 0.0, theme = null, photoChance = 0.0,
                    hour = { 7 }, color = CREAM,
                    doneToday = setOf("$MORNING_ID-water", "$MORNING_ID-bed"),
                ),
            )
            add(
                Run(
                    STUDY_FIRST_RUN_ID, STUDY_FIRST_ID, today.minusDays(38), 100,
                    chance = { d -> usual(d) - 0.08 }, notes = emptyList(), noteChance = 0.0, theme = null, photoChance = 0.0,
                    hour = { 9 }, color = OAT,
                    doneToday = setOf("$STUDY_FIRST_ID-phone"),
                ),
            )
            add(
                Run(
                    EVENING_RUN_ID, EVENING_ID, today.minusDays(12), 60,
                    chance = { d -> usual(d) - 0.05 }, notes = emptyList(), noteChance = 0.0, theme = null, photoChance = 0.0,
                    hour = { 21 }, color = CREAM,
                    doneToday = emptySet(),
                ),
            )
            add(
                Run(
                    PORTFOLIO_RUN_ID, PORTFOLIO_ID, portfolioStart, 120,
                    chance = { d ->
                        when (d) {
                            today -> 0.0 // still to do: focus mode and the tracker start it from zero
                            yesterday -> 1.0 // filmed as the work timelapse
                            else -> usual(d) - 0.04
                        }
                    },
                    notes = portfolioNotes, noteChance = 0.45, theme = PhotoTheme.DESK_CODE, photoChance = 0.08,
                    hour = { 21 }, color = DENIM,
                ),
            )
            add(
                Run(
                    JOURNEY_RUN_ID, JOURNEY_CHALLENGE_ID, marathonStart, 112,
                    chance = { d -> if (d == today) 0.3 else 0.93 },
                    notes = marathonNotes, noteChance = 0.5, theme = PhotoTheme.RUNNING, photoChance = 0.6,
                    hour = { d -> if (d.dayOfWeek == DayOfWeek.SUNDAY) 11 else 8 }, color = SKY,
                ),
            )
            add(
                Run(
                    HSK4_RUN_ID, HSK4_ID, hsk4Start, 365,
                    chance = { d -> if (d == today) 0.3 else usual(d) },
                    notes = chineseNotes, noteChance = 0.12, theme = PhotoTheme.STUDY, photoChance = 0.03,
                    hour = { 13 }, color = SEA_STONE,
                ),
            )
            add(
                Run(
                    HINDI_RUN_ID, HINDI_ID, hindiStart, 180,
                    chance = { d -> if (d == today) 0.2 else usual(d) - 0.03 },
                    notes = hindiNotes, noteChance = 0.18, theme = PhotoTheme.STUDY, photoChance = 0.05,
                    hour = { 20 }, color = MIST,
                ),
            )
            strongStarts.forEachIndexed { i, s ->
                add(
                    Run(
                        if (i == strongStarts.lastIndex) STRONG_RUN_ID else "demo-run-strong-${i + 1}", STRONG_ID, s, 365,
                        chance = { d -> if (d == today) 0.3 else usual(d) - 0.06 },
                        notes = strongNotes, noteChance = 0.08, theme = PhotoTheme.POOL_GYM, photoChance = 0.03,
                        hour = { d -> if (d.dayOfWeek == DayOfWeek.WEDNESDAY) 8 else 19 }, color = OAT,
                    ),
                )
            }
            add(
                Run(
                    PEAKS_RUN_ID, PEAKS_ID, peaksStart, 365,
                    chance = { 0.95 },
                    notes = peakNotes, noteChance = 0.8, theme = PhotoTheme.MOUNTAINS, photoChance = 0.9,
                    hour = { 16 }, color = CREAM,
                ),
            )
            // History, oldest first.
            add(
                Run(
                    "demo-run-100-code", "sample-100-days-code", d(0, 11, 14), 100,
                    chance = { d -> usual(d) - 0.1 }, notes = codeNotes, noteChance = 0.15, theme = PhotoTheme.DESK_CODE, photoChance = 0.03,
                    hour = { 20 },
                ),
            )
            add(
                Run(
                    "demo-run-no-snooze-1", NO_SNOOZE_ID, d(1, 1, 9), 30,
                    chance = { 0.6 }, notes = snoozeNotes, noteChance = 0.3, theme = null, photoChance = 0.0,
                    hour = { 7 }, color = OAT, leftOn = d(1, 1, 25),
                ),
            )
            add(
                Run(
                    "demo-run-10k", TEN_K_ID, tenKStart, 56,
                    chance = { d -> usual(d) }, notes = tenKNotes, noteChance = 0.25, theme = PhotoTheme.RUNNING, photoChance = 0.12,
                    hour = { 18 }, color = SKY,
                ),
            )
            add(
                Run(
                    "demo-run-hsk3", HSK3_ID, d(1, 9, 1), 180,
                    chance = { d -> usual(d) - 0.04 }, notes = chineseNotes, noteChance = 0.1, theme = PhotoTheme.STUDY, photoChance = 0.03,
                    hour = { 13 }, color = SEA_STONE,
                ),
            )
            add(
                Run(
                    "demo-run-morning-1", MORNING_ID, d(1, 10, 2), 365,
                    chance = { d -> usual(d) - 0.06 }, notes = emptyList(), noteChance = 0.0, theme = null, photoChance = 0.0,
                    hour = { 7 }, color = CREAM,
                ),
            )
            add(
                Run(
                    "demo-run-project-50", "sample-project-50", d(2, 1, 8), 50,
                    chance = { 0.7 }, notes = project50Notes, noteChance = 0.3, theme = null, photoChance = 0.0,
                    hour = { 8 }, leftOn = d(2, 1, 20),
                ),
            )
            add(
                Run(
                    "demo-run-deep-work", DEEP_WORK_ID, d(2, 4, 15), 66,
                    chance = { d -> usual(d) - 0.1 }, notes = deepWorkNotes, noteChance = 0.2, theme = null, photoChance = 0.0,
                    hour = { 11 }, color = DENIM,
                ),
            )
            add(
                Run(
                    "demo-run-half", HALF_ID, halfStart, 84,
                    chance = { d -> usual(d) + 0.02 }, notes = halfNotes, noteChance = 0.3, theme = PhotoTheme.RUNNING, photoChance = 0.12,
                    hour = { d -> if (d.dayOfWeek == DayOfWeek.SUNDAY) 10 else 18 }, color = SKY,
                ),
            )
            add(
                Run(
                    "demo-run-outdoorsy", "sample-outdoorsy", d(3, 1, 1), 365,
                    chance = { d -> usual(d) - 0.03 }, notes = outdoorNotes, noteChance = 0.06, theme = PhotoTheme.TRAIL, photoChance = 0.03,
                    hour = { 17 },
                ),
            )
            add(
                Run(
                    "demo-run-no-snooze-2", NO_SNOOZE_ID, d(3, 10, 6), 30,
                    chance = { d -> usual(d) }, notes = snoozeNotes, noteChance = 0.25, theme = null, photoChance = 0.0,
                    hour = { 7 }, color = OAT,
                ),
            )
            trips.forEachIndexed { i, trip ->
                add(
                    Run(
                        "demo-run-travel-${i + 1}", TRAVEL_ID, trip.start, 14,
                        chance = { 0.95 }, notes = travelNotes[i], noteChance = 0.7, theme = travelThemes[i], photoChance = 0.75,
                        hour = { 21 }, color = CREAM, travels = true,
                    ),
                )
            }
        }

        state = state.copy(
            accounts = state.accounts + charlotte,
            challenges = state.challenges + challenges,
            tasks = state.tasks + tasks,
            currentUserId = USER_ID,
        )

        val participations = mutableListOf<Participation>()
        val completions = mutableListOf<TaskCompletion>()
        val timeEntries = mutableListOf<TimeEntry>()
        val notes = mutableListOf<DayNote>()
        val photos = mutableListOf<PhotoWish>()

        for ((runIndex, run) in runs.withIndex()) {
            val challenge = state.challenges.first { it.id == run.challengeId }
            val runTasks = state.tasks.filter { it.challengeId == run.challengeId && !it.deleted }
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
                colorIndex = run.color,
            )
            val lastDay = minOf(run.end, today, run.leftOn?.minusDays(1) ?: run.end)
            var date = run.start
            while (date <= lastDay) {
                val dayIndex = run.start.daysUntil(date)
                // Repeating tasks (also those of a day plan) only on the days their rule puts them.
                val todays = tasksForDay(challenge.scheduleMode, runTasks, dayIndex)
                    .filter { it.dayIndex != null || it.recurrence.fallsOn(date) }
                val chance = if (isAway(date) && !run.travels) 0.0 else run.chance(date).coerceIn(0.0, 1.0)
                // Nothing today is logged later than now; each run a little earlier than the one before.
                val doneAt = at(date, run.hour(date).coerceIn(0, 23), random.nextInt(0, 50))
                    .let { if (date == today) minOf(it, now - (10 + 12 * runIndex) * MILLIS_PER_MINUTE) else it }
                var timedEnd = doneAt
                var anyDone = false
                var allDone = todays.isNotEmpty()
                for (task in todays) {
                    val done = run.doneToday?.takeIf { date == today }?.let { task.id in it } ?: (random.nextDouble() < chance)
                    val target = task.target
                    var reached = false
                    when {
                        target == null -> if (done) {
                            completions += TaskCompletion(run.id, task.id, date, true, doneAt)
                            reached = true
                        }
                        task.timed -> {
                            val minutes = when {
                                // Long-running goals stay just below their total, so they aren't "completed" early.
                                done && run.days > 300 -> target + random.nextInt(0, 4)
                                done -> target + random.nextInt(0, target / 3 + 1) + if (random.nextInt(8) == 0) target / 2 else 0
                                chance > 0 && random.nextInt(3) == 0 -> random.nextInt(target / 4 + 1, target)
                                else -> 0
                            }
                            if (minutes > 0) {
                                val startedAt = timedEnd - minutes * MILLIS_PER_MINUTE
                                timeEntries += TimeEntry(
                                    id = "${run.id}:${task.id}:$date",
                                    participationId = run.id,
                                    taskTemplateId = task.id,
                                    date = date,
                                    startedAt = startedAt,
                                    durationMillis = minutes * MILLIS_PER_MINUTE + random.nextLong(0, 59_000),
                                    manual = random.nextInt(10) == 0,
                                    updatedAt = timedEnd,
                                    userId = USER_ID,
                                )
                                completions += TaskCompletion(run.id, task.id, date, false, timedEnd, amount = minutes)
                                timedEnd = startedAt - 15 * MILLIS_PER_MINUTE
                                reached = minutes >= target
                            }
                        }
                    }
                    anyDone = anyDone || reached
                    allDone = allDone && reached
                }

                if (anyDone && run.notes.isNotEmpty() && random.nextDouble() < run.noteChance) {
                    notes += DayNote(run.id, date, run.notes[random.nextInt(run.notes.size)], updatedAt = doneAt + 120_000)
                }
                if (allDone && run.theme != null && random.nextDouble() < run.photoChance) {
                    val count = if (random.nextInt(4) == 0) 2 else 1
                    repeat(count) { photos += PhotoWish(run.id, date, run.theme, doneAt + it * 90_000) }
                }
                date = date.plusDays(1)
            }
        }

        // The tracking-only projects run from their first day on, with no end.
        participations += Participation(
            id = STUDIES_RUN_ID, challengeId = STUDIES_ID, userId = USER_ID, startDate = start, endDate = ONGOING_END,
            joinedAt = at(start, 9, 5), updatedAt = at(start, 9, 5), colorIndex = OCEAN,
        )
        participations += Participation(
            id = WORK_RUN_ID, challengeId = WORK_ID, userId = USER_ID, startDate = workStart, endDate = ONGOING_END,
            joinedAt = at(workStart, 8, 40), updatedAt = at(promotion, 9, 0), colorIndex = NAVY,
            billable = true,
            rates = listOf(HourlyRate(workStart, STUDENT_RATE_CENTS), HourlyRate(promotion, JUNIOR_RATE_CENTS)),
        )
        timeEntries += studyEntries(start, today, now, ::isAway, ::isExamTime, ::at)
        timeEntries += workEntries(workStart, promotion, today, ::isAway, ::isExamTime, ::at)

        // Yesterday's portfolio session, filmed with the front camera. Its frames are drawn by the seeder.
        val session = timeEntries.firstOrNull { it.participationId == PORTFOLIO_RUN_ID && it.taskTemplateId == PORTFOLIO_TASK_ID && it.date == yesterday }
        val workLapse = session?.let {
            val progress = workLapseProgressAfter(it.durationMillis)
            WorkTimelapse(
                id = WORK_LAPSE_ID,
                participationId = PORTFOLIO_RUN_ID,
                taskId = PORTFOLIO_TASK_ID,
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

        // Today's portfolio work is untouched, so focus mode and the tracker start it from zero.
        timeEntries.removeAll { it.participationId == PORTFOLIO_RUN_ID && it.date == today }
        completions.removeAll { it.participationId == PORTFOLIO_RUN_ID && it.date == today }
        timeEntries += unassignedTime(today, now, ::at)

        // Today's cards in the order of the screenshot: checkbox habits first, then timed and photo challenges.
        val order = listOf(
            MORNING_RUN_ID, STUDY_FIRST_RUN_ID, EVENING_RUN_ID, PORTFOLIO_RUN_ID, JOURNEY_RUN_ID,
            HSK4_RUN_ID, HINDI_RUN_ID, STRONG_RUN_ID, PEAKS_RUN_ID,
        )
        state = state.copy(
            calendarEvents = calendarEvents(today, timeZone, now, strongRunId = STRONG_RUN_ID),
            participations = state.participations + participations.sortedBy { order.indexOf(it.id).let { i -> if (i < 0) order.size else i } },
            completions = completions,
            timeEntries = timeEntries,
            notes = notes.distinctBy { it.id },
            workTimelapses = listOfNotNull(workLapse),
            // Two freezes earned by watching ads lately, so the streak sheet shows the full 2 of 2.
            streakFreezes = listOf(
                StreakFreeze("demo-freeze-1", USER_ID, today.minusDays(9)),
                StreakFreeze("demo-freeze-2", USER_ID, today.minusDays(3)),
            ),
        )
        return Result(state, photos)
    }

    /** A running plan: easy runs, intervals and a long run each week, then the race on the last day. */
    private fun TaskList.runningPlan(weeks: Int, longFrom: Int, longTo: Int, race: String, chico: Boolean) {
        for (week in 0 until weeks) {
            val first = week * 7
            val taper = week == weeks - 1
            add("w$week-mobility", "Mobility and core, 20 minutes", first)
            add("w$week-easy", "Easy run", first + 1, minutes = if (taper) 30 else 40 + week)
            add("w$week-intervals", if (week % 2 == 0) "Intervals: 6 × 800 m" else "Tempo run", first + 2, minutes = if (taper) 30 else 45)
            add("w$week-strides", "Easy run with strides", first + 4, minutes = if (taper) 25 else 35)
            if (taper) {
                add("race", race, first + 6)
            } else {
                val long = longFrom + (longTo - longFrom) * week / (weeks - 2).coerceAtLeast(1)
                // Every fourth week is an easier one.
                val minutes = if (week % 4 == 3) long * 3 / 4 else long
                add("w$week-long", if (chico) "Sunday long run with Chico" else "Long run", first + 6, minutes = minutes)
            }
        }
    }

    /**
     * Her studies: lectures on Mondays and Wednesdays in term, self-study on other days, exam prep in the
     * weeks before the exams in February and July, and her thesis prep in the last months.
     */
    private fun studyEntries(
        start: LocalDate,
        today: LocalDate,
        now: Long,
        isAway: (LocalDate) -> Boolean,
        isExamTime: (LocalDate) -> Boolean,
        at: (LocalDate, Int, Int) -> Long,
    ): List<TimeEntry> {
        val random = Random(SEED + 2)
        val entries = mutableListOf<TimeEntry>()
        val thesisFrom = today.minusDays(120)
        var date = start
        while (date <= today) {
            val semester = semesterIndex(start, date)
            val lectures = inLectureTime(date)
            val examPrep = isExamTime(date) || (date.month == Month.FEBRUARY && date.day < 5) || (date.month == Month.JULY && date.day in 5..14)
            val plan = buildList {
                if (lectures) when (date.dayOfWeek) {
                    DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY -> add(Triple("lectures", 10, 90))
                    else -> {}
                }
                val topic = studyTopics[2 + semester % 5].first
                when {
                    examPrep -> if (random.nextInt(7) != 0) add(Triple("exams", if (date.dayOfWeek == DayOfWeek.SUNDAY) 14 else 15, 120 + random.nextInt(0, 120)))
                    lectures -> when (date.dayOfWeek) {
                        DayOfWeek.WEDNESDAY -> add(Triple(topic, 14, 60 + random.nextInt(0, 60)))
                        DayOfWeek.THURSDAY, DayOfWeek.SUNDAY -> if (random.nextInt(4) != 0) add(Triple(topic, if (date.dayOfWeek == DayOfWeek.SUNDAY) 15 else 16, 60 + random.nextInt(0, 90)))
                        DayOfWeek.SATURDAY -> if (random.nextInt(3) == 0) add(Triple(topic, 11, 45 + random.nextInt(0, 60)))
                        else -> {}
                    }
                    // Between terms: a project or a little revision now and then.
                    else -> if (random.nextInt(5) == 0) add(Triple(topic, 15, 45 + random.nextInt(0, 75)))
                }
                if (date >= thesisFrom && date.dayOfWeek in setOf(DayOfWeek.WEDNESDAY, DayOfWeek.SATURDAY)) {
                    add(Triple("thesis", 17, 75 + random.nextInt(0, 75)))
                }
            }
            if (!isAway(date)) {
                for ((key, hour, minutes) in plan) {
                    val startedAt = at(date, hour, if (key == "lectures") 0 else random.nextInt(0, 30))
                    val end = startedAt + minutes * MILLIS_PER_MINUTE
                    if (date == today && end > now - 40 * MILLIS_PER_MINUTE) continue
                    entries += TimeEntry(
                        id = "demo-study:$key:$date",
                        participationId = STUDIES_RUN_ID,
                        taskTemplateId = "$STUDIES_ID-$key",
                        date = date,
                        startedAt = startedAt,
                        durationMillis = minutes * MILLIS_PER_MINUTE,
                        updatedAt = end,
                        userId = USER_ID,
                    )
                }
            }
            date = date.plusDays(1)
        }
        return entries
    }

    /**
     * Her job: as a working student 10 hours a week (Tuesday afternoon, Thursday morning), after the
     * promotion 20 hours (Monday afternoon with sprint planning, Tuesday, Thursday and Friday mornings).
     * Fewer hours in exam weeks, none on days away. Nothing yet today: the tracker screenshot starts it.
     */
    private fun workEntries(
        workStart: LocalDate,
        promotion: LocalDate,
        today: LocalDate,
        isAway: (LocalDate) -> Boolean,
        isExamTime: (LocalDate) -> Boolean,
        at: (LocalDate, Int, Int) -> Long,
    ): List<TimeEntry> {
        val random = Random(SEED + 3)
        val entries = mutableListOf<TimeEntry>()
        var date = workStart
        while (date < today) {
            val junior = date >= promotion
            val block = if (junior) {
                when (date.dayOfWeek) {
                    DayOfWeek.MONDAY -> 13
                    DayOfWeek.TUESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY -> 9
                    else -> null
                }
            } else {
                when (date.dayOfWeek) {
                    DayOfWeek.TUESDAY -> 13
                    DayOfWeek.THURSDAY -> 9
                    else -> null
                }
            }
            val christmasBreak = (date.month == Month.DECEMBER && date.day >= 23) || (date.month == Month.JANUARY && date.day <= 1)
            val skip = block == null || isAway(date) || christmasBreak ||
                (isExamTime(date) && random.nextInt(if (junior) 3 else 2) == 0) ||
                random.nextInt(30) == 0 // a day off now and then
            if (!skip) {
                var cursor = at(date, block!!, random.nextInt(0, 15))
                val total = 285 + random.nextInt(0, 35)
                val parts = buildList {
                    if (junior && date.dayOfWeek == DayOfWeek.MONDAY) add("meetings" to 60)
                    val rest = total - sumOf { it.second }
                    val first = rest * (45 + random.nextInt(0, 30)) / 100
                    add(workTasks[random.nextInt(0, 3)].first to first)
                    add(workTasks[random.nextInt(0, workTasks.size)].first to rest - first)
                }
                parts.forEachIndexed { i, (key, minutes) ->
                    entries += TimeEntry(
                        id = "demo-work:$date:$i",
                        participationId = WORK_RUN_ID,
                        taskTemplateId = "$WORK_ID-$key",
                        date = date,
                        startedAt = cursor,
                        durationMillis = minutes * MILLIS_PER_MINUTE,
                        updatedAt = cursor + minutes * MILLIS_PER_MINUTE,
                        userId = USER_ID,
                    )
                    cursor += (minutes + random.nextInt(0, 6)) * MILLIS_PER_MINUTE
                }
            }
            date = date.plusDays(1)
        }
        return entries
    }

    /** 0 for the first winter term after [start], 1 for the summer term after it, and so on. */
    private fun semesterIndex(start: LocalDate, date: LocalDate): Int {
        val months = (date.year - start.year) * 12 + (date.month.ordinal - start.month.ordinal)
        return (months / 6).coerceAtLeast(0)
    }

    /** Lectures run mid-October to early February and mid-April to mid-July. */
    private fun inLectureTime(date: LocalDate): Boolean = when (date.month) {
        Month.OCTOBER -> date.day >= 14
        Month.NOVEMBER, Month.DECEMBER, Month.JANUARY -> !(date.month == Month.DECEMBER && date.day >= 22) && !(date.month == Month.JANUARY && date.day <= 6)
        Month.FEBRUARY -> date.day <= 4
        Month.APRIL -> date.day >= 14
        Month.MAY, Month.JUNE -> true
        Month.JULY -> date.day <= 12
        else -> false
    }

    /**
     * Time without a challenge, typed into the tracker: emails, the tax return, trip planning. Only on past
     * days and earlier today, all with a time of day so they show in the calendar.
     */
    private fun unassignedTime(today: LocalDate, now: Long, at: (LocalDate, Int, Int) -> Long): List<TimeEntry> {
        val random = Random(SEED + 1)
        val entries = mutableListOf<TimeEntry>()
        for (back in 20 downTo 0) {
            val date = today.minusDays(back)
            val weekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
            val plan = buildList {
                if (!weekend) add(Triple("Emails", 8, 15 + random.nextInt(0, 20)))
                when (date.dayOfWeek) {
                    DayOfWeek.SATURDAY -> if (back < 14) add(Triple("Tax return", 14, 50 + random.nextInt(0, 50)))
                    DayOfWeek.SUNDAY -> add(Triple("Trip planning", 18, 30 + random.nextInt(0, 30)))
                    DayOfWeek.WEDNESDAY -> add(Triple("Flat admin and bills", 17, 20 + random.nextInt(0, 15)))
                    else -> {}
                }
            }
            for ((title, hour, minutes) in plan) {
                val startedAt = at(date, hour, random.nextInt(0, 30))
                val end = startedAt + minutes * MILLIS_PER_MINUTE
                if (end > now) continue
                entries += TimeEntry(
                    id = "demo-free:$title:$date",
                    date = date,
                    startedAt = startedAt,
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
     * Charlotte's calendar: lectures, sprint planning, swimming and the Hindi tandem every week, the long run
     * with Chico on Sundays, and a few one-off plans in the week the calendar screenshot shows
     * (see [CALENDAR_DAYS_BACK]).
     */
    @OptIn(ExperimentalTime::class)
    private fun calendarEvents(today: LocalDate, timeZone: TimeZone, now: Long, strongRunId: String): List<CalendarEvent> {
        fun instant(date: LocalDate, hour: Int, minute: Int = 0) = Instant.fromEpochMilliseconds(millisOf(date, hour, minute, timeZone))
        fun allDay(date: LocalDate) = Instant.fromEpochMilliseconds(millisOf(date, 0, 0, TimeZone.UTC))
        val shown = today.minusDays(CALENDAR_DAYS_BACK)
        val monday = mondayOnOrBefore(shown)
        val firstMonday = monday.minusDays(14)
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
                start = instant(monday.plusDays(day), hour, minute),
                end = instant(monday.plusDays(day), hour, minute).plusMinutes(minutes),
                colorIndex = color,
                reminderMinutes = reminder,
                updatedAt = now,
            )
        return listOf(
            weekly("lecture", "Lecture: Distributed systems", setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), 10, 0, 90, OCEAN),
            weekly("sprint", "Sprint planning", setOf(DayOfWeek.MONDAY), 13, 0, 60, NAVY),
            weekly("swim", "Swim", setOf(DayOfWeek.WEDNESDAY), 7, 30, 45, SEA_STONE, TaskLink(strongRunId, "$STRONG_ID-swim")),
            weekly("tandem", "Hindi tandem", setOf(DayOfWeek.THURSDAY), 19, 30, 45, MIST),
            weekly("long-run", "Long run with Chico", setOf(DayOfWeek.SUNDAY), 9, 0, 150, SKY),
            weekly("portfolio", "Portfolio coding", setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.THURSDAY), 20, 30, 45, null, TaskLink(PORTFOLIO_RUN_ID, PORTFOLIO_TASK_ID)),
            once("thesis", "Thesis meeting with my supervisor", 1, 16, 0, 45, OCEAN, notes = "Bring the outline and two questions"),
            once("dentist", "Dentist", 3, 15, 30, 45, OAT, notes = "Check-up, bring the insurance card", reminder = 60),
            once("route", "Route planning with Chico", 4, 18, 0, 60, SKY, notes = "Next peak: check the snow report"),
            CalendarEvent(
                id = "demo-event-birthday",
                ownerId = USER_ID,
                title = "Mum's birthday",
                start = allDay(monday.plusDays(5)),
                end = allDay(monday.plusDays(6)),
                allDay = true,
                colorIndex = CREAM,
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
     * For the focus-mode screenshot: today's portfolio coding timer running for [minutes] already.
     * The recording bubble beside it is faked by the platform (no camera in a demo).
     */
    fun withRunningPortfolioTimer(state: LocalState, today: LocalDate, now: Long, minutes: Int): LocalState =
        withRunningTimer(state, RunningTimer(PORTFOLIO_RUN_ID, PORTFOLIO_TASK_ID, today, now - minutes * MILLIS_PER_MINUTE, userId = USER_ID), now)

    /** For the tracker screenshot: billable startup work (frontend) running for [minutes] already. */
    fun withRunningWorkTimer(state: LocalState, today: LocalDate, now: Long, minutes: Int): LocalState =
        withRunningTimer(state, RunningTimer(WORK_RUN_ID, WORK_TASK_ID, today, now - minutes * MILLIS_PER_MINUTE, userId = USER_ID), now)

    /** One timer at a time, like starting it in the app. */
    private fun withRunningTimer(state: LocalState, timer: RunningTimer, now: Long): LocalState =
        state.withRunningTimers(state.runningTimers.filter { it.userId != USER_ID } + timer, now)

    /** The demo user's running timer stopped without saving, e.g. left over from a screenshot before. */
    fun withoutRunningTimer(state: LocalState, now: Long): LocalState =
        state.withRunningTimers(state.runningTimers.filter { it.userId != USER_ID }, now)

    /**
     * For the day-complete screenshot: every task Charlotte has today ticked off, timed ones with an entry
     * that ended a little before [now]. [withTodayAsSeeded] undoes it.
     */
    fun withDayComplete(state: LocalState, today: LocalDate, now: Long): LocalState {
        val completions = state.completions.toMutableList()
        val entries = state.timeEntries.toMutableList()
        var end = now - 5 * MILLIS_PER_MINUTE
        state.participations
            .filter { it.userId == USER_ID && !it.left && today in it.startDate..it.endDate && state.hasChecklist(it) }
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

    private fun LocalDate.plusDays(days: Int): LocalDate = plus(DatePeriod(days = days))
    private fun LocalDate.minusDays(days: Int): LocalDate = minus(DatePeriod(days = days))
    private fun mondayOnOrBefore(date: LocalDate): LocalDate = date.minusDays(date.dayOfWeek.ordinal)
    private fun LocalDate.daysUntilSaturday(): Int = (DayOfWeek.SATURDAY.ordinal - dayOfWeek.ordinal).mod(7)

    private val WORKDAYS = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)

    private const val MORNING_ID = "demo-morning-routine"
    private const val MORNING_RUN_ID = "demo-run-morning-2"
    private const val STUDY_FIRST_ID = "demo-study-before-scrolling"
    private const val STUDY_FIRST_RUN_ID = "demo-run-study-first"
    private const val EVENING_ID = "demo-evening-wind-down"
    private const val EVENING_RUN_ID = "demo-run-evening"
    private const val NO_SNOOZE_ID = "demo-no-snooze"
    private const val DEEP_WORK_ID = "demo-deep-work-first"
    private const val TEN_K_ID = "demo-10k-under-50"
    private const val HALF_ID = "demo-half-marathon"
    private const val STRONG_ID = "demo-strong-steady"
    private const val STRONG_RUN_ID = "demo-run-strong"
    private const val HSK3_ID = "demo-chinese-hsk3"
    private const val HSK4_ID = "demo-chinese-hsk4"
    private const val HSK4_RUN_ID = "demo-run-hsk4"
    private const val HINDI_ID = "demo-hindi-basics"
    private const val HINDI_RUN_ID = "demo-run-hindi"
    private const val PEAKS_ID = "demo-12-peaks"
    private const val PEAKS_RUN_ID = "demo-run-peaks"
    private const val TRAVEL_ID = "demo-travel-journal"

    /** Tasks of "CS studies": key to title. Index 2 on are the term topics. */
    private val studyTopics = listOf(
        "lectures" to "Lectures",
        "exams" to "Exam prep",
        "algorithms" to "Algorithms & data structures",
        "databases" to "Databases",
        "os" to "Operating systems",
        "networks" to "Computer networks",
        "ml" to "Machine learning",
        "thesis" to "Thesis prep",
    )

    /** Tasks of "Startup work": key to title. The first three are the usual coding work. */
    private val workTasks = listOf(
        "frontend" to "Frontend",
        "backend" to "Backend & API",
        "bugs" to "Bug fixing",
        "review" to "Code review",
        "meetings" to "Meetings & sprint planning",
    )

    private val portfolioProjects = listOf(
        "a trail map app", "a Hanzi flashcard web app", "a running stats dashboard",
        "a Devanagari handwriting quiz", "my personal site with a blog", "an open source contribution",
    )

    private val hindiLessons = listOf(
        "Devanagari: vowels अ आ इ ई", "Devanagari: vowels उ ऊ ए ऐ", "Devanagari: vowels ओ औ and अं",
        "Consonants क ख ग घ", "Consonants च छ ज झ", "Consonants ट ठ ड ढ ण",
        "Consonants त थ द ध न", "Consonants प फ ब भ म", "Consonants य र ल व",
        "Consonants श ष स ह", "Vowel signs (matras), part 1", "Vowel signs (matras), part 2",
        "Read 20 words out loud", "Conjunct letters", "Write my name and city in Devanagari",
        "Numbers 1 to 20", "Greetings: नमस्ते and how are you", "Introduce yourself in five sentences",
        "Read a short children's story", "Review the whole script",
    )

    private val peakNames = listOf(
        "Herzogstand", "Jochberg", "Brecherspitz", "Rotwand", "Hirschberg", "Wendelstein",
        "Benediktenwand", "Schinder", "Guffert", "Hochplatte", "Säuling", "Alpspitze",
    )

    private val portfolioNotes = listOf(
        "Got the map tiles to load offline. Huge win.",
        "Spent an hour on a bug that was a typo. Classic.",
        "Wrote my first proper README with GIFs.",
        "Did 45 minutes even though I really didn't feel like it.",
        "Refactored the flashcard logic, tests all green.",
        "Procrastinated until 21:00, then coded anyway. Counts!",
        "Asked for a code review at work, got great tips for the dashboard.",
        "Shipped it! Posted the link and got three stars already.",
        "Set up CI with tests on every push. Feels professional.",
        "Sketched the screens on paper first, so much faster.",
    )
    private val marathonNotes = listOf(
        "Long run with Chico, 24 km. He talked the whole time, I didn't notice the kilometres.",
        "Intervals in the rain. Felt strong on the last two.",
        "Easy run along the river at sunrise. Frost on the meadows.",
        "Chico brought dates and tea for the long run. Legend.",
        "Legs heavy today, kept it really easy.",
        "New long-run record: 28 km! Chico paced me perfectly.",
        "Tempo run felt hard, but I held the pace.",
        "Bought new running shoes, first run was a dream.",
        "Foam roller and an early night. Recovery week.",
        "Snow on the trail, Chico slipped twice and laughed every time.",
    )
    private val tenKNotes = listOf(
        "First interval session in years. Ouch.",
        "5 km in 24:30, getting there!",
        "Ran the 10k route alone, 51:40.",
        "Race day: 49:12!!! Under 50!",
    )
    private val halfNotes = listOf(
        "First time over 15 km. Chico came along on his bike.",
        "Hot run, drank everything I had.",
        "Long run with Chico, 18 km, we got lost and found a lake.",
        "Taper week, legs feel fresh.",
        "Half marathon done: 1:52:40. Chico waited at the finish with cake.",
        "Exam stress, but the run cleared my head.",
    )
    private val chineseNotes = listOf(
        "Learned 把 sentences today. My brain hurts.",
        "Watched a cooking video in Chinese and understood the recipe!",
        "Flashcards on the tram, 50 cards in 10 minutes.",
        "Tones are still my enemy. Third tone especially.",
        "Ordered dumplings in Chinese at the restaurant. The owner smiled.",
        "Wrote a short diary entry in characters, 80 characters!",
        "Listened to a podcast while running. Two habits in one.",
    )
    private val hindiNotes = listOf(
        "Can read the letters on a Bollywood poster now, slowly.",
        "Matras are tricky, but it's starting to click.",
        "Wrote my name in Devanagari: शार्लोट. Looks beautiful.",
        "First tandem call: I said three sentences and laughed a lot.",
        "Tandem: we talked about food for 40 minutes, half in Hindi!",
        "Read a whole children's story out loud.",
    )
    private val strongNotes = listOf(
        "Squats felt heavy, but I finished all sets.",
        "Swam 1.5 km without stopping. Pool almost empty at 8.",
        "New deadlift record. Small, but mine.",
        "Swim before the lecture, best start into the day.",
        "Skipped the gym last week, back on track today.",
    )
    private val peakNotes = listOf(
        "Summit with Chico in thick fog, then it cleared for five minutes. Magic.",
        "Snowshoes for the first time. Chico fell into the powder, I have it on video.",
        "Sunrise from the top. Worth the 4:30 alarm.",
        "Chico forgot the sandwiches. Cheese from the hut tasted even better.",
        "Long ridge, windy, a bit scary, so proud.",
        "Saw chamois right below the summit cross.",
        "Thunderstorm on the way down, we ran the last bit. Never again so late in the day.",
        "Peak done! Chico already has a list for next year.",
    )
    private val codeNotes = listOf(
        "First real program that does something useful: a grade calculator.",
        "Recursion finally makes sense.",
        "Too tired after the lecture, only 30 minutes.",
        "Built a tiny weather app. Ugly, but it works.",
    )
    private val snoozeNotes = listOf(
        "Hit snooze three times. Day 1 again.",
        "Alarm across the room works. Annoying, but it works.",
        "Up at 6:30 and studied before the lecture. Who am I?",
        "Late night, so the morning was rough.",
    )
    private val deepWorkNotes = listOf(
        "90 minutes on the algorithms sheet before lunch. Done for the day, mentally.",
        "Checked email first. Lost the whole morning. Lesson learned.",
        "Library, noise-cancelling headphones, phone in the locker. Perfect block.",
        "Started with the worst task and it took 20 minutes. Why did I dread it all week?",
    )
    private val project50Notes = listOf(
        "Up at 6:45, felt like a hero.",
        "No phone in the morning is the hardest part.",
        "Skipped the workout, too tired after the lecture.",
        "Too many rules at once for me right now.",
    )
    private val outdoorNotes = listOf(
        "Rainy walk, but I went anyway.",
        "Lunch break in the park, first sun this year!",
        "Frost on the meadow, so pretty.",
        "Cycled to the lecture instead of taking the tram.",
        "Evening walk by the river after work.",
    )
    private val yunnanNotes = listOf(
        "Kunming: ordered noodles in Chinese and got exactly what I wanted!",
        "Rice terraces in the morning mist. No photo does it justice.",
        "Old town of Lijiang at night, lanterns everywhere.",
        "Tiger Leaping Gorge, day 1: 22 km and my legs are done.",
        "Shared a minibus with a family; they taught me five new words.",
        "Tea farm visit. Bought far too much pu'er.",
        "Last evening by the lake in Dali. Want to come back.",
    )
    private val rajasthanNotes = listOf(
        "Jaipur: pink walls and so many colours.",
        "Read my first shop sign in Devanagari! Slowly, but still.",
        "Desert camp near Jaisalmer, the stars were unreal.",
        "Chai with the train conductor, he corrected my Hindi with a smile.",
        "Blue houses of Jodhpur from the fort wall.",
        "Cooking class: dal, chapati and too much chilli.",
    )
    private val alpsNotes = listOf(
        "Hut to hut, day 1: 1,400 m up. The hut has the best Kaiserschmarrn.",
        "Woke above the clouds. Chico was already outside with coffee.",
        "Rain all day, cards and soup in the hut.",
        "Glacier view from the pass, ice blue everywhere.",
        "Blisters, but happy blisters.",
        "Last hut, last sunset. Already planning the next tour.",
    )
}
